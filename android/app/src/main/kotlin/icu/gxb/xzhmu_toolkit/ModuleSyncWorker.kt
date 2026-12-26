package icu.gxb.xzhmu_toolkit

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import java.time.Instant

class ModuleSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    private val schedule = ModuleSchedule(applicationContext)
    private val notifications = AcademicNotifications(applicationContext)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val kind = CaptureKind.entries.firstOrNull { it.name == inputData.getString(ModuleSchedule.moduleKey) }
            ?: return@withContext Result.failure()
        val minutes = inputData.getInt(ModuleSchedule.intervalKey, 0)
        if (minutes == 0 || minutes != schedule.interval(kind)) return@withContext Result.success()
        try {
            AcademicCaptureAccess.scheduled {
                withContext(Dispatchers.IO) {
                    if (schedule.interval(kind) != minutes) Result.success()
                    else ToolkitDatabase.withDatabase(applicationContext) { db -> sync(db, kind) }
                }
            } ?: Result.retry()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e("ModuleSync", "${kind.label}定时同步失败", error)
            schedule.record(kind, "定时同步失败，请打开同步进度重试")
            Result.failure()
        }
    }

    private fun retry() = if (runAttemptCount < 2) Result.retry() else Result.failure()

    private suspend fun sync(db: ToolkitDatabase, kind: CaptureKind): Result {
        val store = ToolkitStore(db)
        val before = store.load()
        val environment = SyncEnvironment.read(applicationContext)
        if (!environment.connected || before.syncPreferences.wifiOnly && !environment.wifi) {
            schedule.record(kind, if (environment.connected) "等待连接 Wi-Fi" else "等待网络恢复")
            return retry()
        }
        if (!environment.hasCookie) {
            needLogin(kind, CampusSessions(SessionHealth.NotSignedIn, SessionHealth.NotSignedIn))
            return Result.success()
        }
        var summaries = emptyMap<CaptureKind, String>()
        var checkedAt = Instant.now().epochSecond
        val outcome = withContext(Dispatchers.Main) {
            val runner = HeadlessCapture(applicationContext, CapturePurpose.DataSync, before.rawPlan?.sourceId,
                kinds = listOf(kind)) { batch, issues, _ ->
                async(Dispatchers.IO) {
                    AcademicCaptureAccess.dataAccess.withLock {
                        checkedAt = Instant.now().epochSecond
                        summaries = store.applyOnlineCapture(batch, checkedAt, issues)
                    }
                }
            }
            runner.run {}
        }
        if (outcome.sessions.portal == SessionHealth.Expired) {
            needLogin(kind, outcome.sessions)
            return Result.success()
        }
        AcademicCaptureAccess.reports.emit(ScheduledReport(summaries, checkedAt, outcome.issues, outcome.sessions))
        val summary = summaries[kind]
        if (summary == null) {
            schedule.record(kind, outcome.issues.firstOrNull() ?: "未收到学校数据，请手动同步")
            return retry()
        }
        schedule.record(kind, summary)
        schedule.clearLoginRequests()
        notifications.cancel(loginNoticeId)
        if (schedule.notifyChanges) {
            val known = before.unreadChanges.mapTo(mutableSetOf()) { it.id }
            val unread = db.dao().unreadChanges()
            if (unread.any { it.id !in known && it.kind == kind.name }) {
                notifications.postChanges(unread.map { CaptureKind.valueOf(it.kind) })
            }
        }
        if (kind == CaptureKind.Timetable) CourseAlarms(applicationContext).refresh(db)
        if (kind == CaptureKind.Timetable || kind == CaptureKind.Exams) SystemCalendar(applicationContext).refresh(db)
        return Result.success()
    }

    private suspend fun needLogin(kind: CaptureKind, sessions: CampusSessions) {
        val reason = "需要登录数字徐医"
        val first = CaptureKind.entries.none(schedule::loginNeeded)
        schedule.record(kind, reason, needsLogin = true)
        if (first && schedule.notifyChanges) notifications.requestLogin()
        AcademicCaptureAccess.reports.emit(ScheduledReport(emptyMap(), Instant.now().epochSecond,
            listOf("${kind.label}：$reason"), sessions))
    }
}
