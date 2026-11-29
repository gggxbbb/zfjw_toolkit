package icu.gxb.xzhmu_toolkit

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ToolkitNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun opensHomeExamScheduleAndBackupFromRealActivity() {
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasText("同步教务数据")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("同步教务数据").assertIsDisplayed()
        compose.onNode(hasText("首页") and hasClickAction()).assertIsSelected()
        compose.onNodeWithText("学业").performClick()
        compose.onNodeWithText("目标分析").performClick()
        compose.onNodeWithText("暂无教学计划").assertIsDisplayed()
        compose.onNodeWithText("采集教学计划").assertDoesNotExist()
        compose.onNodeWithText("管理计划").assertDoesNotExist()
        compose.onNodeWithContentDescription("数据管理").performClick()
        compose.onNodeWithText("编辑计划信息").assertIsDisplayed()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("日程").performClick()
        compose.onNode(hasText("课表") and hasClickAction()).assertIsSelected()
        compose.onNode(hasText("考表") and hasClickAction()).performClick()
        compose.onNodeWithText("同步考表").assertIsDisplayed()
        compose.onNode(hasText("学业") and hasClickAction()).performClick()
        compose.onNodeWithText("目标分析").assertIsSelected()
        compose.onNodeWithText("暂无教学计划").assertIsDisplayed()
        compose.onNode(hasText("日程") and hasClickAction()).performClick()
        compose.onNodeWithText("同步考表").assertIsDisplayed()
        compose.onNodeWithText("设置").performClick()
        compose.onNodeWithTag("设置内容").performScrollToNode(hasText("数据与备份"))
        compose.onNodeWithText("数据与备份").performScrollTo().performClick()
        compose.onNodeWithText("导出完整备份").assertIsDisplayed()
    }
}
