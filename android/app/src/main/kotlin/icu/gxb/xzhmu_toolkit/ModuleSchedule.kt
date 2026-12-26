package icu.gxb.xzhmu_toolkit

import android.content.Context
import androidx.work.*
import java.time.Instant
import java.util.concurrent.TimeUnit

internal val moduleIntervals = listOf(0, 30, 60, 180, 360, 720, 1440, 10080)
internal fun moduleIntervalLabel(minutes: Int) = when (minutes) {
    0 -> "关闭"
    30 -> "每 30 分钟"
    1440 -> "每天"
    10080 -> "每周"
    else -> "每 ${minutes / 60} 小时"
}

internal class ModuleSchedule(context: Context) {
    private val app = context.applicationContext
    val preferences = app.getSharedPreferences("module-sync", Context.MODE_PRIVATE)
    val notifyChanges get() = preferences.getBoolean("notify", false)
    fun interval(kind: CaptureKind) = preferences.getInt(kind.name, 0)
    fun workName(kind: CaptureKind) = "academic.periodic.${kind.name}"
    fun report(kind: CaptureKind) = preferences.getString("report.${kind.name}", null)
    fun reportedAt(kind: CaptureKind) = preferences.getLong("checked.${kind.name}", 0L)
    fun loginNeeded(kind: CaptureKind) = preferences.getBoolean("login.${kind.name}", false)

    fun clearLoginRequests() {
        val pending = CaptureKind.entries.filter(::loginNeeded)
        if (pending.isEmpty()) return
        val editor = preferences.edit()
        for (kind in pending) {
            editor.remove("login.${kind.name}").remove("checked.${kind.name}").remove("report.${kind.name}")
        }
        editor.apply()
    }

    fun setNotifications(enabled: Boolean) {
        check(preferences.edit().putBoolean("notify", enabled).commit()) { "保存定时同步通知设置失败" }
        if (!enabled) clearNotifications()
    }

    private fun clearNotifications() {
        val notices = AcademicNotifications(app)
        notices.cancel(syncNoticeId)
        notices.cancel(loginNoticeId)
    }

    fun record(kind: CaptureKind, text: String, needsLogin: Boolean = false) {
        check(preferences.edit().putString("report.${kind.name}", text)
            .putLong("checked.${kind.name}", Instant.now().epochSecond)
            .putBoolean("login.${kind.name}", needsLogin).commit()) { "无法保存定时同步状态" }
    }

    fun configure(kind: CaptureKind, minutes: Int) {
        require(minutes in moduleIntervals)
        val scheduler = WorkManager.getInstance(app)
        val name = workName(kind)
        if (minutes == 0) {
            scheduler.cancelUniqueWork(name).result.get()
        } else {
            val request = PeriodicWorkRequestBuilder<ModuleSyncWorker>(minutes.toLong(), TimeUnit.MINUTES)
                .setInitialDelay(minutes.toLong(), TimeUnit.MINUTES)
                .setInputData(workDataOf(moduleKey to kind.name, intervalKey to minutes))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 5, TimeUnit.MINUTES)
                .build()
            scheduler.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
                .result.get()
        }
        check(preferences.edit().putInt(kind.name, minutes)
            .remove("report.${kind.name}").remove("checked.${kind.name}").remove("login.${kind.name}").commit()) {
            "保存${kind.label}定时同步设置失败"
        }
        if (CaptureKind.entries.none { interval(it) != 0 }) clearNotifications()
    }

    companion object {
        const val moduleKey = "module"
        const val intervalKey = "interval"
    }
}
