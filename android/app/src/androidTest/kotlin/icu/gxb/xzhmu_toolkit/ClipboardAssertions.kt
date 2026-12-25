package icu.gxb.xzhmu_toolkit

import android.content.ClipboardManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals

internal fun ComposeTestRule.copyAndCheck(label: String, expected: String) {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    onNodeWithContentDescription("复制$label").performScrollTo().assertIsDisplayed().performClick()
    waitUntil(3_000) { onAllNodes(hasText("已复制$label")).fetchSemanticsNodes().isNotEmpty() }
    onNodeWithText("已复制$label").assertIsDisplayed()
    assertEquals(expected, runOnIdle { clipboard.primaryClip?.getItemAt(0)?.text?.toString() })
}
