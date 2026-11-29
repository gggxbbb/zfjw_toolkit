package icu.gxb.xzhmu_toolkit

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONArray
import java.time.Instant
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class SilentSyncReviewTest {
    @Test
    fun remembersTheConfirmedPlanIdentityAndSaveTimeInStorageAndBackup() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, ToolkitDatabase::class.java).build()
        try {
            val store = ToolkitStore(database)
            val plan = parseTeachingPlan(jsonObject(
                "programName" to "临床医学", "planId" to "PLAN-A/2026",
                "courses" to JSONArray(listOf(jsonObject("kch" to "MED01", "kcmc" to "解剖学", "xf" to "4"))),
            ))
            assertEquals("PLAN-A/2026", plan.sourceId)
            store.saveCapture(CaptureBatch(plan = plan.copy(sourceId = null)), null, null, 1)
            val originalSavedAt = checkNotNull(store.load().rawPlan?.savedAt)
            val batch = CaptureBatch(plan = plan)
            val now = Instant.now().epochSecond
            val pending = checkNotNull(store.inspectSilentCapture(batch, now, emptyList()).pending)
            assertNull(store.load().rawPlan?.sourceId)
            assertEquals(originalSavedAt, store.load().rawPlan?.savedAt)
            store.savePendingSync(pending, null, 1)
            val saved = checkNotNull(store.load().rawPlan)
            val savedAt = checkNotNull(saved.savedAt)
            assertTrue(savedAt in now..Instant.now().epochSecond)
            assertEquals(plan.copy(savedAt = savedAt), saved)
            assertNull(store.inspectSilentCapture(batch, savedAt + 60, emptyList()).pending)
            assertEquals(savedAt, store.load().rawPlan?.savedAt)

            val backup = BackupDocument.parse(store.exportBackup().encode())
            store.saveCapture(CaptureBatch(plan = plan.copy(sourceId = "PLAN-B/2026")), null, null, 1)
            assertEquals("PLAN-B/2026", store.load().rawPlan?.sourceId)
            store.restoreBackup(store.previewBackup(backup), replace = true)
            assertEquals(saved, store.load().rawPlan)
        } finally {
            database.close()
        }
    }

    @Test
    fun updatesCheckTimesAndPersistsChangedDataOnlyAfterReview() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, ToolkitDatabase::class.java).build()
        try {
            val store = ToolkitStore(database)
            val monday = LocalDate.of(2026, 8, 31)
            val term = "2026/3"
            val label = "2026–2027 学年第一学期"
            val first = CourseRecord(kch = "MED01", kcmc = "解剖学", xf = "4", cj = "85")
            val second = CourseRecord(kch = "MED02", kcmc = "组织学", xf = "3", cj = "90")
            val classes = listOf(ClassSession("解剖学", 1, 1, 1, 2), ClassSession("组织学", 1, 2, 1, 2))
            val plan = TeachingPlan("临床医学", 8.0, listOf(
                PlannedCourse("MED01", "解剖学", 4.0, "2026", "1", "是"),
                PlannedCourse("MED02", "组织学", 3.0, "2026", "1", "否"),
            ))
            val exam = Exam("MED01", "解剖学考试", "2027-01-08(09:00-11:00)", "教学楼", "主校区", "", "", "闭卷")
            val initial = CaptureBatch(listOf(first, second), plan = plan, exams = ExamCapture(term, label, listOf(exam)),
                timetable = TimetableCapture(term, label, classes))
            val timetable = checkNotNull(initial.timetable)
            store.saveCapture(initial, TimetableReview(timetable, null, null, emptyList()), monday, 16)
            val now = Instant.now().epochSecond + 60
            val reordered = initial.copy(grades = listOf(second, first), plan = plan.copy(courses = plan.courses.reversed()),
                timetable = timetable.copy(sessions = classes.reversed()))
            val equal = store.inspectSilentCapture(reordered, now, emptyList())
            assertNull(equal.pending)
            assertEquals(CaptureKind.entries.associateWith { "无变化" }, equal.summaries)
            store.load().let {
                assertEquals(1, it.gradeHistory.size)
                assertEquals(now, it.exams.single().checkedAt)
                assertEquals(now, it.terms.single().checkedAt)
                assertEquals(now, it.syncPreferences.lastSilentAt)
            }
            val old = canonical(store.exportBackup().data)
            val revised = initial.copy(
                grades = listOf(first.copy(cj = "95"), second), plan = plan.copy(graduationCredits = 9.0),
                exams = checkNotNull(initial.exams).copy(exams = listOf(exam.copy(venue = "实验楼"))),
                timetable = timetable.copy(sessions = listOf(classes.first().copy(location = "实验楼"), ClassSession("生理学", 1, 3, 1, 2))),
            )
            val pending = checkNotNull(store.inspectSilentCapture(revised, now + 60, emptyList()).pending)
            assertEquals(old, canonical(store.exportBackup().data))
            assertEquals(4, pending.updateCount)
            assertEquals(setOf("新增", "取消", "调整"), pending.timetableReview?.changes?.map(SessionChange::action)?.toSet())
            store.savePendingSync(pending, monday, 16)
            val saved = store.load()
            assertEquals(2, saved.gradeHistory.size)
            assertEquals(95.0, saved.grades.first().score)
            assertEquals(9.0, saved.rawPlan?.graduationCredits)
            assertEquals("实验楼", saved.exams.single().exams.single().venue)
            assertEquals(2, store.timetableHistory(term).size)
            assertTrue(saved.syncPreferences.lastSilentAt > now)
            assertThrows(IllegalStateException::class.java) { runBlocking { store.savePendingSync(pending, monday, 16) } }
        } finally {
            database.close()
        }
        Unit
    }
}
