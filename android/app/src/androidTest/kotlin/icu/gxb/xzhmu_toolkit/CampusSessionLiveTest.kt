package icu.gxb.xzhmu_toolkit

import android.os.Build
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CampusSessionLiveTest {
    @Test
    fun checksExistingCampusSessionWithoutReadingRecords() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveCampus") == "existing")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        runBlocking(Dispatchers.Main) {
            assumeTrue(SyncEnvironment.read(context).hasCookie)
            val capture = HeadlessCapture(context, CapturePurpose.SessionKeepAlive, null) { _, _, _ ->
                error("会话检查不应保存教务数据")
            }
            val outcome = withTimeout(150_000) { capture.run {} }
            assertNull(outcome.batch)
            val sessions = outcome.sessions
            android.util.Log.i("CampusSessionTest", sessions.toString())
            if (sessions.portal == SessionHealth.Expired) {
                assertTrue(outcome.issues.contains("需要重新登录数字徐医"))
            } else {
                assertEquals(outcome.issues.toString(), SessionHealth.Valid, sessions.academic)
                assertTrue(outcome.issues.isEmpty())
            }
        }
    }

    // 使用独立的 WebView 数据目录，单独运行本测试时传入 -e liveCampus true。
    @Test
    fun anonymousAcademicCookieLeadsToTheActualPortalLoginForm() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveCampus") == "true")
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        runBlocking(Dispatchers.Main) {
            WebView.setDataDirectorySuffix("anonymous-campus")
            val loaded = CompletableDeferred<Unit>()
            val web = WebView(context)
            try {
                web.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        loaded.complete(Unit)
                    }
                }
                web.loadUrl("https://$academicHost/xtgl/login_slogin.html")
                withTimeout(30_000) { loaded.await() }
                assertTrue(SyncEnvironment.read(context).hasAcademicCookie)
            } finally {
                web.destroy()
            }

            for (purpose in listOf(CapturePurpose.SessionKeepAlive, CapturePurpose.DataSync)) {
                val capture = HeadlessCapture(context, purpose, null) { _, _, _ ->
                    error("未登录时不应保存教务数据")
                }
                val outcome = withTimeout(90_000) { capture.run {} }
                assertNull(outcome.batch)
                assertEquals("$purpose ${outcome.issues}", SessionHealth.Expired, outcome.sessions.academic)
                assertEquals("$purpose ${outcome.issues}", SessionHealth.Expired, outcome.sessions.portal)
                assertEquals(listOf("需要重新登录数字徐医"), outcome.issues)
            }
        }
    }
}
