package icu.gxb.xzhmu_toolkit

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import java.time.LocalDateTime

internal const val refreshCourseAction = "icu.gxb.xzhmu_toolkit.REFRESH_COURSE"

internal class CourseAlarms(private val context: Context) {
    private val preferences = context.getSharedPreferences("course-alarms", Context.MODE_PRIVATE)
    private val alarms = checkNotNull(context.getSystemService(AlarmManager::class.java))
    private val notifications = AcademicNotifications(context)
    val enabled get() = preferences.getBoolean("enabled", false)
    val minutes get() = preferences.getInt("minutes", 10)
    val precise get() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    suspend fun configure(db: ToolkitDatabase, active: Boolean, leadMinutes: Int = minutes) {
        require(leadMinutes in courseLeadMinutes)
        if (active) {
            notifications.createChannel(courseChannel)
            check(notifications.allowed(courseChannel)) { "请先允许常驻课程通知" }
        }
        check(preferences.edit().putBoolean("enabled", active).putInt("minutes", leadMinutes).commit()) {
            "无法保存课程通知设置"
        }
        refresh(db)
    }

    private fun alarmIntent() = PendingIntent.getBroadcast(context, courseNoticeId,
        Intent(context, CourseAlarmReceiver::class.java).setAction(refreshCourseAction),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    suspend fun refresh(db: ToolkitDatabase) = updateLock.withLock {
        if (!enabled || !notifications.allowed(courseChannel)) {
            alarms.cancel(alarmIntent())
            notifications.cancel(courseNoticeId)
            return@withLock
        }
        val today = java.time.LocalDate.now(campusZone)
        val classes = db.withTransaction {
            val dao = db.dao()
            val terms = dao.terms().map(StoredTerm::toTerm)
            terms.filter { it.dateFor(it.weeks, 7) >= today }.flatMap { term ->
                val version = dao.latestTimetable(term.id)?.toVersion() ?: return@flatMap emptyList()
                term.homeClasses(version).filter { it.date >= today && terms.homeTermAt(it.date)?.id == term.id }
            }
        }
        val window = courseWindow(classes, LocalDateTime.now(campusZone), minutes)
        val whenToUpdate = window.updateAt?.campusMillis()
        val pending = alarmIntent()
        when {
            whenToUpdate == null -> alarms.cancel(pending)
            Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms() ->
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenToUpdate, pending)
            else -> alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenToUpdate, pending)
        }
        val notice = window.notice
        if (notice == null) {
            notifications.cancel(courseNoticeId)
        } else {
            val preparation = notice.visit?.let { visit ->
                db.dao().settingJson(visitPreparationsKey)?.let { json ->
                    readVisitPreparations(JSONArray(json).getJSONObject(0))[visit.visitId]
                }
            }
            notifications.postCourse(notice, preparation)
        }
    }

    private companion object {
        val updateLock = Mutex()
    }
}

class CourseAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            refreshCourseAction, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> Unit
            else -> return
        }
        val app = context.applicationContext
        val alarms = CourseAlarms(app)
        if (!alarms.enabled) return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ToolkitDatabase.withDatabase(app) { db -> alarms.refresh(db) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("CourseAlarm", "课程通知更新失败", error)
            } finally {
                result.finish()
            }
        }
    }
}
