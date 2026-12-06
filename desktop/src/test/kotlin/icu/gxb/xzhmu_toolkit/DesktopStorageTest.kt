package icu.gxb.xzhmu_toolkit

import biweekly.Biweekly
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class DesktopStorageTest {
    private suspend fun withDatabase(context: StorageContext, action: suspend (ToolkitDatabase) -> Unit) {
        val database = ToolkitDatabase.open(context)
        try { action(database) } finally { database.close() }
    }

    @Test
    fun desktopDatabasePersistsAndRestoresCalendarAndGrades() = runBlocking {
        val testRoot = Path.of("build", "verification")
        Files.createDirectories(testRoot)
        val profile = StorageContext(Files.createTempDirectory(testRoot, "profile-"))
        val restored = StorageContext(Files.createTempDirectory(testRoot, "restore-"))
        val term = "2026/3"
        val grade = CourseRecord(kch = "AN01", kcmc = "人体解剖学", xf = "4", bfzcj = "90")
        val session = ClassSession("人体解剖学", 1, 2, 2, 3, TeachingType.values.first(), location = "教学楼")
        val capture = TimetableCapture(term, "2026-2027学年第1学期", listOf(session))
        val exam = Exam("AN01", "人体解剖学", "2027-01-08(09:00-11:00)", "教学楼", "", "期末", "", "")
        withDatabase(profile) { db ->
            val store = ToolkitStore(db)
            store.saveGrades("manual", listOf(grade))
            store.saveTimetable(capture, LocalDate.of(2026, 8, 31), 20, null)
            store.applyOnlineCapture(CaptureBatch(exams = ExamCapture(term, capture.label, listOf(exam))), 1_800_000_000L)
            store.setSetting(showTimetableWeekendsFlag, false)
        }
        val backup = profile.directory.resolve("徐医工具箱.json")
        withDatabase(profile) { db ->
            val store = ToolkitStore(db)
            assertEquals(grade.name, store.load().grades.single().name)
            DesktopDocuments.writeDocument(backup, store.exportBackup().encode().toByteArray())
            assertTrue(gradesCsv(store.load().grades).decodeToString().contains(grade.name))
        }
        withDatabase(restored) { db ->
            val store = ToolkitStore(db)
            val document = BackupDocument.parse(DesktopDocuments.readDocument(backup, 64 * 1024 * 1024))
            val preview = store.previewBackup(document)
            assertTrue(preview.conflicts.isEmpty())
            store.restoreBackup(preview, false)
            val data = store.load()
            assertEquals(grade.name, data.grades.single().name)
            assertEquals(session, store.latestTimetable(term)?.sessions?.single())
            assertEquals(exam, data.exams.single().exams.single())
            assertEquals(false, data.showTimetableWeekends)
            val calendar = SystemCalendar(restored)
            calendar.enable(db)
            for (kind in CalendarKind.entries) {
                val bytes = db.calendarFile(kind, calendar.minutes(kind))
                val event = Biweekly.parse(bytes.decodeToString()).first().events.single()
                assertEquals(grade.name, event.summary.value)
                assertEquals(kind.defaults.size, event.alarms.size)
                assertTrue(Files.isRegularFile(restored.directory.resolve("Calendars/徐医工具箱-${kind.label}.ics")))
            }
            val analysis = store.previewBackup(document)
            assertTrue(analysis.added.values.all { it == 0 })
            calendar.disable()
        }
    }
}
