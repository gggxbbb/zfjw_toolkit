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
