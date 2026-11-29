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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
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
                val focus = ClassSession("解剖学", 2, day, 1, 13, location = "教学楼", adjusted = true)
                val later = ClassSession("生理学", 2, day, 13, 13)
                val conflict = ClassSession("医学统计学", 3, 1, 1, 2)
                val practice = ClassSession("医学实践", 3, 1, 1, 2, adjusted = true)
                val weekend = ClassSession("组织学", 4, 6, 1, 2)
                val term = "2026-1"
                val stamp = Instant.now().epochSecond
                val examTime = now.plusHours(24).format(DateTimeFormatter.ofPattern("yyyy-MM-dd (HH:mm"))
                val examEnd = now.plusHours(25).format(DateTimeFormatter.ofPattern("HH:mm)"))
                runBlocking {
                    database.dao().putTerms(listOf(StoredTerm(term, "2026 学年第一学期", monday.toEpochDay(), 8, stamp)))
                    database.dao().insertVersions(listOf(
                        StoredTimetable("test-old", term, stamp - 60, listOf(focus.copy(location = "实验楼"), later,
                            ClassSession("医学导论", 3, 3, 3, 4))),
                        StoredTimetable("test-current", term, stamp, listOf(focus, later, conflict, practice, weekend)),
                    ))
                    store.saveGrades("manual", listOf(CourseRecord(kch = "MED01", kcmc = "解剖学", xf = "4", cj = "85", sfxwkc = "1")))
                    store.saveExams(ExamCapture(term, "2026 学年第一学期", listOf(
                        Exam("MED01", "医学考试", "$examTime-$examEnd", "教学楼", "主校区", "期末考试", "", ""),
                    )))
                }
                compose.runOnUiThread {
                    ViewModelProvider(compose.activity)[ToolkitModel::class.java].refresh()
                }
                waitFor("最近一场考试")
                compose.onNodeWithText("最近一场考试").assertIsDisplayed()
                captureReviewScreen("polish-home")
                if (hasRemainingClasses) {
                    val details = "查看解剖学课次详情"
                    compose.waitUntil(5000) { compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(details)).fetchSemanticsNodes().isNotEmpty() }
                    compose.onNodeWithContentDescription(details).performClick()
                    compose.onNodeWithText("教务系统标记为调课").assertIsDisplayed()
                    compose.onNodeWithContentDescription("关闭解剖学").performClick()
                }
                compose.onNode(hasText("日程") and hasClickAction()).performClick()
                waitFor("节次")
                compose.onNodeWithText("2026 学年第一学期").assertIsDisplayed()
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
                val width = compose.activity.resources.configuration.screenWidthDp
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
