package icu.gxb.xzhmu_toolkit

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OnlineCaptureTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val monday = LocalDate.of(2026, 8, 31)
    private val grade = CourseRecord(kch = "MED01", kcmc = "解剖学", xf = "4", cj = "80", sfxwkc = "是")
    private val lab = ClassSession("实验", 1, 1, 6, 7, location = "实验楼")
    private val lecture = ClassSession("解剖学", 1, 1, 1, 2, location = "教学楼")
    private val timetable = TimetableCapture("2026/3", "第一学期", listOf(lecture, lab))
    private val exam = Exam("MED01", "解剖学", "2026-09-01(09:00-11:00)", "A101", "", "期中", "", "闭卷")
    private val exams = ExamCapture(timetable.term, timetable.label, listOf(exam))
    private val plan = TeachingPlan("临床医学", 4.0, listOf(PlannedCourse("MED01", "解剖学", 4.0, "", "", "")), "A")

    @Test
    fun limitsHistoryAfterSortingAndPreservesEveryChangeInBackup() = runBlocking {
        val name = "history-${UUID.randomUUID()}.db"
        val database = Room.databaseBuilder(context, ToolkitDatabase::class.java, name).build()
        try {
            val store = ToolkitStore(database)
            val originals = List(101) { grade.copy(kch = "MED$it", kcmc = "课程 $it") }
            val changed = originals.map { it.copy(cj = "83") }
            val time = 1_800_000_000L
            store.applyOnlineCapture(CaptureBatch(grades = originals), time)
            store.applyOnlineCapture(CaptureBatch(grades = changed), time + 1)
            val batch = store.load().unreadChanges.map { it.id }.sorted()
            assertEquals(101, batch.size)
            store.markChangesRead(listOf(batch.first()))
            store.applyOnlineCapture(CaptureBatch(grades = changed.dropLast(1) + changed.last().copy(cj = "85")), time + 2)
            val recent = store.recentChanges()
            assertEquals(100, recent.size)
            assertEquals(time + 2, recent.first().capturedAt)
            assertEquals(batch.take(99), recent.drop(1).map { it.id })
            assertEquals(listOf(batch.first()), recent.filter { it.isRead }.map { it.id })
            assertEquals(recent.take(2), store.recentChanges(2))
            val backup = BackupDocument.parse(store.exportBackup().encode())
            assertEquals(102, backup.data.getJSONArray("academicChanges").length())
            store.markChangesRead(listOf(recent.first().id))
            store.restoreBackup(store.previewBackup(backup), replace = true)
            assertEquals(recent, store.recentChanges())
            assertEquals(101, store.load().unreadChanges.size)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    fun savesSuccessfulCapturesOnceAndRestoresPendingTermsAndIndividualReads() = runBlocking {
        val name = "online-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, ToolkitDatabase::class.java, name).build()
        var database = open()
        try {
            val time = 1_800_000_000L
            val initial = CaptureBatch(listOf(grade), plan = plan, exams = exams, timetable = timetable)
            var store = ToolkitStore(database)
            store.applyOnlineCapture(initial, time)
            assertTrue(store.load().unreadChanges.isEmpty())
            assertEquals(timetable.sessions, store.load().pendingTimetables.single().sessions)
            assertEquals(plan.copy(savedAt = time), store.load().rawPlan)
            val identifiedPlan = plan.copy(sourceId = "plan-key")
            val checks = store.applyOnlineCapture(CaptureBatch(plan = identifiedPlan), time + 5)
            assertEquals("无变化", checks.getValue(CaptureKind.Plan))
            database.close()
            database = open()
            store = ToolkitStore(database)
            assertEquals(timetable.term, store.load().pendingTimetables.single().term)
            assertEquals(identifiedPlan.copy(savedAt = time), store.load().rawPlan)
            assertTrue(store.load().unreadChanges.isEmpty())
            assertEquals(time + 5, store.load().lastModuleChecks.getValue(CaptureKind.Plan).checkedAt)
            val changed = initial.copy(grades = listOf(grade.copy(cj = "90")), plan = plan.copy(graduationCredits = 8.0),
                exams = exams.copy(exams = listOf(exam.copy(venue = "A102"))),
                timetable = timetable.copy(sessions = listOf(lecture.copy(location = "B201"))))
            listOf(async { store.applyOnlineCapture(changed, time + 10) },
                async { store.applyOnlineCapture(changed, time + 10) }).awaitAll()
            val data = store.load()
            assertEquals(5, data.unreadChanges.size)
            assertEquals(2, data.gradeHistory.size)
            val gradeChange = data.unreadChanges.single { it.kind == CaptureKind.Grades }
            assertTrue(gradeChange.details.any { it.contains("80 → 90") })
            assertTrue(gradeChange.details.any { it.contains("总 GPA") })
            assertTrue(gradeChange.details.any { it.contains("学位 GPA") })
            val examChange = data.unreadChanges.single { it.kind == CaptureKind.Exams }
            assertEquals("A101", examChange.beforeExam?.venue)
            assertEquals("A102", examChange.afterExam?.venue)
            assertEquals(lab, data.unreadChanges.single { it.action == "取消" }.beforeSession)
            val planChange = data.unreadChanges.single { it.kind == CaptureKind.Plan }
            assertTrue(planChange.details.single().startsWith("毕业学分 "))
            assertEquals(identifiedPlan.sourceId, planChange.before?.getString("sourceId"))
            assertEquals(plan.sourceId, planChange.after?.getString("sourceId"))
            assertEquals(8.0, data.rawPlan?.graduationCredits)
            store.markChangesRead(listOf(gradeChange.id))
            val expectedIds = data.unreadChanges.map { it.id }.toSet() - gradeChange.id
            store.applyOnlineCapture(initial, time + 1)
            assertEquals("90", store.load().grades.single().cj)
            store.applyOnlineCapture(CaptureBatch(exams = changed.exams), time + 20, listOf("成绩同步失败"))
            assertEquals(time + 10, store.load().lastModuleChecks.getValue(CaptureKind.Grades).checkedAt)
            assertEquals(time + 20, store.load().lastModuleChecks.getValue(CaptureKind.Exams).checkedAt)
            val backup = BackupDocument.parse(store.exportBackup().encode())
            store.configurePendingTerm(timetable.term, monday, 8)
            assertEquals("已保存课表", store.load().lastModuleChecks.getValue(CaptureKind.Timetable).summary)
            assertEquals(changed.timetable?.sessions, store.latestTimetable(timetable.term)?.sessions)
            store.markChangesRead(expectedIds.toList())
            store.restoreBackup(store.previewBackup(backup), replace = true)
            database.close()
            database = open()
            store = ToolkitStore(database)
            assertEquals(expectedIds, store.load().unreadChanges.map { it.id }.toSet())
            assertEquals("B201", store.load().pendingTimetables.single().sessions.single().location)
            store.configurePendingTerm(timetable.term, monday, 8)
            store.applyOnlineCapture(changed, time + 30)
            assertEquals(expectedIds, store.load().unreadChanges.map { it.id }.toSet())
            assertEquals(1, store.timetableHistory(timetable.term).size)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    fun migratesTheExistingBaselineAndImportsVersionTwoWithoutInventingChanges() = runBlocking {
        val name = "migration-${UUID.randomUUID()}.db"
        val records = JSONArray(listOf(grade.toJson())).toString()
        val profile = "00000000-0000-0000-0000-000000000000"
        val schema = instrumentation.context.assets.open("${ToolkitDatabase::class.java.name}/1.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.openOrCreateDatabase(name, android.content.Context.MODE_PRIVATE, null).use {
            for (entity in schema.getJSONArray("entities").objects()) {
                val table = entity.getString("tableName")
                val definitions = listOf(entity) + entity.optJSONArray("indices")?.objects().orEmpty()
                for (definition in definitions) {
                    it.execSQL(definition.getString("createSql").replace("\${TABLE_NAME}", table))
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (index in 0 until setup.length()) it.execSQL(setup.getString(index))
            it.version = schema.getInt("version")
            it.execSQL("INSERT INTO profiles VALUES (?, ?, ?, ?)", arrayOf<Any>(profile, "默认档案", 10, "xzhmu"))
            it.execSQL("INSERT INTO grade_snapshots VALUES (?, ?, ?, ?, ?)", arrayOf<Any>("snapshot", profile, "webview", 10, records))
        }
        val database = Room.databaseBuilder(context, ToolkitDatabase::class.java, name).build()
        try {
            val store = ToolkitStore(database)
            assertEquals("snapshot", store.load().gradeHistory.single().id)
            val baseline = CaptureBatch(grades = listOf(grade))
            store.applyOnlineCapture(baseline, 20)
            assertTrue(store.load().unreadChanges.isEmpty())
            val old = JSONObject(store.exportBackup().encode()).put("version", 2)
            listOf("academicChanges", "syncChecks", "pendingTimetables").forEach(old.getJSONObject("data")::remove)
            val imported = BackupDocument.parse(old.toString())
            val patch = RecordPatch(grade.recordKey, false, mapOf("cj" to "95"))
            store.setSetting(recordOverridesKey, RecordOverrides(listOf(patch)).toJson())
            store.applyOnlineCapture(baseline.copy(grades = listOf(grade.copy(cj = "85"))), 30)
            assertEquals("95", store.load().grades.single().cj)
            assertFalse(store.load().unreadChanges.single().details.any { it.contains("GPA") })
            store.restoreBackup(store.previewBackup(imported), replace = true)
            store.applyOnlineCapture(baseline, 40)
            assertTrue(store.load().unreadChanges.isEmpty())
            assertEquals("snapshot", store.load().gradeHistory.single().id)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    fun preservesAmbiguousRetakesAndExamsAsSeparateEntries() {
        val oldGrades = listOf(grade.copy(cj = "50"), grade.copy(cj = "60"))
        val newGrades = listOf(grade.copy(cj = "70"), grade.copy(cj = "80"))
        val oldExams = listOf(exam, exam.copy(venue = "A102"))
        val newExams = listOf(exam.copy(venue = "A103"), exam.copy(venue = "A104"))
        for (changes in listOf(gradeChanges(oldGrades, newGrades, RecordOverrides()), examChanges(oldExams, newExams))) {
            assertEquals(2, changes.count { it.before == null })
            assertEquals(2, changes.count { it.after == null })
        }
        assertTrue(gradeChanges(oldGrades, oldGrades.reversed(), RecordOverrides()).isEmpty())
        assertTrue(gradeChanges(oldGrades, oldGrades.map { it.copy(cjbz = "") }, RecordOverrides()).isEmpty())
        assertTrue(examChanges(oldExams, oldExams.reversed()).isEmpty())
        val first = grade.copy(xnmmc = "2025-2026", xqmmc = "第一学期")
        val second = first.copy(xqmmc = "第二学期", cj = "90")
        val nextYear = first.copy(xnmmc = "2026-2027", cj = "90")
        for (otherTerm in listOf(second, nextYear)) {
            val changes = gradeChanges(listOf(first), listOf(otherTerm), RecordOverrides())
            assertEquals(1, changes.count { it.before == null })
            assertEquals(1, changes.count { it.after == null })
        }
        val coded = first.copy(xnm = "2025", xqm = "3", cj = "90")
        val sameTerm = gradeChanges(listOf(first), listOf(coded), RecordOverrides()).single()
        assertEquals("80", sameTerm.before?.getString("cj"))
        assertEquals("90", sameTerm.after?.getString("cj"))
    }
}
