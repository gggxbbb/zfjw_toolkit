package icu.gxb.xzhmu_toolkit

import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SecondaryScreensTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun switchesThemeAndKeepsSettingsEditorAndBackupReachable() = withStore { store, _ ->
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        runBlocking { store.setSetting(dynamicColorFlag, true) }
        reload()
        waitFor("首页")
        compose.onNodeWithContentDescription("设置").performClick()
        waitFor("系统动态色")
        val appearance = compose.onNodeWithContentDescription("跟随系统动态配色")
        appearance.assertIsOn().performClick()
        waitFor("徐医蓝品牌色")
        appearance.assertIsOff()
        compose.onNodeWithTag("设置内容").performScrollToNode(hasText("GPA 目标与最低要求"))
        compose.onNodeWithText("GPA 目标与最低要求").performScrollTo().performClick()
        compose.onNodeWithText("总 GPA 目标").performClick()
        compose.onNodeWithText("保存").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithTag("设置内容").performScrollToNode(hasText("数据与备份"))
        compose.onNodeWithText("数据与备份").performScrollTo().performClick()
        compose.onNodeWithText("导出完整备份").assertIsDisplayed()
        compose.onNodeWithText("成绩表格（CSV）").assertIsDisplayed()
    }

    @Test
    fun editsRecordsAndPlanAndExpandsCompletedExams() = withStore { store, _ ->
        val today = LocalDate.now(campusZone)
        runBlocking {
            store.saveExams(ExamCapture("2026-1", "2026 学年第一学期", listOf(
                Exam("EX1", "内科学考试", "${today.plusDays(1)} (09:00-11:00)", "教学楼", "主校区", "期末考试", "携带学生证", "闭卷"),
                Exam("EX2", "外科学考试", "${today.minusDays(1)} (09:00-11:00)", "", "", "期末考试", "", ""),
            )))
        }
        reload()
        waitFor("首页")
        compose.onNodeWithContentDescription("成绩").performClick()
        compose.onNodeWithTag("成绩内容").performScrollToNode(hasText("管理全部数据"))
        compose.onNodeWithText("管理全部数据").performScrollTo().performClick()
        compose.onNodeWithContentDescription("新增成绩").performClick()
        compose.onNodeWithText("课程名称").performClick().performTextInput("临床见习")
        compose.onNodeWithText("成绩").performScrollTo().performClick().performTextInput("95")
        compose.onNodeWithText("保存").assertIsDisplayed().performClick()
        waitFor("临床见习")
        compose.onNodeWithContentDescription("筛选手动新增").performClick().assertIsSelected()
        compose.onNodeWithText("临床见习").performClick()
        compose.onNodeWithText("删除成绩").performScrollTo().performClick()
        compose.onNodeWithText("此操作将删除手动新增的成绩记录。").assertIsDisplayed()
        compose.onNodeWithText("确认").performClick()
        waitFor("没有符合条件的成绩记录")
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithTag("成绩内容").performScrollToNode(hasText("管理教学计划"))
        compose.onNodeWithText("管理教学计划").performScrollTo().performClick()
        compose.onNodeWithText("编辑计划信息").performClick()
        compose.onNodeWithText("培养方案名称").performClick().performTextInput("临床医学")
        compose.onNodeWithText("保存").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("新增计划课程").performClick()
        compose.onNodeWithText("课程名称").performClick().performTextInput("医学导论")
        compose.onNodeWithText("学分").performScrollTo().performClick().performTextInput("2")
        compose.onNodeWithText("保存").assertIsDisplayed().performClick()
        waitFor("医学导论")
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithContentDescription("首页").performClick()
        compose.onNodeWithContentDescription("查看完整考表").performClick()
        compose.onNodeWithText("明天").assertIsDisplayed()
        compose.onNodeWithText("外科学考试").assertDoesNotExist()
        compose.onNodeWithTag("考表内容").performScrollToNode(hasContentDescription("展开已结束考试"))
        compose.onNodeWithContentDescription("展开已结束考试").performScrollTo().performClick()
        compose.onNodeWithTag("考表内容").performScrollToNode(hasText("外科学考试"))
        compose.onNodeWithText("外科学考试").assertIsDisplayed()
    }

    @Test
    fun opensTheCurrentTermsUndatedExamFromHome() = withStore { store, dao ->
        val monday = LocalDate.now(campusZone).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val timetable = TimetableCapture("2026/3", "秋季学期", listOf(ClassSession("诊断学", 1, 1, 1, 2)))
        val pending = Exam("E1", "诊断学期末考核", "时间待定", "", "", "", "", "")
        runBlocking {
            dao.clearExams()
            store.saveTimetable(timetable, monday, 18, null)
            store.saveExams(ExamCapture("2027/3", "下一学年", emptyList()))
            store.saveExams(ExamCapture(timetable.term, timetable.label, listOf(pending)))
        }
        reload()
        val summary = "1 场考试时间待定"
        val grid = compose.onNodeWithTag("首页内容")
        grid.performScrollToNode(hasText(summary))
        compose.onNodeWithText(summary).assertIsDisplayed()
        compose.onNodeWithContentDescription("查看完整考表").performClick()
        compose.onNodeWithText("秋季学期").assertIsDisplayed()
        compose.onNodeWithText("待定 1 场").assertIsDisplayed()
        compose.onNodeWithTag("考表内容").performScrollToNode(hasText(pending.name))
        compose.onNodeWithText(pending.name).assertIsDisplayed()
    }

    private fun withStore(test: (ToolkitStore, ToolkitDao) -> Unit) {
        val database = ToolkitDatabase.open(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val store = ToolkitStore(database)
            val before = runBlocking { store.exportBackup() }
            try {
                test(store, database.dao())
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(before), replace = true) }
            }
        } finally {
            database.close()
        }
    }

    private fun reload() {
        compose.runOnUiThread { ViewModelProvider(compose.activity)[ToolkitModel::class.java].refresh() }
    }

    private fun waitFor(label: String) {
        compose.waitUntil(5000) { compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty() }
    }
}
