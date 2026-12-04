package icu.gxb.xzhmu_toolkit

import android.Manifest
import android.accounts.Account
import android.accounts.AccountManager
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Reminders
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.util.UUID

internal enum class CalendarKind(val label: String, val color: Int, val defaults: Set<Int>) {
    Courses("课表", 0xff3369a4.toInt(), setOf(10)),
    Exams("考试", 0xffa24155.toInt(), setOf(30, 1440)),
}

internal data class CalendarEntry(val key: String, val title: String, val location: String,
    val description: String, val start: LocalDateTime, val end: LocalDateTime)

internal suspend fun ToolkitDatabase.calendarEntries() = withTransaction {
    val courses = dao().terms().flatMap { stored ->
        val term = stored.toTerm()
        dao().latestTimetable(term.id)?.sessions.orEmpty().map { session ->
            val date = term.dateFor(session.week, session.day)
            CalendarEntry(JSONArray(listOf(term.id, session.courseKey, session.group, session.slot)).toString(),
                session.name, session.location, session.teacher, session.startsOn(date), session.endsOn(date))
        }
    }
    val exams = dao().examSchedules().flatMap { schedule ->
        schedule.exams.mapNotNull { exam ->
            val start = exam.start ?: return@mapNotNull null
            val end = exam.end ?: return@mapNotNull null
            if (end <= start) return@mapNotNull null
            CalendarEntry(JSONArray(listOf(schedule.id, exam.code, exam.name, exam.examName)).toString(),
                exam.name, exam.location, listOf(exam.examName, exam.method, exam.note).filter(String::isNotBlank)
                    .joinToString(" · "), start, end)
        }
    }
    val keyedCourses = courses.distinct().groupBy(CalendarEntry::key).flatMap { (key, sessions) ->
        sessions.sortedWith(compareBy(CalendarEntry::location, CalendarEntry::description)).mapIndexed { index, entry ->
            entry.copy(key = "$key/$index")
        }
    }
    mapOf(CalendarKind.Courses to keyedCourses, CalendarKind.Exams to dao().identifyExams(exams))
}

private suspend fun ToolkitDao.identifyExams(exams: List<CalendarEntry>): List<CalendarEntry> {
    val setting = "calendar.exam.identities"
    val previousJson = settingJson(setting)
    val previous = previousJson?.let(::JSONObject) ?: JSONObject()
    val next = JSONObject()
    val result = exams.distinct().groupBy(CalendarEntry::key).flatMap { (group, entries) ->
        val old = previous.optJSONObject(group) ?: JSONObject()
        val signatures = entries.associateBy {
            JSONArray(listOf(it.start.toString(), it.end.toString(), it.location, it.description)).toString()
        }
        val removed = old.keys().asSequence().filter { it !in signatures }.toList()
        val addedCount = signatures.keys.count { !old.has(it) }
        val retainedIds = signatures.keys.filter(old::has).map(old::getString).toSet()
        val identities = JSONObject()
        next.put(group, identities)
        signatures.map { (signature, entry) ->
            // 只有一旧一新时才能确定是哪一场考试调整了时间或考场。
            val id = when {
                old.has(signature) -> old.getString(signature)
                removed.size == 1 && addedCount == 1 -> old.getString(removed.single())
                else -> {
                    val initial = UUID.nameUUIDFromBytes("$group/$signature".toByteArray()).toString()
                    if (initial in retainedIds) UUID.randomUUID().toString() else initial
                }
            }
            identities.put(signature, id)
            entry.copy(key = id)
        }
    }
    val encoded = next.toString()
    if (previousJson != encoded && (result.isNotEmpty() || previousJson != null)) putSetting(Setting(setting, encoded))
    return result
}

internal class SystemCalendar(private val context: Context) {
    private val account = Account("徐医工具箱", context.getString(R.string.calendar_account_type))
    private val accounts = AccountManager.get(context)
    private val resolver = context.contentResolver
    private val preferences = context.getSharedPreferences("system_calendar_reminders", Context.MODE_PRIVATE)
    val enabled get() = account in accounts.getAccountsByType(account.type)
    val permitted get() = permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun minutes(kind: CalendarKind): Set<Int> =
        preferences.getStringSet(kind.name, null)?.map(String::toInt)?.toSet() ?: kind.defaults

    suspend fun setMinutes(kind: CalendarKind, minutes: Set<Int>, database: ToolkitDatabase) = lock.withLock {
        check(preferences.edit().putStringSet(kind.name, minutes.map(Int::toString).toSet()).commit())
        if (enabled) publish(database)
    }

    suspend fun enable(database: ToolkitDatabase) = lock.withLock {
        check(permitted) { "请授予日历权限" }
        check(enabled || accounts.addAccountExplicitly(account, null, null)) { "无法创建日历账户" }
        publish(database)
    }

    suspend fun disable() = lock.withLock {
        if (enabled) {
            if (permitted) resolver.delete(owned(Calendars.CONTENT_URI), accountSelection, accountArgs)
            check(accounts.removeAccountExplicitly(account)) { "无法移除日历账户" }
            lastFailure.value = null
        }
    }

    suspend fun refresh(database: ToolkitDatabase) = lock.withLock {
        if (enabled) publish(database)
    }

    private val accountSelection = "${Calendars.ACCOUNT_NAME}=? AND ${Calendars.ACCOUNT_TYPE}=?"
    private val accountArgs get() = arrayOf(account.name, account.type)
    private fun owned(uri: Uri) = uri.buildUpon()
        .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(Calendars.ACCOUNT_NAME, account.name)
        .appendQueryParameter(Calendars.ACCOUNT_TYPE, account.type).build()

    private fun calendarId(kind: CalendarKind): Long {
        checkNotNull(resolver.query(Calendars.CONTENT_URI, arrayOf(Calendars._ID),
            "$accountSelection AND ${Calendars.NAME}=?", accountArgs + kind.name, null)).use {
            if (it.moveToFirst()) return it.getLong(0)
        }
        val values = ContentValues().apply {
            put(Calendars.ACCOUNT_NAME, account.name)
            put(Calendars.ACCOUNT_TYPE, account.type)
            put(Calendars.OWNER_ACCOUNT, account.name)
            put(Calendars.NAME, kind.name)
            put(Calendars.CALENDAR_DISPLAY_NAME, kind.label)
            put(Calendars.CALENDAR_COLOR, kind.color)
            put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_READ)
            put(Calendars.VISIBLE, 1)
            put(Calendars.SYNC_EVENTS, 1)
            put(Calendars.CALENDAR_TIME_ZONE, campusZone.id)
            put(Calendars.MAX_REMINDERS, 10)
            put(Calendars.ALLOWED_REMINDERS, Reminders.METHOD_ALERT.toString())
        }
        return ContentUris.parseId(checkNotNull(resolver.insert(owned(Calendars.CONTENT_URI), values)))
    }

    private suspend fun publish(database: ToolkitDatabase) {
        try {
            if (!permitted) throw SecurityException("请在系统设置中授予徐医工具箱日历权限")
            database.calendarEntries().forEach { (kind, entries) ->
                reconcile(calendarId(kind), entries, minutes(kind).sorted())
            }
            lastFailure.value = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            lastFailure.value = error.localizedMessage ?: "无法写入系统日历"
            throw error
        }
    }

    private fun reconcile(calendar: Long, entries: List<CalendarEntry>, minutes: List<Int>) {
        val existing = mutableMapOf<String, Pair<Long, String?>>()
        val events = owned(Events.CONTENT_URI)
        val reminders = owned(Reminders.CONTENT_URI)
        checkNotNull(resolver.query(events, arrayOf(Events._SYNC_ID, Events._ID, Events.SYNC_DATA1),
            "${Events.CALENDAR_ID}=?", arrayOf(calendar.toString()), null)).use { rows ->
            while (rows.moveToNext()) existing[rows.getString(0)] = rows.getLong(1) to rows.getString(2)
        }
        val operations = ArrayList<ContentProviderOperation>()
        fun flush() {
            if (operations.isEmpty()) return
            resolver.applyBatch(CalendarContract.AUTHORITY, operations)
            operations.clear()
        }
        for (entry in entries) {
            val key = entry.key
            val signature = JSONArray(listOf(entry.title, entry.location, entry.description,
                entry.start.toString(), entry.end.toString(), minutes)).toString()
            val previous = existing.remove(key)
            if (previous?.second == signature) continue
            val id = previous?.first
            val eventIndex = operations.size
            val event = if (id == null) ContentProviderOperation.newInsert(events)
                else ContentProviderOperation.newUpdate(ContentUris.withAppendedId(events, id))
            operations += event.withValues(ContentValues().apply {
                put(Events.CALENDAR_ID, calendar)
                put(Events._SYNC_ID, key)
                put(Events.SYNC_DATA1, signature)
                put(Events.TITLE, entry.title)
                put(Events.EVENT_LOCATION, entry.location)
                put(Events.DESCRIPTION, entry.description)
                put(Events.EVENT_TIMEZONE, campusZone.id)
                put(Events.DTSTART, entry.start.atZone(campusZone).toInstant().toEpochMilli())
                put(Events.DTEND, entry.end.atZone(campusZone).toInstant().toEpochMilli())
                put(Events.HAS_ALARM, if (minutes.isEmpty()) 0 else 1)
            }).build()
            if (id != null) operations += ContentProviderOperation.newDelete(reminders)
                .withSelection("${Reminders.EVENT_ID}=?", arrayOf(id.toString())).build()
            for (minute in minutes) {
                val reminder = ContentProviderOperation.newInsert(reminders)
                    .withValue(Reminders.METHOD, Reminders.METHOD_ALERT).withValue(Reminders.MINUTES, minute)
                if (id == null) reminder.withValueBackReference(Reminders.EVENT_ID, eventIndex)
                else reminder.withValue(Reminders.EVENT_ID, id)
                operations += reminder.build()
            }
            if (operations.size >= 80) flush()
        }
        for ((id, _) in existing.values) {
            operations += ContentProviderOperation.newDelete(ContentUris.withAppendedId(events, id)).build()
            if (operations.size >= 80) flush()
        }
        flush()
    }

    companion object {
        private val lock = Mutex()
        private val lastFailure = MutableStateFlow<String?>(null)
        val syncFailure = lastFailure.asStateFlow()
        val permissions = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
    }
}
