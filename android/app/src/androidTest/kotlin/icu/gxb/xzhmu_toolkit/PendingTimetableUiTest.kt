package icu.gxb.xzhmu_toolkit

import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PendingTimetableUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun configuresPendingTermsFromTimetableAndOpensBothKindsOfConflicts() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = ToolkitDatabase.open(context)
        try {
            val store = ToolkitStore(database)
            val backup = runBlocking { store.exportBackup() }
            try {
                val monday = LocalDate.now(campusZone).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val firstCourse = ClassSession("生理学", 1, 1, 1, 1)
                val first = TimetableCapture("ui-first", "春季教学学期", listOf(firstCourse))
                val courses = List(12) { ClassSession("临床实践${it + 1}", 1, 1, 1, 1) }
                val examCourses = List(10) { ClassSession("医学见习${it + 1}", 1, 2, 1, 1) }
                val second = TimetableCapture("ui-second", "秋季教学学期", courses + examCourses)
                val exam = Exam("MED", "医学考试", "${monday.plusDays(1)} (08:00-08:40)", "教学楼", "", "", "", "")
                compose.waitUntil(5000) { compose.onAllNodes(hasContentDescription("课表")).fetchSemanticsNodes().isNotEmpty() }
                runBlocking {
                    database.dao().clearVersions()
                    database.dao().clearTerms()
                    database.dao().clearPending()
                    val time = Instant.now().epochSecond
                    store.applyOnlineCapture(CaptureBatch(timetable = first), time + 1)
                    store.applyOnlineCapture(CaptureBatch(timetable = second, exams = ExamCapture(second.term, second.label, listOf(exam))), time)
                }
                val model = compose.runOnIdle { ViewModelProvider(compose.activity)[ToolkitModel::class.java] }
                compose.runOnIdle { model.refresh() }
                compose.waitUntil(5000) { compose.runOnIdle { model.data?.pendingTimetables?.size == 2 && !model.busy } }
                compose.onNodeWithContentDescription("课表").performClick()
                compose.onNodeWithText("暂无课表").assertDoesNotExist()
                compose.onNodeWithContentDescription("设置${second.label}开学日期").assertIsDisplayed()
                configure(first, monday)
                val firstTile = "${firstCourse.name}，${firstCourse.whenText}"
                compose.waitUntil(5000) { compose.onAllNodes(hasContentDescription(firstTile)).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("设置${second.label}开学日期").assertIsDisplayed()
                configure(second, monday)
                compose.waitUntil(5000) { compose.onAllNodes(hasText("×12")).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("待设置学期").assertDoesNotExist()
                openConflict("×12")
                compose.onNodeWithContentDescription("关闭时间冲突课次").assertIsDisplayed().performClick()
                openConflict("×11")
                compose.onNodeWithText(exam.name).performScrollTo().performClick()
                compose.onNodeWithContentDescription("关闭${exam.name}").assertIsDisplayed()
                assertEquals(second.term, compose.runOnIdle { model.selectedTerm })
                runBlocking {
                    assertEquals(emptyList<PendingTimetable>(), store.load().pendingTimetables)
                    assertEquals(first.sessions, store.latestTimetable(first.term)?.sessions)
                    assertEquals(second.sessions, store.latestTimetable(second.term)?.sessions)
                }
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(backup), replace = true) }
            }
        } finally {
            database.close()
        }
    }

    private fun openConflict(label: String) {
        compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout ->
                val results = mutableListOf<TextLayoutResult>()
                assertTrue(getLayout(results))
                val result = results.single()
                assertFalse(result.hasVisualOverflow)
                assertTrue(result.layoutInput.style.fontSize.value >= 9f)
            }
        compose.onNodeWithText(label).performClick()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    private fun configure(term: TimetableCapture, monday: LocalDate) {
        compose.onNodeWithContentDescription("设置${term.label}开学日期").performClick()
        compose.onNodeWithText("选择第一周的周一").performClick()
        val locale = compose.activity.resources.configuration.locales[0]
        val millis = monday.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val dayLabel = requireNotNull(DatePickerDefaults.dateFormatter().formatDate(millis, locale, true))
        compose.onNodeWithText(dayLabel, substring = true).performClick()
        compose.onNodeWithText("选择日期").performClick()
        compose.onNodeWithText("确认").performClick()
    }
}
