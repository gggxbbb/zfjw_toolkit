package icu.gxb.xzhmu_toolkit

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ToolkitDatabaseTest {
    @Test
    fun roundTripsGradesScheduleExamsAndPreferencesInRoom() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "verification-${UUID.randomUUID()}.db"
        val database = Room.databaseBuilder(context, ToolkitDatabase::class.java, databaseName).build()
        try {
            val store = ToolkitStore(database)
            val retiredFlag = "jwgpa.feature_flags.timetable"
            assertTrue(store.load().dynamicColorEnabled)
            val grade = CourseRecord(kch = "1", kcmc = "采集成绩", xf = "4", bfzcj = "90")
            val edited = RecordPatch(grade.recordKey, false, mapOf("bfzcj" to "95"))
            val term = "2026/3"
            val date = LocalDate.of(2026, 8, 31)
            val session = ClassSession("课程", 1, 2, 2, 3, TeachingType.values.first())
            val capture = TimetableCapture(term, "2026-2027学年第1学期", listOf(session))
            val first = Exam("1", "考试", "2027-01-08(09:00-11:00)", "考场", "西校区", "", "", "")
            store.saveGrades("webview", listOf(grade))
            store.setSetting(recordOverridesKey, RecordOverrides(listOf(edited)).toJson())
            database.dao().putSetting(Setting(retiredFlag, "[false]"))
            store.setSetting(dynamicColorFlag, false)
            assertFalse(store.load().dynamicColorEnabled)
            store.saveTimetable(capture, date, 16, null)
            val currentId = store.latestTimetable(term)!!.id
            store.saveTimetable(capture.copy(sessions = listOf(session.copy(adjusted = true))), date, 16, currentId)
            assertEquals(1, store.timetableHistory(term).size)
            store.saveExams(ExamCapture(term, capture.label, listOf(first)))
            val backup = BackupDocument.parse(store.exportBackup().encode())
            assertFalse(backup.data.getJSONObject("preferences").getBoolean(dynamicColorFlag))
            assertFalse(backup.data.getJSONObject("preferences").has(retiredFlag))
            val legacy = org.json.JSONObject(backup.encode())
            legacy.getJSONObject("data").getJSONObject("preferences").apply {
                remove(dynamicColorFlag)
                put(retiredFlag, false)
            }
            assertTrue(store.previewBackup(BackupDocument.parse(legacy.toString())).conflicts.isEmpty())
            legacy.getJSONObject("data").getJSONObject("preferences").put(dynamicColorFlag, false)
            val repeat = store.previewBackup(backup)
            assertTrue(repeat.conflicts.isEmpty())
            assertEquals(1, repeat.skipped.getValue(BackupTable.Exams))
            store.saveExams(ExamCapture(term, capture.label, emptyList()))
            store.setSetting(dynamicColorFlag, true)
            assertTrue(store.load().dynamicColorEnabled)
            assertThrows(IllegalStateException::class.java) {
                runBlocking { store.restoreBackup(repeat, false) }
            }
            assertTrue(store.load().exams.single().exams.isEmpty())
            val replacement = store.previewBackup(BackupDocument.parse(legacy.toString()))
            assertFalse(replacement.conflicts.isEmpty())
            store.restoreBackup(replacement, true)
            val restored = store.load()
            assertEquals(95.0, restored.grades.single().score!!, 0.0001)
            assertEquals(grade, store.gradesFor(restored.gradeHistory.single().id).single())
            assertEquals(date, restored.terms.single().monday)
            assertEquals(first, restored.exams.single().exams.single())
            assertEquals(session, store.latestTimetable(term)?.sessions?.single())
            assertFalse(restored.dynamicColorEnabled)
        } finally {
            database.close()
            context.deleteDatabase(databaseName)
        }
        Unit
    }
}
