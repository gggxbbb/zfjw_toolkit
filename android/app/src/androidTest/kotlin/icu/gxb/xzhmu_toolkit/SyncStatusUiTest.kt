package icu.gxb.xzhmu_toolkit

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SyncStatusUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun showsSyncSavedMessageAboveFloatingNavigation() {
        waitFor("首页")
        val message = "同步数据已保存"
        compose.runOnIdle { ViewModelProvider(compose.activity)[ToolkitModel::class.java].message(message) }
        waitFor(message)
        compose.onNodeWithText(message).assertIsDisplayed()
        if (compose.activity.resources.configuration.screenWidthDp < 840) {
            val snackbar = compose.onNodeWithTag("底部操作提示").getUnclippedBoundsInRoot()
            val dock = compose.onNodeWithTag("悬浮导航").getUnclippedBoundsInRoot()
            assertTrue("同步完成提示位于悬浮导航上方", snackbar.bottom < dock.top)
        }
        captureReviewScreen("v3-sync-saved-message")
    }

    @Test
    fun opensStatusCenterAndPersistsSelectedInterval() = withStore { store, _ ->
        waitFor("同步教务数据")
        compose.onNodeWithText(homeDateTitle(LocalDate.now(campusZone))).assertIsDisplayed()
        compose.onNodeWithContentDescription("查看教务数据同步").performClick()
        compose.onNodeWithText("教务数据同步").assertIsDisplayed()
        compose.onNodeWithText("立即同步全部").assertIsDisplayed()
        captureReviewScreen("sync-center")
        compose.onNodeWithText("自动同步设置").performClick()
        scrollSettings("自动同步间隔")
        val interval = compose.onNodeWithContentDescription("自动同步间隔")
        interval.assertIsNotEnabled()
        compose.onNodeWithContentDescription("启动时自动静默同步").performScrollTo().performClick()
        compose.waitUntil(5000) { runBlocking { store.load().syncPreferences.autoOnLaunch } }
        interval.performClick()
        compose.onNodeWithText("每 6 小时").performClick()
        waitFor("每 6 小时")
        scrollSettings("同步与会话")
        assertEquals(6, runBlocking { store.load().syncPreferences.intervalHours })
        captureReviewScreen("sync-settings")
    }

    @Test
    fun showsSavedTeachingPlanAndSyncTimeAfterReopening() = withStore { store, model ->
        val plan = TeachingPlan("临床医学", 4.0, listOf(PlannedCourse("MED01", "解剖学", 4.0, "2026", "1", "是")))
        runBlocking {
            store.setSetting(autoSyncOnLaunchFlag, false)
            store.setSetting(keepSessionAliveFlag, false)
            store.setSetting(teachingPlanKey, plan.toJson())
        }
        compose.runOnIdle { model.refresh() }
        compose.waitUntil(5000) { compose.runOnIdle { model.data?.rawPlan == plan } }
        val planRow = hasClickAction() and hasText("教学计划")
        compose.onNodeWithContentDescription("查看教务数据同步").performClick()
        val legacyRow = compose.onNode(planRow and hasText("已同步"))
        legacyRow.assertIsDisplayed()
        assertEquals(setOf("教学计划", "已同步"), legacyRow.fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }.toSet())
        compose.onNodeWithContentDescription("关闭教务数据同步").performClick()

        val savedAt = runBlocking {
            store.saveCapture(CaptureBatch(plan = plan), null, null, 1)
            checkNotNull(store.load().rawPlan?.savedAt)
        }
        compose.runOnIdle { compose.activity.viewModelStore.clear() }
        compose.activityRule.scenario.recreate()
        val reopened = compose.runOnIdle { ViewModelProvider(compose.activity)[ToolkitModel::class.java] }
        assertNotSame(model, reopened)
        compose.waitUntil(5000) { compose.runOnIdle { reopened.data?.rawPlan?.savedAt == savedAt } }
        compose.onNodeWithContentDescription("查看教务数据同步").performClick()
        val savedTime = Instant.ofEpochSecond(savedAt).atZone(campusZone)
        val timeLabel = if (savedTime.toLocalDate() == LocalDate.now(campusZone)) {
            "今天 ${savedTime.format(DateTimeFormatter.ofPattern("HH:mm"))} · "
        } else instantLabel(savedAt)
        compose.onNode(planRow and hasText("已同步") and hasText(timeLabel, substring = true)).assertIsDisplayed()
        captureReviewScreen("sync-plan-reopened")
    }

    @Test
    fun keepsPendingUpdateReachableAndSavesOnlyAfterConfirmation() = withStore { store, model ->
        val today = LocalDate.now(campusZone)
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val a = ClassSession("医学导论", 1, 1, 1, 2, location = "教学楼")
        val b = ClassSession("组织学", 1, 2, 1, 2)
        val timetable = TimetableCapture("2026/3", "第一学期", listOf(a, b))
        runBlocking { store.saveTimetable(timetable, monday, 16, null) }
        val grade = CourseRecord(kch = "MED01", kcmc = "医学导论", xf = "3", cj = "85")
        val changed = timetable.copy(sessions = listOf(a.copy(location = "实验楼"), ClassSession("生理学", 1, 3, 1, 2)))
        runBlocking(Dispatchers.Main) {
            model.checkCapturedUpdates(CaptureBatch(grades = listOf(grade), timetable = changed), Instant.now().epochSecond, emptyList())
        }
        val indicator = "有 2 项教务更新待核对，查看同步详情"
        waitFor("检测到教务数据更新")
        compose.onNodeWithText("新增 1").assertIsDisplayed()
        compose.onNodeWithText("取消 1").assertIsDisplayed()
        compose.onNodeWithText("调整 1").assertIsDisplayed()
        compose.onNodeWithContentDescription(indicator).assertIsDisplayed()
        assertEquals(1, runBlocking { store.timetableHistory(timetable.term).size })
        assertEquals(0, runBlocking { store.load().gradeHistory.size })
        assertFalse(compose.runOnIdle { model.busy })
        captureReviewScreen("sync-pending-home")
        compose.onNodeWithText("稍后").performClick()
        compose.onNodeWithText("检测到教务数据更新").assertDoesNotExist()
        compose.onNodeWithContentDescription("课表").performClick()
        compose.onNodeWithContentDescription(indicator).assertIsDisplayed()
        captureReviewScreen("sync-compact")
        compose.onNodeWithContentDescription(indicator).performClick()
        compose.onNodeWithText("核对并保存更新").assertIsDisplayed()
        captureReviewScreen("sync-pending-sheet")
        compose.onNodeWithText("核对并保存更新").performClick()
        compose.onNodeWithText("保存同步结果").performClick()
        compose.waitUntil(5000) { compose.runOnIdle { model.pendingSync == null } }
        assertEquals(2, runBlocking { store.timetableHistory(timetable.term).size })
        assertEquals(listOf(grade), runBlocking { store.load().rawGrades })
    }

    private fun withStore(test: (ToolkitStore, ToolkitModel) -> Unit) {
        val database = ToolkitDatabase.open(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val store = ToolkitStore(database)
            val before = runBlocking { store.exportBackup() }
            try {
                val model = compose.runOnIdle { ViewModelProvider(compose.activity)[ToolkitModel::class.java] }
                waitFor("首页")
                test(store, model)
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(before), replace = true) }
            }
        } finally {
            database.close()
        }
    }

    private fun waitFor(label: String) {
        compose.waitUntil(5000) { compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun scrollSettings(label: String) {
        compose.onNodeWithTag("设置内容").performScrollToNode(hasText(label))
        compose.onNodeWithText(label).performScrollTo()
    }
}
