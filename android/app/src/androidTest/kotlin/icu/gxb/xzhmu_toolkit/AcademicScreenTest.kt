package icu.gxb.xzhmu_toolkit

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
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
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AcademicScreenTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun searchesGradesAndRestoresIndependentSimulationState() {
        val database = ToolkitDatabase.open(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val store = ToolkitStore(database)
            val before = runBlocking { store.exportBackup() }
            try {
                runBlocking {
                    store.saveGrades("manual", listOf(
                        CourseRecord(kch = "MED01", kcmc = "解剖学", xf = "3", cj = "95", sfxwkc = "1", xnm = "2024",
                            xqm = "1", xnmmc = "2024-2025", xqmmc = "1"),
                        CourseRecord(kch = "MED02", kcmc = "临床技能", xf = "1", cj = "50", xnm = "2024", xqm = "2",
                            xnmmc = "2024-2025", xqmmc = "2"),
                    ))
                    store.setSetting(teachingPlanKey, TeachingPlan("临床医学", 8.0,
                        listOf(PlannedCourse("MED03", "医学统计学", 4.0, "2025", "1", "是"))).toJson())
                }
                reload()
                compose.onNode(hasText("学业") and hasClickAction()).performClick()
                waitFor("总 GPA")
                captureReviewScreen("polish-grades")
                val chart = "按学期排列的 GPA 趋势图，目标 3.00"
                compose.onNodeWithTag("成绩内容").performScrollToIndex(3)
                compose.onNodeWithText("目标分析").assertIsNotDisplayed()
                compose.onNodeWithTag("成绩内容").performScrollToNode(hasContentDescription(chart))
                compose.onNodeWithContentDescription(chart).performScrollTo().assertIsDisplayed()
                captureReviewScreen("polish-trend")
                scroll("成绩内容", "25春 · 0.00 GPA")
                compose.onNodeWithText("25春 · 0.00 GPA").assertExists()
                scroll("成绩内容", "学位课程")
                compose.onNodeWithText("学位课程").performClick().assertIsSelected()
                compose.onNodeWithTag("成绩内容").performScrollToNode(hasContentDescription(chart))
                compose.onNodeWithContentDescription(chart).performScrollTo().assertIsDisplayed()
                scroll("成绩内容", "全部课程")
                compose.onNodeWithText("全部课程").performClick()
                scroll("成绩内容", "单科成绩明细")
                scroll("成绩内容", "搜索课程名称或编号")
                compose.onNodeWithText("搜索课程名称或编号").performTextInput("MED02")
                scroll("成绩内容", "不及格")
                compose.onNodeWithText("不及格").performClick()
                scroll("成绩内容", "临床技能")
                compose.onNodeWithText("临床技能").performClick()
                compose.onNodeWithText("去数据管理编辑").assertIsDisplayed()
                compose.onNodeWithContentDescription("关闭成绩记录").performClick()
                compose.onNodeWithTag("成绩内容").performScrollToIndex(0)
                compose.onNodeWithText("目标分析").performClick()
                val predictions = listOf(0.5 to "已达成", 3.0 to "稳步可达", 4.0 to "需要冲刺", 4.5 to "超出 5.00 上限")
                for ((target, message) in predictions) {
                    runBlocking { store.setSetting(Goal.TotalTarget.key, target) }
                    reload()
                    waitFor(message)
                    scroll("目标分析内容", message)
                    compose.onNodeWithText(message).assertIsDisplayed()
                }
                val preset = "假设剩余课程平均 GPA 4.0"
                compose.onNodeWithTag("目标分析内容").performScrollToNode(hasContentDescription(preset))
                compose.onNodeWithContentDescription(preset).performScrollTo().performClick().assertIsSelected()
                scroll("目标分析内容", "添加模拟课程")
                compose.onNodeWithText("添加模拟课程").performClick()
                compose.onNodeWithText("搜索").performTextInput("统计")
                compose.onNodeWithText("医学统计学").performClick()
                val score = "医学统计学的模拟分数 95"
                compose.onNodeWithTag("目标分析内容").performScrollToNode(hasContentDescription(score))
                compose.onNodeWithContentDescription(score).performScrollTo().performClick().assertIsSelected()
                compose.onNodeWithText("成绩").assertIsNotDisplayed()
                compose.onNodeWithTag("目标分析内容").performScrollToIndex(0)
                compose.onNodeWithText("成绩").performClick()
                scroll("成绩内容", "搜索课程名称或编号")
                compose.onNodeWithText("MED02").assertIsDisplayed()
                scroll("成绩内容", "不及格")
                compose.onNodeWithText("不及格").assertIsSelected()
                compose.onNodeWithTag("成绩内容").performScrollToIndex(0)
                compose.onNodeWithText("目标分析").performClick()
                compose.onNodeWithTag("目标分析内容").performScrollToNode(hasContentDescription(score))
                compose.onNodeWithContentDescription(score).performScrollTo().assertIsDisplayed().assertIsSelected()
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

    private fun scroll(tag: String, label: String) {
        compose.onNodeWithTag(tag).performScrollToNode(hasText(label))
        compose.onNodeWithText(label).performScrollTo()
    }
}
