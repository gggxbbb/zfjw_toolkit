package icu.gxb.xzhmu_toolkit

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ToolkitNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun dragsAcrossTabsAndNavigatesOnlyOnRelease() {
        compose.waitUntil(5_000) { compose.onAllNodes(hasContentDescription("首页")).fetchSemanticsNodes().isNotEmpty() }
        val home = compose.onNodeWithContentDescription("首页")
        val timetable = compose.onNodeWithContentDescription("课表")
        val grades = compose.onNodeWithContentDescription("成绩")
        val homeCenter = home.fetchSemanticsNode().boundsInRoot.center
        val gradesCenter = grades.fetchSemanticsNode().boundsInRoot.center
        if (homeCenter.y != gradesCenter.y) {
            compose.onNodeWithTag("悬浮导航").assertDoesNotExist()
            grades.performTouchInput { click() }.assertIsSelected()
            home.performTouchInput { click() }.assertIsSelected()
            return
        }

        fun assertIndicatorAt(x: Float) {
            val indicator = compose.onNodeWithTag("导航选中背景").fetchSemanticsNode().boundsInRoot
            assertEquals(x, indicator.center.x, 2f)
        }
        val toGrades = gradesCenter - homeCenter
        val toTimetable = timetable.fetchSemanticsNode().boundsInRoot.center - gradesCenter
        val partialDrag = toGrades * 0.2f
        assertIndicatorAt(homeCenter.x)
        home.performTouchInput {
            down(center + toGrades * 0.1f)
            moveBy(partialDrag)
        }
        assertIndicatorAt(homeCenter.x + partialDrag.x)
        home.performTouchInput { moveTo(center + toGrades) }
        home.assertIsSelected()
        home.performTouchInput { up() }
        grades.assertIsSelected()
        assertIndicatorAt(gradesCenter.x)

        grades.performTouchInput {
            down(center)
            moveBy(-toGrades * 1.2f)
        }
        assertIndicatorAt(homeCenter.x)
        grades.performTouchInput { cancel() }
        grades.assertIsSelected()
        assertIndicatorAt(gradesCenter.x)
        grades.performTouchInput {
            down(center)
            moveBy(-toGrades)
            moveTo(center + toTimetable)
            up()
        }
        timetable.assertIsSelected()
        timetable.performTouchInput {
            down(center)
            moveBy(-toGrades - toTimetable)
            up()
        }
        home.assertIsSelected()
        grades.performTouchInput { click() }.assertIsSelected()
        home.performTouchInput { click() }.assertIsSelected()
    }

    @Test
    fun opensHomeExamScheduleAndBackupFromRealActivity() {
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasText("同步教务数据")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("同步教务数据").assertIsDisplayed()
        compose.onNodeWithContentDescription("首页").assertIsSelected()
        compose.onNodeWithContentDescription("成绩").performClick()
        compose.onNodeWithText("暂无成绩").assertIsDisplayed()
        compose.onNodeWithContentDescription("课表").performClick().assertIsSelected()
        compose.onNodeWithText("暂无课表").assertIsDisplayed()
        compose.onNodeWithContentDescription("首页").performClick()
        compose.onNodeWithContentDescription("查看完整考表").performClick()
        compose.onNodeWithText("同步考表").assertIsDisplayed()
        compose.onNodeWithContentDescription("首页").assertDoesNotExist()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithContentDescription("设置").performClick()
        compose.onNodeWithContentDescription("返回").assertIsDisplayed()
        compose.onNodeWithTag("设置内容").performScrollToNode(hasText("数据与备份"))
        compose.onNodeWithText("数据与备份").performScrollTo().performClick()
        compose.onNodeWithText("导出完整备份").assertIsDisplayed()
    }
}
