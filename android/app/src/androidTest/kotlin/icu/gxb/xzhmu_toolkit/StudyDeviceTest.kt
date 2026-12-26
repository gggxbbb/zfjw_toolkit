package icu.gxb.xzhmu_toolkit

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.material3.lightColorScheme
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID

class StudyDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val manager get() = checkNotNull(context.getSystemService(NotificationManager::class.java))

    @Test fun combinesUnreadModuleCountsAndClearsLastReadNotice() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("studyDevice") == "isolated")
        val notifications = AcademicNotifications(context)
        assumeTrue(notifications.allowed(updateChannel) && manager.activeNotifications.none { it.id == syncNoticeId })
        fun current() = manager.activeNotifications.firstOrNull { it.id == syncNoticeId }?.notification
        suspend fun checkNotice(text: String) = withTimeout(5_000) {
            while (current()?.extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() != text) delay(50)
        }
        try {
            notifications.postChanges(listOf(CaptureKind.Exams, CaptureKind.Grades, CaptureKind.Exams))
            checkNotice("成绩 1 项 · 考表 2 项")
            assertEquals("教务更新 · 3 项未读", current()!!.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
            notifications.postChanges(listOf(CaptureKind.Grades), refreshOnly = true)
            checkNotice("成绩 1 项")
            notifications.postChanges(emptyList(), refreshOnly = true)
            withTimeout(5_000) { while (current() != null) delay(50) }
        } finally {
            notifications.cancel(syncNoticeId)
        }
    }

    @Test fun exportsSelectedFieldsToAReadablePngWithScopedSharing() {
        val exam = Exam("101", "临床医学专业综合能力考核（内科学、外科学、妇产科学、儿科学）",
            "2027-01-04(09:00-11:00)", "第一教学楼 101 教室", "主校区", "期末", "个人备注", "闭卷")
        val hidden = ExamCardEntry.from(exam, null)
        assertEquals("主校区 · 第一教学楼 101 教室", hidden.place)
        val visible = ExamCardEntry.from(exam, "15")
        assertTrue(visible.place.endsWith("座位 15"))
        assertFalse(visible.toString().contains("个人备注"))
        val bitmap = renderExamCard("2026-2027 学年第一学期", List(6) { if (it == 0) visible else hidden },
            lightColorScheme(), 1, 2)
        val png = cacheExamCard(context, bitmap)
        try {
            val intent = examCardIntent(context, png)
            assertEquals(Intent.ACTION_SEND, intent.action)
            assertEquals("image/png", intent.type)
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
            val uri = checkNotNull(intent.clipData).getItemAt(0).uri!!
            assertEquals("${context.packageName}.examcards", uri.authority)
            assertEquals("content", uri.scheme)
            assertEquals("image/png", context.contentResolver.getType(uri))
            val decoded = checkNotNull(context.contentResolver.openInputStream(uri)).use { BitmapFactory.decodeStream(it) }
            assertEquals(1080, decoded.width)
            assertTrue(decoded.height > 1800)
            assertTrue(bitmap.sameAs(decoded))
            decoded.recycle()
        } finally {
            bitmap.recycle()
            png.delete()
        }
    }

    @Test fun schedulesActualCourseAndCancelsItsNotificationWhenDisabled() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("studyDevice") == "isolated")
        val alarms = CourseAlarms(context)
        assumeTrue(!alarms.enabled && AcademicNotifications(context).permitted)
        val name = "course-alarm-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, ToolkitDatabase::class.java, name).build()
        val now = LocalDateTime.now(campusZone)
        val date = now.toLocalDate()
        val term = StoredTerm("2026/3", "课程通知检查", date.monday().toEpochDay(), 2, Instant.now().epochSecond)
        val first = ClassSession("内科学", 1, date.dayOfWeek.value, 1, 12,
            TeachingType.values.single { it.label == "见习" }, location = "教学楼 101")
        val later = first.copy(name = "外科学", start = 13, end = 13, teachingType = null, location = "教学楼 102")
        val version = StoredTimetable("notification-check", term.id, term.checkedAt, listOf(first, later))
        try {
            db.dao().putTerms(listOf(term))
            db.dao().insertVersions(listOf(version))
            val visit = CampusClass(term.id, date, first)
            ToolkitStore(db).savePreparation(visit.visitId, VisitPreparation("门诊大厅",
                listOf(VisitItem("听诊器", true), VisitItem("白大褂", false))))
            alarms.configure(db, true, 15)
            val expected = courseWindow(term.toTerm().homeClasses(version.toVersion()), now, 15).notice
            if (expected == null) {
                assertNull(manager.activeNotifications.firstOrNull { it.id == courseNoticeId })
            } else {
                val notice = withTimeout(5_000) {
                    while (manager.activeNotifications.none { it.id == courseNoticeId }) delay(50)
                    manager.activeNotifications.first { it.id == courseNoticeId }.notification
                }
                assertEquals(expected.title, notice.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
                val detail = notice.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
                assertTrue(detail.contains(expected.location))
                assertEquals(expected.course == visit, detail.contains("集合 · 门诊大厅"))
                assertEquals(expected.course == visit, detail.contains("待带 · 白大褂"))
                assertFalse(detail.contains("听诊器"))
                assertTrue(notice.flags and Notification.FLAG_ONGOING_EVENT != 0)
                assertTrue(notice.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
                assertTrue(notice.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
                assertEquals(expected.deadline.campusMillis(), notice.`when`)
                assertNotNull(notice.contentIntent)
                if (Build.VERSION.SDK_INT >= 36) {
                    val promoted = notice.flags and Notification.FLAG_PROMOTED_ONGOING != 0
                    android.util.Log.i("StudyDevice", "allowed=${manager.canPostPromotedNotifications()} " +
                        "eligible=${notice.hasPromotableCharacteristics()} promoted=$promoted")
                    if (manager.canPostPromotedNotifications()) assertTrue(notice.hasPromotableCharacteristics())
                }
            }
        } finally {
            alarms.configure(db, false, 10)
            db.close()
            context.deleteDatabase(name)
        }
        withTimeout(5_000) {
            while (manager.activeNotifications.any { it.id == courseNoticeId }) delay(50)
        }
        Unit
    }

    @Test fun schedulesModulesIndependentlyAndHandlesAnUnsignedDevice() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("studyDevice") == "isolated")
        val schedule = ModuleSchedule(context)
        val worker = WorkManager.getInstance(context)
        val grades = CaptureKind.Grades
        val plan = CaptureKind.Plan
        assumeTrue(schedule.interval(grades) == 0 && schedule.interval(plan) == 0 && !schedule.notifyChanges)
        assumeTrue(!SyncEnvironment.read(context).hasCookie)
        fun pending(kind: CaptureKind) = worker.getWorkInfosForUniqueWork(schedule.workName(kind)).get()
            .filterNot { it.state.isFinished }
        try {
            schedule.configure(grades, 30)
            schedule.configure(plan, 10080)
            assertEquals(30 * 60_000L, pending(grades).single().periodicityInfo!!.repeatIntervalMillis)
            assertEquals(10080 * 60_000L, pending(plan).single().periodicityInfo!!.repeatIntervalMillis)
            assertEquals(NetworkType.CONNECTED, pending(plan).single().constraints.requiredNetworkType)
            schedule.configure(plan, 0)
            assertTrue(pending(plan).isEmpty())
            assertEquals(1, pending(grades).size)
            schedule.setNotifications(true)
            runScheduledModule(grades)
            assertTrue(schedule.loginNeeded(grades))
            assertFalse(schedule.loginNeeded(plan))
            withTimeout(5_000) {
                while (manager.activeNotifications.none { it.id == loginNoticeId }) delay(50)
            }
        } finally {
            schedule.setNotifications(false)
            schedule.configure(grades, 0)
            schedule.configure(plan, 0)
        }
        assertTrue(pending(grades).isEmpty())
    }

    @Test fun syncsOnlyRequestedModuleUsingExistingCampusSession() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveCampus") == "module")
        val schedule = ModuleSchedule(context)
        val kind = CaptureKind.Exams
        assumeTrue(schedule.interval(kind) == 0 && SyncEnvironment.read(context).hasCookie)
        ToolkitDatabase.withDatabase(context) { db ->
            val before = db.dao().checks()
            val started = Instant.now().epochSecond
            try {
                schedule.configure(kind, 60)
                runScheduledModule(kind)
                assertFalse(schedule.report(kind), schedule.loginNeeded(kind))
                val after = db.dao().checks()
                assertTrue(schedule.report(kind), after.any { it.scope.startsWith("Exams/") && it.checkedAt >= started })
                assertEquals(before.filterNot { it.scope.startsWith("Exams/") }, after.filterNot { it.scope.startsWith("Exams/") })
            } finally {
                schedule.configure(kind, 0)
            }
        }
    }

    private suspend fun runScheduledModule(kind: CaptureKind) {
        val work = WorkManager.getInstance(context)
        val schedule = ModuleSchedule(context)
        val request = OneTimeWorkRequestBuilder<ModuleSyncWorker>().setInputData(workDataOf(
            ModuleSchedule.moduleKey to kind.name, ModuleSchedule.intervalKey to schedule.interval(kind))).build()
        try {
            work.enqueue(request).result.get()
            val state = withTimeout(160_000) {
                work.getWorkInfoByIdFlow(request.id).first { it != null && (it.state.isFinished || it.runAttemptCount >= 1 &&
                    it.state == WorkInfo.State.ENQUEUED) }
            }
            assertEquals(schedule.report(kind), WorkInfo.State.SUCCEEDED, state?.state)
        } finally {
            work.cancelWorkById(request.id).result.get()
        }
    }
}
