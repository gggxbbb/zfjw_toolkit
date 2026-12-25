package icu.gxb.xzhmu_toolkit

import android.os.SystemClock.elapsedRealtime
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CaptureScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun showCapture(controller: CampusCapture) {
        compose.setContent {
            ToolkitTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.safeDrawingPadding()) {
                        val failure = controller.failure
                        if (failure == null) SyncProgress(controller)
                        else CaptureError(failure, controller::start, controller::signIn, null)
                    }
                }
            }
        }
    }

    @Test
    fun skipsOnlyTheCurrentSlowRequestWithMoreModulesRemaining() {
        val kinds = listOf(CaptureKind.Grades, CaptureKind.Plan, CaptureKind.Exams)
        val controller = CampusCapture(compose.activity, kinds, null)
        val modules = controller.modules
        val label = "响应较慢？跳过此项继续"
        compose.runOnIdle { modules.fetch(elapsedRealtime()) }
        val initial = checkNotNull(modules.skipCandidate)
        showCapture(controller)
        compose.onNodeWithText(label).assertDoesNotExist()
        compose.runOnIdle {
            controller.skipCurrent(initial)
            modules.progressReceived(elapsedRealtime())
            assertSame(initial, modules.skipCandidate)
        }
        compose.waitUntil(15_000) { compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0L, initial.remainingMillis(elapsedRealtime()))
        captureReviewScreen("capture-skip")
        compose.onNodeWithText(label).assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(SyncStep.Skipped, controller.progress(CaptureKind.Grades))
            assertEquals(listOf("成绩：已手动跳过"), controller.issues)
            assertEquals(SyncStep.Active, controller.progress(CaptureKind.Plan))
            assertNotSame(initial, modules.skipCandidate)
            controller.skipCurrent(initial)
            assertEquals(CaptureKind.Plan, modules.current)
        }
        compose.onNodeWithText(label).assertDoesNotExist()
        compose.runOnIdle { modules.fetch(elapsedRealtime() - 10_000L) }
        compose.onNodeWithText(label).performClick()
        compose.runOnIdle {
            assertEquals(CaptureKind.Exams, modules.current)
            modules.fetch(elapsedRealtime() - 10_000L)
        }
        compose.onNodeWithText(label).assertDoesNotExist()
        compose.runOnIdle { controller.close() }
    }

    @Test
    fun singleModuleTimeoutOffersNetworkTroubleshootingWithoutSkip() {
        val controller = CampusCapture(compose.activity, listOf(CaptureKind.Exams), null)
        compose.runOnIdle { controller.modules.fetch(elapsedRealtime() - 10_000L) }
        showCapture(controller)
        compose.onNodeWithText("响应较慢？跳过此项继续").assertDoesNotExist()
        compose.runOnIdle { controller.timedOut() }
        compose.onNodeWithText("若当前在校外网络，请确认是否需要连接校园 VPN 或稍后重试").assertIsDisplayed()
        captureReviewScreen("capture-timeout")
        compose.runOnIdle { controller.close() }
    }
}
