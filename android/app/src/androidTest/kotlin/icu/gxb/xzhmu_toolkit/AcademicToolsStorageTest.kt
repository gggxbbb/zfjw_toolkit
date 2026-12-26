package icu.gxb.xzhmu_toolkit

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.util.UUID

class AcademicToolsStorageTest {
    @Test
    fun fillsMissingCategoriesAndRestoresVisitsAndRequirements() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = "study-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, ToolkitDatabase::class.java, file).build()
        try {
            val store = ToolkitStore(db)
            val course = PlannedCourse("01", "内科学", 3.0, "", "", "是")
            val grade = CourseRecord(kch = "01", kcmc = "内科学", xf = "3", cj = "通过")
            val plan = TeachingPlan("", 3.0, listOf(course))
            val initial = CaptureBatch(grades = listOf(grade), plan = plan)
            store.applyOnlineCapture(initial, 1_790_000_000L)
            val id = store.load().gradeHistory.single().id
            val legacy = JSONObject(store.exportBackup().encode()).put("version", 3)
            val settings = legacy.getJSONObject("data").getJSONObject("preferences")
            settings.remove(visitPreparationsKey)
            settings.remove(creditRequirementsKey)
            val oldBackup = BackupDocument.parse(legacy.toString())
            val captured = course.toJson().put("kch", "01").put("kcmc", "内科学").put("xf", "3").put("kcxzmc", "必修")
            val next = CaptureBatch(grades = listOf(CourseRecord.fromJson(grade.toJson().put("kcxzmc", "必修"))),
                plan = plan.copy(courses = listOf(PlannedCourse.fromCapture(captured))))
            store.applyOnlineCapture(next, 1_790_000_300L)
            val enriched = store.load()
            assertTrue(enriched.unreadChanges.isEmpty())
            assertEquals(id, enriched.gradeHistory.single().id)
            assertEquals("必修", enriched.grades.single().kcxzmc)
            assertEquals("必修", enriched.plan!!.courses.single().nature)
            val session = ClassSession("内科学", 2, 4, 1, 2, TeachingType.values[4])
            val visit = CampusClass("2026/3", LocalDate.of(2026, 9, 10), session)
            val prep = VisitPreparation("教学楼", listOf(VisitItem("白大褂", true)))
            store.savePreparation(visit.visitId, prep)
            store.saveCreditRequirements(180.0, mapOf(CreditGroup.Public to 8.0))
            val backup = BackupDocument.parse(store.exportBackup().encode())
            store.restoreBackup(store.previewBackup(oldBackup), true)
            assertTrue(store.load().visitPreparations.isEmpty())
            assertNull(store.load().rawGrades.single().kcxzmc)
            store.restoreBackup(store.previewBackup(backup), true)
            val restored = store.load()
            assertEquals(prep, restored.visitPreparations.getValue(visit.visitId))
            assertEquals(8.0, restored.creditRequirements.getValue(CreditGroup.Public), 0.0)
            assertEquals(180.0, restored.plan!!.graduationCredits, 0.0)
            assertEquals("必修", restored.rawGrades.single().kcxzmc)
            assertEquals("必修", restored.plan.courses.single().nature)
            store.savePreparation(visit.visitId, null)
            assertTrue(store.load().visitPreparations.isEmpty())
            val invalid = JSONObject(backup.encode())
            invalid.getJSONObject("data").getJSONObject("preferences").getJSONObject(creditRequirementsKey).put("Public", -1)
            assertThrows(IllegalArgumentException::class.java) { BackupDocument.parse(invalid.toString()) }
        } finally {
            db.close()
            context.deleteDatabase(file)
        }
        Unit
    }
}
