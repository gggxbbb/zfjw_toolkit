package icu.gxb.xzhmu_toolkit

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CourseProgressUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun opensSelectedTermProgressAndShowsProgressInTheClassSession() {
        val database = ToolkitDatabase.open(compose.activity)
        try {
            val store = ToolkitStore(database)
            val before = runBlocking { store.exportBackup() }
            try {
                val monday = LocalDate.now(campusZone).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val stamp = Instant.now().epochSecond
                val termId = "course-progress-test/3"
                val lecture = ClassSession("内科学", 2, 1, 1, 2)
                val observership = TeachingType.values.single { it.label == "见习" }
                val sessions = listOf(lecture, lecture.copy(week = 5, teachingType = observership)) +
                    List(8) { ClassSession("其他课程 ${it + 1}", 4, 1, 3, 4) }
                runBlocking {
                    database.dao().putTerms(listOf(StoredTerm(termId, "课程进度测试学期", monday.toEpochDay(), 6, stamp)))
                    database.dao().insertVersions(listOf(StoredTimetable("course-progress-test-version", termId, stamp, sessions)))
                }
                compose.runOnUiThread {
                    ViewModelProvider(compose.activity)[ToolkitModel::class.java].apply {
                        selectedTerm = termId
                        selectedWeek = 2
                        refresh()
                    }
                }
                val timetable = compose.onNodeWithContentDescription("课表")
                compose.waitUntil(5_000) { runCatching { timetable.fetchSemanticsNode() }.isSuccess }
                timetable.performClick()
                val entry = compose.onNodeWithContentDescription("课程进度")
                compose.waitUntil(5_000) { runCatching { entry.fetchSemanticsNode() }.isSuccess }
                entry.performClick()
                compose.onNodeWithText("课程进度").assertIsDisplayed()
                timetable.assertDoesNotExist()
                compose.onNodeWithText("课程总数").assertIsDisplayed()
                compose.onNodeWithText("9 门").assertIsDisplayed()
                compose.onNodeWithText("有见习的课程").assertIsDisplayed()
                compose.onNodeWithText("1 门").assertIsDisplayed()
                val firstCourse = compose.onNodeWithTag("课程卡片 内科学")
                val nextCourse = compose.onNodeWithTag("课程卡片 其他课程 1")
                val firstBounds = firstCourse.getUnclippedBoundsInRoot()
                val nextBounds = nextCourse.getUnclippedBoundsInRoot()
                assertEquals(firstBounds.left, nextBounds.left)
                assertEquals(firstBounds.right, nextBounds.right)
                assertTrue(firstBounds.bottom < nextBounds.top)
                assertTrue(compose.onAllNodesWithText("天后结课").fetchSemanticsNodes().isNotEmpty())
                captureReviewScreen("course-progress")
                val list = compose.onNodeWithTag("课程进度列表")
                list.performScrollToKey("其他课程 8")
                compose.onNodeWithText("其他课程 8").assertIsDisplayed()
                compose.onNodeWithContentDescription("返回").performClick()
                compose.onNodeWithContentDescription("${lecture.name}，${lecture.whenText}").performClick()
                compose.onNodeWithText("还剩 2 次课", substring = true).assertIsDisplayed()
                compose.onNodeWithText("结课日期").assertIsDisplayed()
                compose.onNodeWithText("见习日期").assertIsDisplayed()
                captureReviewScreen("course-session-progress")
                compose.onNodeWithContentDescription("关闭内科学").performClick()
                entry.assertIsDisplayed()
                entry.performClick()
                val controls = hasAnyAncestor(hasTestTag("课程进度筛选"))
                compose.onNode(hasText("已结课") and controls).performClick()
                compose.onNodeWithText("没有符合条件的课程").assertIsDisplayed()
                compose.onNode(hasText("有见习") and controls).performClick()
                compose.onNodeWithTag("课程卡片 内科学").assertIsDisplayed()
                compose.onNodeWithTag("课程卡片 其他课程 1").assertDoesNotExist()
                compose.onNode(hasText("进行中") and controls).performClick()
                compose.onNodeWithText("按结课倒计时").performClick()
                val sorted = compose.onNodeWithTag("课程进度列表")
                val earlier = compose.onNodeWithTag("课程卡片 其他课程 1")
                earlier.assertIsDisplayed()
                sorted.performScrollToKey("内科学")
                compose.onNodeWithTag("课程卡片 内科学").assertIsDisplayed()
                sorted.performScrollToIndex(0)
                compose.onNodeWithText("按开课时间").performClick()
                compose.onNodeWithTag("课程卡片 内科学").assertIsDisplayed()
                compose.onNodeWithText("按结课倒计时").performClick()
                compose.onNodeWithTag("课程卡片 其他课程 1").performClick()
                compose.onNodeWithContentDescription("选择教学周，当前第 4 周").assertIsDisplayed()
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(before), replace = true) }
            }
        } finally {
            database.close()
        }
    }
}
