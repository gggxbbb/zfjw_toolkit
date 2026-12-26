package icu.gxb.xzhmu_toolkit

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.time.LocalDateTime

internal const val courseChannel = "current_class"
internal const val updateChannel = "academic_updates"
internal const val courseNoticeId = 4101
internal const val syncNoticeId = 4102
internal const val loginNoticeId = 4103

internal enum class NoticeAction(val action: String) {
    Course("icu.gxb.xzhmu_toolkit.COURSE"),
    Updates("icu.gxb.xzhmu_toolkit.UPDATES"),
    SignIn("icu.gxb.xzhmu_toolkit.SIGN_IN"),
}

internal class AcademicNotifications(private val context: Context) {
    private val manager = checkNotNull(context.getSystemService(NotificationManager::class.java))
    val permitted get() = manager.areNotificationsEnabled()
    val promoted get() = Build.VERSION.SDK_INT >= 36 && manager.canPostPromotedNotifications()

    fun allowed(channel: String) = permitted && (Build.VERSION.SDK_INT < 26 ||
        manager.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE)

    fun createChannel(channel: String) {
        if (Build.VERSION.SDK_INT >= 26) {
            val course = channel == courseChannel
            manager.createNotificationChannel(NotificationChannel(channel,
                if (course) "常驻课程通知" else "定时同步提醒",
                if (course) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    private fun builder(channel: String, action: NoticeAction): NotificationCompat.Builder {
        val intent = Intent(context, MainActivity::class.java).setAction(action.action)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_academic_notice)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    private fun post(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return
        manager.notify(id, notification)
    }

    fun cancel(id: Int) = manager.cancel(id)

    fun postCourse(notice: CourseNotice, preparation: VisitPreparation?) {
        createChannel(courseChannel)
        if (!allowed(courseChannel)) return
        val until = notice.deadline.campusMillis()
        val remaining = until - System.currentTimeMillis()
        if (remaining <= 0) return
        val lines = notice.details(preparation)
        val notification = builder(courseChannel, NoticeAction.Course)
            .setContentTitle(notice.title)
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setWhen(until)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setTimeoutAfter(remaining)
            .setRequestPromotedOngoing(promoted)
            .setShortCriticalText(notice.deadline.format(studyClock))
            .build()
        post(courseNoticeId, notification)
    }

    fun requestLogin() {
        createChannel(updateChannel)
        if (!allowed(updateChannel)) return
        post(loginNoticeId, builder(updateChannel, NoticeAction.SignIn)
            .setContentTitle("定时同步需要登录")
            .setContentText("点按登录数字徐医，恢复教务同步")
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build())
    }

    fun postChanges(unread: List<CaptureKind>, refreshOnly: Boolean = false) {
        if (refreshOnly && manager.activeNotifications.none { it.id == syncNoticeId }) return
        if (unread.isEmpty()) {
            cancel(syncNoticeId)
            return
        }
        createChannel(updateChannel)
        if (!allowed(updateChannel)) return
        val counts = unread.groupingBy { it }.eachCount().toSortedMap()
        val detail = counts.entries.joinToString(" · ") { "${it.key.label} ${it.value} 项" }
        post(syncNoticeId, builder(updateChannel, NoticeAction.Updates)
            .setContentTitle("教务更新 · ${unread.size} 项未读")
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setSilent(refreshOnly)
            .setAutoCancel(true)
            .build())
    }
}

internal fun LocalDateTime.campusMillis() = atZone(campusZone).toInstant().toEpochMilli()
