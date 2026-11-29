package icu.gxb.xzhmu_toolkit

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeAndTimetableTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun rendersSavedAgendaAndNavigatesBetweenWeeksAndSnapshots() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = ToolkitDatabase.open(context)
        try {
            val store = ToolkitStore(database)
            val before = runBlocking { store.exportBackup() }
            try {
                val now = LocalDateTime.now(campusZone)
                val monday = now.toLocalDate().minusWeeks(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val day = now.dayOfWeek.value
                val minutes = now.hour * 60 + now.minute
                val hasRemainingClasses = minutes < periodMinute(13, end = true)
                val focus = ClassSession("解剖学", 2, day, 1, 13, teachingType = TeachingType.values.first(), location = "教学楼", adjusted = true)
                val later = ClassSession("生理学", 2, day, 13, 13)
                val nextDay = if (hasRemainingClasses) emptyList() else listOf(
                    focus.copy(week = if (day == 7) 3 else 2, day = day % 7 + 1, start = 4, end = 5),
                )
                val conflict = ClassSession("医学统计学", 3, 1, 1, 2)
                val practice = ClassSession("医学实践", 3, 1, 1, 2, adjusted = true)
                val weekend = ClassSession("组织学", 4, 6, 1, 2)
                val term = "2026-1"
                val termLabel = "2026–2027 学年临床医学专业本科生教学安排第一学期"
                val stamp = Instant.now().epochSecond
                val examTime = now.plusHours(72).format(DateTimeFormatter.ofPattern("yyyy-MM-dd (HH:mm"))
                val examEnd = now.plusHours(73).format(DateTimeFormatter.ofPattern("HH:mm)"))
                runBlocking {
                    database.dao().putTerms(listOf(StoredTerm(term, termLabel, monday.toEpochDay(), 8, stamp)))
                    database.dao().insertVersions(listOf(
                        StoredTimetable("test-old", term, stamp - 60, listOf(focus.copy(location = "实验楼"), later,
                            ClassSession("医学导论", 3, 3, 3, 4)) + nextDay),
                        StoredTimetable("test-current", term, stamp, listOf(focus, later, conflict, practice, weekend) + nextDay),
                    ))
                    store.saveGrades("manual", listOf(CourseRecord(kch = "MED01", kcmc = "解剖学", xf = "4", cj = "85", sfxwkc = "1")))
                    store.saveExams(ExamCapture(term, termLabel, listOf(
                        Exam("MED01", "医学考试", "$examTime-$examEnd", "教学楼", "主校区", "期末考试", "", ""),
                    )))
                }
                compose.runOnUiThread {
                    ViewModelProvider(compose.activity)[ToolkitModel::class.java].refresh()
                }
                waitFor("最近一场考试")
                compose.onNodeWithText("最近一场考试").assertIsDisplayed()
                waitFor("讲课")
                val width = compose.activity.resources.configuration.screenWidthDp
                val dateTitle = compose.onNodeWithText(homeDateTitle(now.toLocalDate())).getUnclippedBoundsInRoot()
                val weekBadge = compose.onNodeWithText("第 2 周").getUnclippedBoundsInRoot()
                assertEquals((dateTitle.top.value + dateTitle.bottom.value) / 2,
                    (weekBadge.top.value + weekBadge.bottom.value) / 2, 1f)
                if (width < 840) {
                    val classBadge = compose.onNodeWithText("讲课", useUnmergedTree = true).getUnclippedBoundsInRoot()
                    val examBadge = compose.onNodeWithText("3 天", useUnmergedTree = true).getUnclippedBoundsInRoot()
                    assertEquals(classBadge.right.value, examBadge.right.value, 1f)
                }
                captureReviewScreen("polish-home")
                compose.onNodeWithContentDescription("查看解剖学课次详情").performClick()
                compose.onNodeWithText("教务系统标记为调课").assertIsDisplayed()
                captureReviewScreen("home-class-sheet")
                val handleLabel = compose.activity.getString(androidx.compose.material3.R.string.m3c_bottom_sheet_drag_handle_description)
                val handle = compose.onNodeWithContentDescription(handleLabel)
                handle.performTouchInput { down(center) }
                compose.mainClock.advanceTimeBy(250)
                captureReviewScreen("home-class-sheet-pressed")
                handle.performTouchInput { cancel() }
                handle.performTouchInput { swipeDown(startY = centerY, endY = centerY + 500f) }
                compose.onNodeWithText("教务系统标记为调课").assertDoesNotExist()
                compose.onNodeWithTag("首页内容").performScrollToNode(hasText("总 GPA"))
                compose.onNodeWithText("总 GPA").performScrollTo().assertIsDisplayed()
                captureReviewScreen("home-gpa")
                compose.onNode(hasText("日程") and hasClickAction()).performClick()
                waitFor("节次")
                val titleLayout = mutableListOf<TextLayoutResult>()
                compose.onNodeWithText(termLabel).assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
                    it(titleLayout)
                }
                assertEquals(TextOverflow.MiddleEllipsis, titleLayout.single().layoutInput.overflow)
                assertEquals(1, titleLayout.single().lineCount)
                assertEquals(width < 840, titleLayout.single().isLineEllipsized(0))
                compose.onNodeWithText("08:00").assertIsDisplayed()
                val currentWeek = compose.onNodeWithText("本周", useUnmergedTree = true).getUnclippedBoundsInRoot()
                compose.onNodeWithContentDescription("选择教学周").performClick()
                compose.onNodeWithText("第 3 周").performClick()
                val returnWeek = compose.onNodeWithText("回本周", useUnmergedTree = true).getUnclippedBoundsInRoot()
                assertEquals((currentWeek.top.value + currentWeek.bottom.value) / 2,
                    (returnWeek.top.value + returnWeek.bottom.value) / 2, 1f)
                assertEquals((currentWeek.bottom - currentWeek.top).value, (returnWeek.bottom - returnWeek.top).value, 1f)
                compose.onNodeWithContentDescription("当前 5 天视图，切换为 7 天视图").assertIsDisplayed().performClick()
                compose.onNode(hasText("周六") and hasAnyAncestor(hasTestTag("第 3 周课表"))).assertIsDisplayed()
                captureReviewScreen("polish-week-seven")
                compose.onNodeWithContentDescription("更多课表操作").performClick()
                compose.onNodeWithText("按本周课次选择列数").performClick()
                val firstOverlap = listOf(conflict, practice).minWith(sessionOrder)
                compose.onNodeWithContentDescription("${firstOverlap.name}，${firstOverlap.whenText}，平台调课，2 个课次时间冲突").performClick()
                val sheet = if (width >= 840) firstOverlap.name else "时间冲突课次"
                compose.onNodeWithContentDescription("关闭$sheet").assertIsDisplayed().performClick()
                compose.onNodeWithTag("周课表").performTouchInput { swipeLeft() }
                compose.onNodeWithText("第 4 周").assertIsDisplayed()
                compose.onNode(hasText("周六") and hasAnyAncestor(hasTestTag("第 4 周课表"))).assertIsDisplayed()
                compose.onNodeWithContentDescription("更多课表操作").performClick()
                compose.onNodeWithText("学期设置").performClick()
                compose.onNodeWithText(monday.toString()).performClick()
                compose.onNodeWithText("选择日期").assertIsDisplayed()
                compose.onNodeWithContentDescription("关闭选择第一周的周一").performClick()
                compose.onNodeWithContentDescription("更多课表操作").performClick()
                compose.onNodeWithText("历史快照").performClick()
                compose.onNodeWithText("当前课表").assertIsDisplayed()
                compose.onNodeWithText("对比上一份快照").performClick()
                compose.onNodeWithText("新增 3").assertIsDisplayed()
                compose.onNodeWithText("取消 1").assertIsDisplayed()
                compose.onNodeWithText("调整 1").assertIsDisplayed()
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(before), replace = true) }
            }
        } finally {
            database.close()
        }
    }

    private fun waitFor(label: String) {
        compose.waitUntil(5000) { compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty() }
    }
}
