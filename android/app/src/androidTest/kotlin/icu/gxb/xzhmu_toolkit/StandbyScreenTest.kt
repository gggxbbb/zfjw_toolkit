package icu.gxb.xzhmu_toolkit

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.view.KeyEvent
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StandbyScreenTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun keepsScreenOnUntilExitOrSystemBack() = withAgenda {
        captureStandby("home")
        val home = windowState()
        enterStandby()
        waitForText("在首页同步课表和考表")
        captureStandby("empty")

        compose.activityRule.scenario.recreate()
        checkStandby()
        waitForText("在首页同步课表和考表")
        compose.onNodeWithContentDescription("退出待机").performClick()
        checkHome(home)

        enterStandby()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        checkHome(home)
    }

    @Test
    fun showsTomorrowClassesAndUpcomingExam() = withAgenda(prepare = {
        val today = LocalDate.now(campusZone)
        val monday = today.with(DayOfWeek.MONDAY).minusWeeks(11)
        val tomorrow = today.plusDays(1)
        val week = ChronoUnit.WEEKS.between(monday, tomorrow).toInt() + 1
        val day = tomorrow.dayOfWeek.value
        val timetable = TimetableCapture("standby", "秋季学期", listOf(
            ClassSession("内科学", week, day, 1, 2, teacher = "陈老师", location = "主楼 A302"),
            ClassSession("医学影像学", week, day, 3, 4, teacher = "周老师", location = "主楼 B201"),
            ClassSession("外科学", week, day, 6, 8, teacher = "李老师", location = "实验楼 405"),
        ))
        val exam = Exam("MED01", "病理学", "${today.plusDays(2)} (09:00-11:00)", "二教 301", "主校区", "期末考试", "", "闭卷")
        saveTimetable(timetable, monday, 18, null)
        saveExams(ExamCapture(timetable.term, timetable.label, listOf(exam)))
    }) {
        enterStandby()
        waitForText("内科学")
        compose.onNodeWithText("主楼 A302", substring = true).assertIsDisplayed()
        compose.onNodeWithText("病理学", substring = true).assertIsDisplayed()
        captureStandby("agenda")
    }

    @Test
    fun updatesAnOngoingExamWhileStandbyIsVisible() = withAgenda {
        enterStandby()
        waitForText("在首页同步课表和考表")
        val now = LocalDateTime.now(campusZone)
        val start = now.minusMinutes(30)
        val end = now.plusMinutes(45)
        val exam = Exam("MED02", "医学微生物学与免疫学实验",
            "${start.toLocalDate()} (${start.format(studyClock)}-${end.format(studyClock)})",
            "第二教学楼 301 教室", "主校区", "期末考试", "", "闭卷")
        compose.runOnIdle {
            ViewModelProvider(compose.activity)[ToolkitModel::class.java].update({
                saveExams(ExamCapture("standby", "秋季学期", listOf(exam)))
            })
        }
        waitForText("考试中")
        compose.onNodeWithText(exam.name).assertIsDisplayed()
        compose.onNodeWithText(exam.location).assertIsDisplayed()
        compose.onNodeWithText("后结束", substring = true).assertIsDisplayed()
        captureStandby("exam")
    }

    private fun captureStandby(name: String) {
        if (InstrumentationRegistry.getArguments().getString("reviewScreenshots") != "true") return
        InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(400, 5_000)
        captureReviewScreen("standby-$name")
    }

    private fun withAgenda(prepare: suspend ToolkitStore.() -> Unit = {}, verify: () -> Unit) {
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasContentDescription("墨水屏待机")).fetchSemanticsNodes().isNotEmpty()
        }
        val database = ToolkitDatabase.open(compose.activity)
        try {
            val store = ToolkitStore(database)
            val backup = runBlocking { store.exportBackup() }
            try {
                runBlocking {
                    database.dao().apply {
                        clearVersions()
                        clearTerms()
                        clearPending()
                        clearExams()
                    }
                    store.prepare()
                }
                val model = compose.runOnIdle { ViewModelProvider(compose.activity)[ToolkitModel::class.java] }
                compose.runOnIdle { model.refresh() }
                compose.waitUntil(5_000) { compose.runOnIdle { !model.busy && model.loadError == null } }
                compose.onNodeWithContentDescription("墨水屏待机").assertIsDisplayed()
                verify()
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(backup), replace = true) }
            }
        } finally {
            database.close()
        }
    }

    private fun enterStandby() {
        compose.onNodeWithContentDescription("墨水屏待机").performClick()
        checkStandby()
    }

    private fun checkStandby() {
        compose.waitUntil(5_000) { windowState() == WindowState(awake = true, statusBar = false, navigationBar = false) }
        compose.onNodeWithContentDescription("退出待机").assertIsDisplayed()
        compose.onNodeWithContentDescription("首页").assertDoesNotExist()
        val power = checkNotNull(compose.activity.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
        if (power.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)) {
            val status = power.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            when {
                power.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) == 0 -> waitForText("正在估算续航")
                status == BatteryManager.BATTERY_STATUS_FULL -> waitForText("已充满")
                status == BatteryManager.BATTERY_STATUS_CHARGING -> waitForText("充电中")
                else -> waitForText("已接电")
            }
        }
    }

    @OptIn(ExperimentalTestApi::class)
    private fun checkHome(home: WindowState) {
        compose.onNodeWithContentDescription("墨水屏待机").assertIsDisplayed()
        compose.onNodeWithContentDescription("退出待机").assertDoesNotExist()
        compose.waitUntil("退出待机后应恢复 $home，当前为 ${windowState()}", 5_000) { windowState() == home }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(text, substring = true).assertIsDisplayed()
    }

    private data class WindowState(val awake: Boolean, val statusBar: Boolean, val navigationBar: Boolean)

    private fun windowState() = compose.runOnIdle {
        val window = compose.activity.window
        val insets = checkNotNull(ViewCompat.getRootWindowInsets(window.decorView))
        WindowState(
            window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0,
            insets.isVisible(WindowInsetsCompat.Type.statusBars()),
            insets.isVisible(WindowInsetsCompat.Type.navigationBars()),
        )
    }
}
