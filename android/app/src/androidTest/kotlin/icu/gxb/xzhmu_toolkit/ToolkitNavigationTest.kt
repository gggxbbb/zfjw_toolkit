package icu.gxb.xzhmu_toolkit

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
        compose.onNodeWithText("日程").performClick()
        val examTab = compose.onAllNodes(androidx.compose.ui.test.hasText("考表")).fetchSemanticsNodes()
        if (examTab.size == 1) compose.onNodeWithText("考表").performClick()
        compose.onNodeWithText("同步考表").assertIsDisplayed()
        compose.onNodeWithText("设置").performClick()
        compose.onNodeWithText("数据与备份").performClick()
        compose.onNodeWithText("导出完整备份").assertIsDisplayed()
    }
}
