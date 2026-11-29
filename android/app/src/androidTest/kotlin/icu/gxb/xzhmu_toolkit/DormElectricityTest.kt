package icu.gxb.xzhmu_toolkit

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DormElectricityTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun configuresLinkThresholdsAndShowsHomeAlertCard() = withElectricityPrefs { history ->
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        history.saveAccount(DormAccount("1000058", "202302010410"))
        history.setThreshold(10.0)
        history.setMinDays(3.0)
        val meter = DormMeter("202302010410", "1000058", "西校区_9号宿舍楼_4层_412房间", "51101")
        history.record(meter, ElectricityReading(now - 2 * day - 60_000L, 17.0))
        history.record(meter, ElectricityReading(now - 60_000L, 9.0))

        // Wait for Home and verify alert card, RMB conversion, forecast and both alert pills
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("宿舍电量")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("首页内容").performScrollToNode(hasText("9.00 度"))
        compose.onNodeWithText("9.00 度").assertIsDisplayed()
        compose.onNodeWithText("≈ ¥4.93").assertIsDisplayed()
        compose.onNodeWithText("电量低于 10.0 度").assertIsDisplayed()
        compose.onNodeWithText("预计不足 3.0 天").assertIsDisplayed()

        // Navigate to settings via card button and verify validation + threshold persistence
        compose.onNodeWithContentDescription("宿舍电量设置").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("企业微信账号接入")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("1000058").assertIsDisplayed()
        compose.onNodeWithText("202302010410").assertIsDisplayed()
        compose.onNodeWithText("粘贴 17wanxiao 水电链接").performClick().performTextInput("https://example.com/bad")
        compose.onNodeWithText("提取并查询").performClick()
        compose.onNodeWithText("请输入企业微信中的 17wanxiao HTTPS 链接").assertIsDisplayed()

        compose.onNodeWithTag("宿舍电量设置内容").performScrollToNode(hasText("保存预警设置"))
        compose.onNodeWithText("低电量提醒阈值（度，0 为关闭）").performClick().performTextReplacement("15")
        compose.onNodeWithText("保存预警设置").performScrollTo().performClick()
        assertEquals(15.0, history.threshold, 0.0001)
    }

    @Test
    fun persistReadingsAndRestartForecastAfterRecharge() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val history = ElectricityHistory(context)
        val backup = history.storage.all
        try {
            history.storage.edit().clear().commit()
            val meter = DormMeter("account", "school", "room", "51101")
            history.record(meter, ElectricityReading(1, 10.0))
            history.record(meter, ElectricityReading(86_400_001, 8.0))
            assertEquals(4.0, electricityDays(ElectricityHistory(context).readings())!!, 0.0001)
            history.record(meter, ElectricityReading(90_000_001, 20.0))
            assertNull(electricityDays(history.readings()))
        } finally {
            restorePrefs(history, backup)
        }
    }

    private fun withElectricityPrefs(block: (ElectricityHistory) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val history = ElectricityHistory(context)
        val backup = history.storage.all
        try {
            history.storage.edit().clear().commit()
            block(history)
        } finally {
            restorePrefs(history, backup)
        }
    }

    private fun restorePrefs(history: ElectricityHistory, backup: Map<String, *>) {
        val editor = history.storage.edit().clear()
        for ((key, value) in backup) {
            when (value) {
                is String -> editor.putString(key, value)
                is Long -> editor.putLong(key, value)
                is Int -> editor.putInt(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Float -> editor.putFloat(key, value)
            }
        }
        editor.commit()
    }
}
