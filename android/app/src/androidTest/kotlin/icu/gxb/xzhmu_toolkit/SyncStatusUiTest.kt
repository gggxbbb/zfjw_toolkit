package icu.gxb.xzhmu_toolkit

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.text.TextLayoutResult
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
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SyncStatusUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun syncArcChangesShapeAndSettlesOnCompletion() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 26 && android.animation.ValueAnimator.areAnimatorsEnabled())
        val complete = mutableStateOf(false)
        val clock = compose.mainClock
        clock.autoAdvance = false
        fun frame() = compose.onNodeWithTag("同步图标").captureToImage().asAndroidBitmap()
        try {
            compose.runOnUiThread {
                compose.activity.setContent {
                    ToolkitTheme {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Box(Modifier.testTag("同步图标")) { SyncProgressIcon(complete.value) }
                        }
                    }
                }
            }
            clock.advanceTimeBy(100)
            val spinner = compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
            spinner.assertIsDisplayed()
            val initial = frame()
            clock.advanceTimeBy(180)
            val rotating = frame()
            captureReviewScreen("sync-rotating")
            assertFalse(initial.sameAs(rotating))
            compose.runOnUiThread { complete.value = true }
            clock.advanceTimeBy(110)
            val bending = frame()
            captureReviewScreen("sync-bending")
            clock.advanceTimeBy(900)
            val check = frame()
            captureReviewScreen("sync-check")
            assertFalse(rotating.sameAs(bending))
            assertFalse(bending.sameAs(check))
            clock.advanceTimeBy(200)
            assertTrue(check.sameAs(frame()))
            spinner.assertDoesNotExist()
        } finally {
            clock.autoAdvance = true
        }
    }

    @Test
    fun showsTheRefreshIndicatorUntilBothTasksFinish() {
        val status = mutableStateOf(SyncIndicatorStatus.Idle)
        val electricity = mutableStateOf(false)
        val today = LocalDate.now(campusZone)
        compose.runOnUiThread {
            compose.activity.setContent {
                ToolkitTheme {
                    HomeRefreshBox(PaddingValues(), electricity.value, status.value,
                        onRefresh = { throw AssertionError("任务状态变化不应发起下拉刷新") }) {
                        HomeDateHeading(today, null)
                    }
                }
            }
        }
        val label = compose.onNode(hasStateDescription("正在刷新首页"))
        val spinner = compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
        label.assertDoesNotExist()
        compose.runOnIdle { status.value = SyncIndicatorStatus.SyncingData }
        label.assertIsDisplayed()
        spinner.assertIsDisplayed()
        compose.runOnIdle { electricity.value = true }
        compose.runOnIdle { status.value = SyncIndicatorStatus.UpToDate }
        label.assertIsDisplayed()
        spinner.assertIsDisplayed()
        compose.runOnIdle { electricity.value = false }
        label.assertDoesNotExist()
        spinner.assertDoesNotExist()
    }

    @Test
    fun pullsToRefreshWithoutCredentialsAndResetsDismissedNotices() = withElectricityPrefs {
        withStore { _, model ->
            assumeFalse("下拉登录提示测试需要未登录的设备", SyncEnvironment.read(compose.activity).hasCookie)
            fun pull() {
                compose.onNodeWithTag("首页内容").performTouchInput {
                    swipeDown(startY = height * 0.08f, endY = height * 0.82f, durationMillis = 480)
                }
                waitFor("教务数据同步")
            }
            fun closeStatus() = compose.onNodeWithContentDescription("关闭教务数据同步").performClick()
            fun failExam() = compose.runOnIdle { model.recordCaptureFailure(listOf("考表：学校暂未返回完整数据")) }
            val failure = "部分教务数据同步失败"
            val expired = "数字徐医登录已过期，离线数据仍可查看"
            val dismiss = "关闭同步提示"
            pull()
            compose.onNodeWithText("尚未登录数字徐医，可开始首次同步").assertIsDisplayed()
            closeStatus()
            runBlocking(Dispatchers.Main) {
                model.enterForegroundCapture()
                try {
                    assertEquals(ManualSyncDecision.Busy, model.refreshAcademicNow())
                } finally {
                    model.leaveForegroundCapture()
                }
            }
            failExam()
            waitFor(failure)
            compose.onNodeWithTag("教务同步异常角标", useUnmergedTree = true).assertIsDisplayed()
            captureReviewScreen("home-sync-failure")
            compose.onNodeWithText("查看").performClick()
            compose.onNodeWithText("重试同步").assertIsDisplayed()
            compose.onNodeWithText("重新登录数字徐医").assertDoesNotExist()
            closeStatus()
            compose.onNodeWithContentDescription(dismiss).performClick()
            failExam()
            compose.onNodeWithText(failure).assertDoesNotExist()
            compose.onNodeWithTag("教务同步异常角标", useUnmergedTree = true).assertIsDisplayed()
            runBlocking(Dispatchers.Main) {
                model.startOnlineSave(CaptureBatch(exams = ExamCapture("notice", "测试学期", emptyList())), emptyList()).await()
            }
            compose.onNodeWithTag("教务同步异常角标", useUnmergedTree = true).assertDoesNotExist()
            failExam()
            compose.onNodeWithText(failure).assertIsDisplayed()
            compose.onNodeWithContentDescription(dismiss).performClick()
            pull()
            compose.onNodeWithText("尚未登录数字徐医，可开始首次同步").assertIsDisplayed()
            compose.onNodeWithText(expired).assertDoesNotExist()
            closeStatus()
            val access = CampusSession()
            access.academicDenied()
            access.loginFormRequired()
            compose.runOnIdle { model.recordCaptureFailure(listOf("需要重新登录数字徐医"), access.sessions) }
            compose.onNodeWithContentDescription("数字徐医登录已过期，点击处理").performClick()
            compose.onNodeWithText("去登录数字徐医").assertIsDisplayed()
            closeStatus()
            compose.onNodeWithText(expired).assertIsDisplayed()
            compose.onNodeWithText("去登录").assertHasClickAction()
            compose.onNodeWithContentDescription("数字徐医登录已过期，点击处理").assertIsDisplayed()
            captureReviewScreen("home-sync-expired")
            compose.onNodeWithContentDescription(dismiss).performClick()
            compose.onNodeWithText(expired).assertDoesNotExist()
            compose.onNodeWithContentDescription("成绩").performClick()
            compose.onNodeWithContentDescription("首页").performClick()
            compose.onNodeWithText(expired).assertDoesNotExist()
        }
    }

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
        val today = LocalDate.now(campusZone)
        val weekday = weekdays[today.dayOfWeek.value - 1]
        val week = runBlocking { store.load().terms.homeTermAt(today)?.weekAt(today) }
        assertCompleteLine("${today.monthValue}月${today.dayOfMonth}日")
        assertCompleteLine(weekday)
        if (week != null) assertCompleteLine("第 $week 周")
        compose.onNodeWithContentDescription("查看教务数据同步").performClick()
        compose.onNodeWithText("教务数据同步").assertIsDisplayed()
        compose.onNodeWithText("立即同步全部").assertIsDisplayed()
        captureReviewScreen("sync-center")
        compose.onNodeWithText("自动同步设置").performClick()
        scrollSettings("自动同步间隔")
        val interval = compose.onNodeWithText("自动同步间隔")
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
    fun keepsBothHomeTitleLinesVisibleWithCurrentSyncAndSettingsActions() = withStore { store, model ->
        val today = LocalDate.now(campusZone)
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(12)
        val timetable = TimetableCapture("home-header", "秋季学期",
            listOf(ClassSession("临床医学", 13, today.dayOfWeek.value, 1, 2)))
        runBlocking { store.saveTimetable(timetable, monday, 16, null) }
        runBlocking(Dispatchers.Main) { model.startOnlineSave(CaptureBatch(timetable = timetable), emptyList()).await() }

        val weekday = weekdays[today.dayOfWeek.value - 1]
        val weekText = "第 13 周"
        waitFor(weekText)
        val dateBounds = assertCompleteLine("${today.monthValue}月${today.dayOfMonth}日")
        val weekdayBounds = assertCompleteLine(weekday)
        val weekBounds = assertCompleteLine(weekText)
        val sync = compose.onNodeWithContentDescription("已是最新，查看同步详情").assertHasClickAction().assertIsDisplayed()
        val settings = compose.onNodeWithContentDescription("设置").assertHasClickAction().assertIsDisplayed()
        val syncBounds = sync.getUnclippedBoundsInRoot()
        val settingsBounds = settings.getUnclippedBoundsInRoot()
        assertTrue(dateBounds.bottom <= weekdayBounds.top)
        assertEquals(dateBounds.left.value, weekdayBounds.left.value, 1f)
        assertTrue(weekdayBounds.right <= weekBounds.left && weekBounds.top < weekdayBounds.bottom && weekdayBounds.top < weekBounds.bottom)
        if (compose.activity.resources.configuration.screenWidthDp < 840) {
            assertTrue(maxOf(dateBounds.right, weekBounds.right) <= syncBounds.left)
            assertTrue(syncBounds.right <= settingsBounds.left)
        } else {
            assertTrue(syncBounds.right <= dateBounds.left)
            assertTrue(settingsBounds.right <= weekdayBounds.left)
        }
        sync.performClick()
        compose.onNodeWithText("教务数据同步").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭教务数据同步").performClick()
        settings.performClick()
        compose.onNodeWithTag("设置内容").assertIsDisplayed()
    }

    private fun assertCompleteLine(expected: String) = compose.onNodeWithText(expected, useUnmergedTree = true)
        .assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout ->
            val results = mutableListOf<TextLayoutResult>()
            assertTrue(getLayout(results))
            val layout = results.single()
            assertEquals(expected, layout.layoutInput.text.text)
            assertEquals(1, layout.lineCount)
            assertFalse("$expected 出现省略号", layout.isLineEllipsized(0))
            assertEquals(expected.length, layout.getLineEnd(0, visibleEnd = true))
            assertTrue("$expected 超出控件宽度", layout.getLineLeft(0) >= 0 && layout.getLineRight(0) <= layout.size.width + 1)
            assertTrue("$expected 超出控件高度", layout.getLineBottom(0) <= layout.size.height + 1)
        }.getUnclippedBoundsInRoot()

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
            store.applyOnlineCapture(CaptureBatch(plan = plan), Instant.now().epochSecond)
            checkNotNull(store.load().lastModuleChecks[CaptureKind.Plan]?.checkedAt)
        }
        compose.runOnIdle { compose.activity.viewModelStore.clear() }
        compose.activityRule.scenario.recreate()
        val reopened = compose.runOnIdle { ViewModelProvider(compose.activity)[ToolkitModel::class.java] }
        assertNotSame(model, reopened)
        compose.waitUntil(5000) { compose.runOnIdle { reopened.data?.lastModuleChecks?.get(CaptureKind.Plan)?.checkedAt == savedAt } }
        compose.onNodeWithContentDescription("查看教务数据同步").performClick()
        val savedTime = Instant.ofEpochSecond(savedAt).atZone(campusZone)
        val timeLabel = if (savedTime.toLocalDate() == LocalDate.now(campusZone)) {
            "今天 ${savedTime.format(DateTimeFormatter.ofPattern("HH:mm"))} · "
        } else instantLabel(savedAt)
        val summary = checkNotNull(reopened.data?.lastModuleChecks?.get(CaptureKind.Plan)).summary
        compose.onNode(planRow and hasText(summary) and hasText(timeLabel, substring = true)).assertIsDisplayed()
        captureReviewScreen("sync-plan-reopened")
    }

    @Test
    fun showsAutomaticallySavedModulesAndAllowsRetryAfterPartialSync() = withStore { store, model ->
        val today = LocalDate.now(campusZone)
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val course = ClassSession("医学导论", 1, 1, 1, 2, location = "教学楼")
        val timetable = TimetableCapture("2026/3", "第一学期", listOf(course))
        runBlocking {
            store.setSetting(autoSyncOnLaunchFlag, false)
            store.setSetting(keepSessionAliveFlag, false)
            store.saveTimetable(timetable, monday, 16, null)
        }
        val grade = CourseRecord(kch = "MED01", kcmc = "医学导论", xf = "3", cj = "85")
        val changed = timetable.copy(sessions = listOf(course.copy(location = "实验楼")))
        val batch = CaptureBatch(grades = listOf(grade), timetable = changed)
        val issue = "考表：教学管理平台暂时无法连接，请稍后重试"
        val access = CampusSession()
        access.academicVerified()
        access.academicDenied()
        access.portalVerified()
        access.academicDenied()
        runBlocking(Dispatchers.Main) {
            val backgroundSave = model.startOnlineSave(batch, listOf(issue), sessions = access.sessions)
            model.enterForegroundCapture()
            try {
                backgroundSave.await()
                model.startOnlineSave(batch, listOf(issue), sessions = access.sessions).await()
            } finally {
                model.leaveForegroundCapture()
            }
        }
        val saved = runBlocking { store.load() }
        assertEquals(2, runBlocking { store.timetableHistory(timetable.term).size })
        assertEquals(listOf(grade), saved.rawGrades)
        assertEquals(1, saved.unreadChanges.count { it.kind == CaptureKind.Timetable && it.term == timetable.term })
        runBlocking(Dispatchers.Main) { model.checkBackgroundOnForeground() }
        assertEquals(SyncIndicatorStatus.PartialOrFailed, compose.runOnIdle { model.backgroundSync.status })
        assertEquals(CampusSessions(SessionHealth.Valid, SessionHealth.Expired), model.backgroundSync.sessions)
        compose.onNodeWithContentDescription("同步异常，查看同步详情").performClick()
        compose.onNodeWithText("数字徐医已登录，教务连接失败").assertIsDisplayed()
        compose.onNodeWithText("去登录数字徐医").assertDoesNotExist()
        captureReviewScreen("session-academic-unavailable")
        compose.onNodeWithText("重试同步").assertIsDisplayed()
        compose.onNodeWithText(issue).performScrollTo().assertIsDisplayed()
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
