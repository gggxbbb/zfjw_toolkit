package icu.gxb.xzhmu_toolkit

import androidx.room.withTransaction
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
