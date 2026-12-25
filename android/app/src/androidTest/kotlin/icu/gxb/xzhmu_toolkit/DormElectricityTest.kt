package icu.gxb.xzhmu_toolkit

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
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
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DormElectricityTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun pastesSharedLinkAndExplainsWhereToFindIt() = withElectricityPrefs {
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("首页")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("设置").performClick()
        compose.onNodeWithTag("设置内容").performScrollToNode(hasText("宿舍电量与预警"))
        compose.onNodeWithText("宿舍电量与预警").performClick()
        compose.onNodeWithText("企业微信账号接入").assertIsDisplayed()
        compose.onNodeWithText("如何获取链接？").performClick()
        compose.onNodeWithText("复制链接", substring = true).assertIsDisplayed()
        captureReviewScreen("dorm-link")
        compose.onNodeWithText("如何获取链接？").performClick()
        val clipboard = compose.activity.getSystemService(ClipboardManager::class.java)
        val paste = compose.onNodeWithContentDescription("从剪贴板粘贴")
        compose.runOnIdle { clipboard.setPrimaryClip(ClipData.newPlainText("空白", " ")) }
        paste.performClick()
        compose.onNodeWithText("剪贴板中没有可用链接").assertIsDisplayed()
        val link = "https://h5.17wanxiao.com/app?customercode=1000058&account=20230001"
        compose.runOnIdle { clipboard.setPrimaryClip(ClipData.newPlainText("水电链接", link)) }
        paste.performClick()
        compose.onNodeWithText(link).assertIsDisplayed()
        compose.onNodeWithText("提取并查询").assertIsEnabled()
    }

    @Test
    fun configuresLinkThresholdsAndShowsHomeAlertCard() = withElectricityPrefs { history ->
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        history.saveAccount(DormAccount("1000058", "202302010410"))
        history.setAutoRefreshPolicy(DormAutoRefreshPolicy.ManualOnly)
        history.setThreshold(10.0)
        history.setMinDays(3.0)
        val meter = DormMeter("202302010410", "1000058", "西校区_9号宿舍楼_4层_412房间", "51101")
        history.record(meter, ElectricityReading(now - 2 * day - 60_000L, 17.0))
        val reading = ElectricityReading(now - 60_000L, 9.0)
        val collected = Instant.ofEpochMilli(reading.time).atZone(campusZone)
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        val details = DormPageDetails(meter.type, reading.balance, null, collected.format(formatter), "一般送电", emptyList(), emptyList())
        history.record(meter, reading, details = details)

        // Wait for Home and verify alert card, RMB conversion, forecast and both alert pills
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("宿舍电量")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("首页内容").performScrollToNode(hasText("9.00 度"))
        compose.onNodeWithText("9.00 度").assertIsDisplayed()
        compose.onNodeWithText("≈ ¥4.93").assertIsDisplayed()
        compose.onNodeWithText("电量低于 10.0 度").assertIsDisplayed()
        compose.onNodeWithText("预计不足 3.0 天").assertIsDisplayed()

        val empty = details.copy(balance = 0.0)
        history.record(meter, ElectricityReading(now - 30_000L, 0.0), details = empty)
        compose.onNodeWithTag("首页内容").performScrollToNode(hasText("电量已耗尽"))
        compose.onNodeWithText("电量已耗尽").assertIsDisplayed()
        compose.onNodeWithText("电表显示「一般送电」").assertIsDisplayed()
        history.record(meter, ElectricityReading(now, 0.0), details = empty.copy(collectedAt = collected.minusDays(2).format(formatter)))
        compose.onNodeWithTag("首页内容").performScrollToNode(hasText("最近读数"))
        compose.onNodeWithText("最近读数").assertIsDisplayed()
        compose.onNodeWithText("电量已耗尽").assertDoesNotExist()
        compose.onNodeWithContentDescription("刷新宿舍电量").assertIsDisplayed()

        // Navigate to settings via card button and verify validation + threshold persistence
        compose.onNodeWithContentDescription("宿舍电量设置").performClick()
        compose.onNodeWithTag("宿舍电量设置内容").performScrollToNode(hasText("企业微信账号接入"))
        compose.onNodeWithText("202302010410").performScrollTo()
        compose.onNodeWithText("1000058").assertIsDisplayed()
        compose.onNodeWithText("202302010410").assertIsDisplayed()
        compose.onNodeWithText("粘贴 17wanxiao 水电链接").performClick().performTextInput("https://example.com/bad")
        compose.onNodeWithText("提取并查询").performScrollTo().performClick()
        compose.onNodeWithText("请输入企业微信中的 17wanxiao HTTPS 链接").assertIsDisplayed()

        compose.onNodeWithTag("宿舍电量设置内容").performScrollToNode(hasText("保存预警设置"))
        compose.onNodeWithText("低电量提醒阈值（度，0 为关闭）").performClick().performTextReplacement("15")
        compose.onNodeWithText("保存预警设置").performScrollTo().performClick()
        assertEquals(15.0, history.threshold, 0.0001)
    }

    @Test
    fun showsRefreshPolicyAndHistoricalUsageInSettings() = withSampleCampusIfReviewing {
        withElectricityPrefs { history ->
            history.saveAccount(DormAccount("1000058", "202302010410"))
            val meter = DormMeter("202302010410", "1000058", "西校区_9号宿舍楼_4层_412房间", "51101")
            val details = DormPageDetails(
                meterType = "51101",
                balance = 382.49,
                todayUse = 5.11,
                collectedAt = "2026-11-29 17:42:13",
                meterStatus = "一般送电",
                weeklyUsage = listOf(
                    DormDailyUsage("11-23", "星期一", 7.22),
                    DormDailyUsage("11-24", "星期二", 8.12),
                    DormDailyUsage("11-25", "星期三", 8.13),
                    DormDailyUsage("11-26", "星期四", 8.24),
                    DormDailyUsage("11-27", "星期五", 9.13),
                    DormDailyUsage("11-28", "星期六", 9.21),
                    DormDailyUsage("11-29", "星期日", 5.11),
                ),
                monthlyUsage = listOf(
                    DormMonthlyUsage("2026-10", 88.52),
                    DormMonthlyUsage("2026-11", 233.44),
                ),
            )
            history.record(meter, ElectricityReading(1795945333000L, 382.49), details = details, roomVerify = "3-32--154-412")
            assertEquals(DormAutoRefreshPolicy.EveryOpen, history.autoRefreshPolicy)

            compose.waitUntil(5_000) { compose.onAllNodes(hasText("382.49 度")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("宿舍电量设置").performScrollTo()
            compose.waitForIdle()
            captureReviewScreen("dorm-home-unified")
            compose.onNodeWithContentDescription("宿舍电量设置").performClick()
            compose.onNodeWithText("电量概览与预测").assertIsDisplayed()
            compose.onNodeWithContentDescription("立即刷新").assertHasClickAction().assertIsEnabled()
            compose.onNodeWithText("当前余额").assertIsDisplayed()
            compose.onNodeWithText(if (LocalDateTime.now(campusZone).toLocalDate().toString() == "2026-11-29")
                "今日已用" else "采集日已用").assertIsDisplayed()
            compose.onNodeWithText("预计可用").assertIsDisplayed()
            compose.onNodeWithText("近 7 日用电").assertIsDisplayed()
            captureReviewScreen("dorm-overview")

            compose.onNodeWithTag("宿舍电量设置内容").performScrollToNode(hasText("每次打开自动刷新"))
            compose.onNodeWithText("每次打开自动刷新").assertIsDisplayed()
            compose.onNodeWithText("切换刷新策略").performScrollTo().performClick()
            compose.onNodeWithText("每 30 分钟自动刷新").performClick()
            assertEquals(DormAutoRefreshPolicy.Interval30m, history.autoRefreshPolicy)

            compose.onNodeWithTag("宿舍电量设置内容").performScrollToNode(hasText("近 7 日用电"))
            compose.onNodeWithText("近 7 日用电").assertIsDisplayed()
            compose.waitForIdle()
            captureReviewScreen("dorm-settings-chart")
            compose.onNodeWithTag("宿舍电量设置内容").performScrollToNode(hasText("月度用电统计"))
            compose.onNodeWithText("2026年11月").assertIsDisplayed()
            compose.waitForIdle()
            captureReviewScreen("dorm-settings-months")
        }
    }

    private fun withSampleCampusIfReviewing(block: () -> Unit) {
        if (InstrumentationRegistry.getArguments().getString("reviewScreenshots") != "true") {
            block()
            return
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = ToolkitDatabase.open(context)
        try {
            val store = ToolkitStore(database)
            val before = runBlocking { store.exportBackup() }
            try {
                val now = LocalDateTime.now(campusZone)
                val monday = now.toLocalDate().minusWeeks(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val day = now.dayOfWeek.value
                val session = ClassSession("内科学", 2, day, 1, 13, TeachingType.values[0], "王倩", "徐州市中心医院", true)
                val stamp = Instant.now().epochSecond
                val examDate = now.toLocalDate().plusDays(3)
                runBlocking {
                    database.dao().putTerms(listOf(StoredTerm("2026-1", "2026-2027 学年第一学期", monday.toEpochDay(), 8, stamp)))
                    database.dao().insertVersions(listOf(StoredTimetable("review", "2026-1", stamp, listOf(session))))
                    store.saveExams(ExamCapture("2026-1", "2026-2027 学年第一学期", listOf(
                        Exam("EX1", "危重病医学", "$examDate (09:00-11:00)", "主校区教学楼", "主校区", "期末考试", "", "闭卷"),
                    )))
                }
                compose.runOnUiThread {
                    ViewModelProvider(compose.activity)[ToolkitModel::class.java].refresh()
                }
                compose.waitUntil(5_000) { compose.onAllNodes(hasText("最近一场考试")).fetchSemanticsNodes().isNotEmpty() }
                block()
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(before), replace = true) }
            }
        } finally {
            database.close()
        }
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

}

internal fun withElectricityPrefs(block: (ElectricityHistory) -> Unit) {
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
