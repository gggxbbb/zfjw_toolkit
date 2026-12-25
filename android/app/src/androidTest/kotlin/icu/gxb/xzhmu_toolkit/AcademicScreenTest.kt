package icu.gxb.xzhmu_toolkit

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AcademicScreenTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun searchAndFailingFilterExpandEarlierMatchesAndRespectDegreeScope() {
        val database = ToolkitDatabase.open(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val store = ToolkitStore(database)
            val before = runBlocking { store.exportBackup() }
            try {
                val early = CourseRecord(kch = "A1", kcmc = "基础医学", xf = "3", cj = "50", sfxwkc = "1",
                    xnm = "2025", xqm = "1", xnmmc = "2025-2026", xqmmc = "1")
                val late = early.copy(kch = "B1", kcmc = "临床医学", cj = "55", xqm = "2", xqmmc = "2")
                runBlocking {
                    store.saveGrades("manual", listOf(early, late,
                        early.copy(kch = "A2", kcmc = "体育", xf = "2", cj = "90", sfxwkc = "0")))
                }
                reload()
                compose.onNodeWithContentDescription("成绩").performClick()
                waitFor("总 GPA")
                compose.onNodeWithContentDescription("搜索课程").performClick()
                val search = compose.onNodeWithText("搜索课程名称或编号")
                search.assertIsFocused().performTextInput("医学")
                val window = compose.activity.window
                val ime = WindowInsetsCompat.Type.ime()
                compose.runOnUiThread { WindowCompat.getInsetsController(window, window.decorView).hide(ime) }
                compose.waitUntil(5000) { ViewCompat.getRootWindowInsets(window.decorView)?.isVisible(ime) == false }
                compose.onNodeWithText("已隐藏 (", substring = true).assertDoesNotExist()
                scrollToControl("查看基础医学成绩详情").assertIsDisplayed()
                scrollToControl("收起${early.semester}").performClick()
                scroll("成绩内容", "搜索课程名称或编号")
                search.performTextReplacement("")
                scrollToControl("展开${early.semester}").assertIsDisplayed()
                scrollToControl("仅看学位课").performClick()
                scrollToControl("仅看不及格课程").performClick()
                scrollToControl("查看基础医学成绩详情").assertIsDisplayed()
                val heading = compose.onNodeWithContentDescription("收起${early.semester}")
                heading.assert(hasText("学位 GPA 0.00")).assert(hasText("筛选命中 1 门 · 3.0 学分"))
                captureReviewScreen("grades-filtered")
                scrollToControl("仅看不及格课程").performClick()
                scrollToControl("展开${early.semester}").assertIsDisplayed()
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(before), replace = true) }
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun filtersSemesterTrendWhenDegreeCoursesSpanFewerSemesters() {
        val database = ToolkitDatabase.open(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val store = ToolkitStore(database)
            val before = runBlocking { store.exportBackup() }
            try {
                runBlocking {
                    store.setSetting(Goal.TotalTarget.key, 3.0)
                    store.setSetting(Goal.DegreeTarget.key, 3.5)
                    store.saveGrades("manual", List(8) { index ->
                        val year = 2023 + index / 2
                        val term = (1 + index % 2).toString()
                        CourseRecord(kch = "C$index", kcmc = "课程 ${index + 1}", xf = "2", cj = (75 + 3 * index).toString(),
                            sfxwkc = if (index == 7) "1" else "0", xnm = year.toString(), xqm = term,
                            xnmmc = "$year-${year + 1}", xqmmc = term)
                    })
                }
                reload()
                compose.onNodeWithContentDescription("成绩").performClick()
                waitFor("总 GPA")
                val degreeChip = "仅看学位课"
                val allChart = "按学期排列的 GPA 趋势图，目标 3.00"
                val degreeChart = "按学期排列的 GPA 趋势图，目标 3.50"
                scrollToControl(allChart).assertIsDisplayed()
                scrollToControl(allChart).performSemanticsAction(SemanticsActions.OnClick)
                compose.onNodeWithText("2023-2024 第1学期，GPA 2.50").assertIsDisplayed()
                compose.onNodeWithText("2026-2027 第2学期，GPA 4.60").performScrollTo().assertIsDisplayed()
                compose.onNodeWithContentDescription("关闭各学期 GPA").performClick()
                captureReviewScreen("v3-grades-trend")
                scrollToControl(degreeChip).performClick().assertIsSelected().performClick().assertIsSelected()
                scrollToControl(degreeChart).assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
                compose.onNodeWithText("2026-2027 第2学期，GPA 4.60").assertIsDisplayed()
                compose.onNodeWithText("2023-2024 第1学期，GPA 2.50").assertDoesNotExist()
                compose.onNodeWithContentDescription("关闭各学期 GPA").performClick()
                captureReviewScreen("v3-grades-degree-trend")
                scroll("成绩内容", "全部课程")
                compose.onNodeWithText("全部课程").performClick().assertIsSelected()
                scrollToControl(degreeChip).assertIsNotSelected()
                scrollToControl(allChart).assertIsDisplayed()
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(before), replace = true) }
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun predictsGpaAndShowsPlannedCoursesThenCorrectsAndHidesARecord() {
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
                scroll("成绩内容", "修改目标")
                compose.onNodeWithText("修改目标").performClick()
                compose.onNodeWithText("总 GPA 目标").performScrollTo().performTextReplacement("4")
                compose.onNodeWithText("保存").performClick()
                waitFor("需要冲刺")
                compose.onNodeWithContentDescription("收起目标预测").assertIsDisplayed()
                assertEquals(4.0, runBlocking { store.load().goals.getValue(Goal.TotalTarget) }, 0.001)
                scrollToControl(preset).assertIsSelected()
                scroll("成绩内容", "待修培养方案")
                compose.onNodeWithText("待修培养方案").performClick()
                scroll("成绩内容", "医学统计学")
                compose.onNodeWithText("医学统计学").assertIsDisplayed()
                scroll("成绩内容", "单科成绩明细")
                scroll("成绩内容", "搜索课程名称或编号")
                compose.onNodeWithText("搜索课程名称或编号").performTextInput("MED02")
                val window = compose.activity.window
                val ime = WindowInsetsCompat.Type.ime()
                compose.runOnUiThread { WindowCompat.getInsetsController(window, window.decorView).hide(ime) }
                compose.waitUntil(5000) { ViewCompat.getRootWindowInsets(window.decorView)?.isVisible(ime) == false }
                scroll("成绩内容", "不及格")
                compose.onNodeWithText("不及格").performSemanticsAction(SemanticsActions.OnClick) { it() }.assertIsSelected()
                scrollToControl("查看临床技能成绩详情").performClick()
                compose.onNodeWithContentDescription("修正成绩或学分").assertIsDisplayed()
                captureReviewScreen("v3-grades-correction")
                compose.copyAndCheck("课程代码", "MED02")
                compose.onNodeWithContentDescription("修正成绩或学分").performClick()
                compose.onNodeWithText("学分").performScrollTo().performTextReplacement("2")
                compose.activityRule.scenario.recreate()
                compose.onNodeWithText("学分").performScrollTo().assert(hasText("2"))
                compose.onNodeWithText("保存").performClick()
                compose.waitUntil(5000) { runBlocking { store.load().grades.single { it.key == "MED02" }.credit } == 2.0 }
                scrollToControl("查看临床技能成绩详情").performClick()
                compose.onNodeWithContentDescription("隐藏记录").performClick()
                compose.onNodeWithText("确认隐藏").performClick()
                compose.waitUntil(5000) { runBlocking { store.load().grades.none { it.key == "MED02" } } }
                scroll("成绩内容", "已隐藏 (1)")
                compose.onNodeWithText("已隐藏 (1)").performSemanticsAction(SemanticsActions.OnClick) { it() }
                compose.onNodeWithContentDescription("筛选已隐藏").assertIsSelected()
                compose.onNodeWithText("临床技能").assertIsDisplayed()
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(before), replace = true) }
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun labelsSupersededGradeInListAndDetailsAndKeepsLabelWhenFiltered() {
        val database = ToolkitDatabase.open(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val store = ToolkitStore(database)
            val before = runBlocking { store.exportBackup() }
            try {
                val initial = CourseRecord(kch = "RET01", kcmc = "生理学", xf = "3", cj = "55",
                    xnm = "2024", xqm = "1", xnmmc = "2024-2025", xqmmc = "1")
                runBlocking { store.saveGrades("manual", listOf(initial.copy(cj = "90"), initial)) }
                reload()
                compose.onNodeWithContentDescription("成绩").performClick()
                waitFor("总 GPA")

                val list = compose.onNodeWithTag("成绩内容")
                val gradeRow = hasContentDescription("查看生理学成绩详情")
                val initialRow = gradeRow and hasText("55")
                val retakeRow = gradeRow and hasText("90")
                val label = hasText("未计入统计")
                list.performScrollToNode(retakeRow)
                val retakeNode = compose.onNode(retakeRow)
                bringAboveDock(list, retakeNode)
                retakeNode.assertIsDisplayed().assert(!label)

                list.performScrollToNode(initialRow)
                val initialNode = compose.onNode(initialRow)
                bringAboveDock(list, initialNode)
                initialNode.assertIsDisplayed().assert(label)

                scroll("成绩内容", "不及格")
                compose.onNodeWithText("不及格").performSemanticsAction(SemanticsActions.OnClick) { it() }.assertIsSelected()
                list.performScrollToNode(initialRow)
                bringAboveDock(list, initialNode)
                initialNode.assertIsDisplayed().assert(label).performClick()
                compose.onNode(label and !gradeRow).assertIsDisplayed()
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(before), replace = true) }
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun restoresGradeAndPlanManagementDraftsAfterRecreation() {
        val database = ToolkitDatabase.open(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val store = ToolkitStore(database)
            val before = runBlocking { store.exportBackup() }
            try {
                runBlocking {
                    val course = PlannedCourse("REC01", "医学统计实习", 2.0, "2026", "1", "否")
                    store.setSetting(teachingPlanKey, TeachingPlan("医学培养方案", 10.0, listOf(course)).toJson())
                }
                reload()
                compose.onNodeWithContentDescription("成绩").performClick()
                scroll("成绩内容", "管理全部数据")
                compose.onNodeWithText("管理全部数据").performClick()
                compose.onNodeWithContentDescription("新增成绩").performClick()
                compose.onNodeWithText("课程名称").performTextInput("临床病例讨论")
                compose.activityRule.scenario.recreate()
                compose.onNodeWithText("课程名称").performScrollTo().assert(hasText("临床病例讨论"))
                compose.onNodeWithText("取消").performClick()
                compose.onNodeWithContentDescription("返回").performClick()
                scrollToControl("教学计划管理").performClick()
                compose.onNodeWithText("医学统计实习").performClick()
                compose.onNodeWithText("学分").performTextReplacement("3.5")
                compose.activityRule.scenario.recreate()
                compose.onNodeWithText("学分").performScrollTo().assert(hasText("3.5"))
                compose.onNodeWithText("保存").performClick()
                compose.waitUntil(5000) {
                    runBlocking { store.load().plan?.courses?.single { it.key == "REC01" }?.credits } == 3.5
                }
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
