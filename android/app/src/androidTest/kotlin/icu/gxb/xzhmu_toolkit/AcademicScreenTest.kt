package icu.gxb.xzhmu_toolkit

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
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
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AcademicScreenTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun predictsAndSimulatesGradesInPlaceThenCorrectsAndHidesARecord() {
        val database = ToolkitDatabase.open(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val store = ToolkitStore(database)
            val before = runBlocking { store.exportBackup() }
            try {
                runBlocking {
                    store.setSetting(dynamicColorFlag, InstrumentationRegistry.getArguments().getString("reviewBrandColor") != "true")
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
                compose.onNodeWithContentDescription("成绩").performClick()
                waitFor("总 GPA")
                compose.onNodeWithText("稳步可达").assertIsDisplayed()
                captureReviewScreen("v3-grades-hero")
                val predictions = listOf(0.5 to "已达成", 3.0 to "稳步可达", 4.0 to "需要冲刺", 4.5 to "超出上限", 3.0 to "稳步可达")
                for ((target, message) in predictions) {
                    runBlocking { store.setSetting(Goal.TotalTarget.key, target) }
                    reload()
                    waitFor(message)
                }
                compose.onNodeWithContentDescription("展开目标预测").performClick()
                val preset = "假设剩余课程平均 GPA 4.0"
                scrollToControl(preset).performClick().assertIsSelected()
                compose.onNodeWithText("预计最终 GPA").assertIsDisplayed()
                captureReviewScreen("v3-grades-prediction")
                compose.onNodeWithContentDescription("开启试算").performClick()
                compose.onNodeWithText("待修培养方案").assertIsDisplayed()
                compose.onNodeWithText("已拟 0 门").assertIsDisplayed()
                compose.onNodeWithContentDescription("展开医学统计学试算").performClick()
                scrollToControl("医学统计学拟定分数 85").performClick().assertIsSelected()
                compose.onNodeWithContentDescription("试算总 GPA，3.38 → 3.44").assertIsDisplayed()
                compose.onNodeWithContentDescription("试算学位 GPA，4.50 → 3.93").assertIsDisplayed()
                compose.onNodeWithText("已拟 1 门").assertIsDisplayed()
                captureReviewScreen("v3-grades-trial-planned")
                val sticky = compose.onNodeWithTag("试算 GPA")
                val stickyTop = sticky.getUnclippedBoundsInRoot().top
                scrollToControl("展开临床技能试算").performClick()
                scrollToControl("临床技能拟定分数 95").performClick().assertIsSelected()
                compose.onNodeWithContentDescription("试算总 GPA，3.38 → 4.00").assertIsDisplayed()
                compose.onNodeWithText("已拟 2 门").assertIsDisplayed()
                compose.onNodeWithTag("成绩内容").performScrollToIndex(4)
                sticky.assertIsDisplayed()
                assertTrue(sticky.getUnclippedBoundsInRoot().top <= stickyTop)
                captureReviewScreen("v3-grades-trial-sticky")
                compose.onNodeWithContentDescription("清空试算").performClick()
                compose.onNodeWithText("已拟 0 门").assertIsDisplayed()
                compose.onNodeWithContentDescription("试算总 GPA，3.38 → 3.38").assertIsDisplayed()
                compose.onNodeWithContentDescription("完成试算").performClick()
                compose.onNodeWithContentDescription("开启试算").assertIsDisplayed()
                assertEquals(listOf(95.0, 50.0), runBlocking { store.load().grades.map { it.score } })

                val chart = "按学期排列的 GPA 趋势图，目标 3.00"
                scrollToControl(chart).assertIsDisplayed()
                scroll("成绩内容", "25春 · 0.00 GPA")
                compose.onNodeWithText("25春 · 0.00 GPA").assertExists()
                val degreeChip = "学期 GPA 趋势：仅看学位课"
                scrollToControl(degreeChip).performClick().assertIsSelected()
                scrollToControl(chart).assertIsDisplayed()
                scrollToControl(degreeChip).performClick()
                scroll("成绩内容", "单科成绩明细")
                scroll("成绩内容", "搜索课程名称或编号")
                compose.onNodeWithText("搜索课程名称或编号").performTextInput("MED02")
                scroll("成绩内容", "不及格")
                compose.onNodeWithText("不及格").performSemanticsAction(SemanticsActions.OnClick) { it() }.assertIsSelected()
                scrollToControl("查看临床技能成绩详情").performClick()
                compose.onNodeWithContentDescription("修正成绩或学分").assertIsDisplayed()
                captureReviewScreen("v3-grades-correction")
                compose.onNodeWithContentDescription("修正成绩或学分").performClick()
                compose.onNodeWithText("学分").performScrollTo().performTextReplacement("2")
                compose.onNodeWithText("保存").performClick()
                compose.waitUntil(5000) { runBlocking { store.load().grades.single { it.key == "MED02" }.credit } == 2.0 }
                scrollToControl("查看临床技能成绩详情").performClick()
                compose.onNodeWithContentDescription("隐藏记录").performClick()
                compose.onNodeWithText("确认隐藏").performClick()
                compose.waitUntil(5000) { runBlocking { store.load().grades.none { it.key == "MED02" } } }
                scroll("成绩内容", "查看已隐藏")
                compose.onNodeWithText("查看已隐藏").performSemanticsAction(SemanticsActions.OnClick) { it() }
                compose.onNodeWithContentDescription("筛选已隐藏").assertIsSelected()
                compose.onNodeWithText("临床技能").assertIsDisplayed()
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
        val list = compose.onNodeWithTag(tag)
        val item = compose.onNodeWithText(label)
        list.performScrollToNode(hasText(label))
        bringAboveDock(list, item)
    }

    private fun scrollToControl(description: String): androidx.compose.ui.test.SemanticsNodeInteraction {
        val list = compose.onNodeWithTag("成绩内容")
        val item = compose.onNodeWithContentDescription(description)
        list.performScrollToNode(hasContentDescription(description))
        bringAboveDock(list, item)
        return item
    }

    private fun bringAboveDock(list: androidx.compose.ui.test.SemanticsNodeInteraction, item: androidx.compose.ui.test.SemanticsNodeInteraction) {
        item.performScrollTo()
        val bounds = item.fetchSemanticsNode().boundsInRoot
        val dock = compose.onAllNodes(androidx.compose.ui.test.hasTestTag("悬浮导航")).fetchSemanticsNodes().singleOrNull()?.boundsInRoot
        if (dock != null && bounds.bottom > dock.top) {
            list.performTouchInput { swipeUp(startY = centerY, endY = centerY * 0.6f) }
        }
    }
}
