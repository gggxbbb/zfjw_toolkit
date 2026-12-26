package icu.gxb.xzhmu_toolkit

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation

class MainActivity : ComponentActivity() {
    private val model by viewModels<ToolkitModel>()

    private fun receiveNotice(intent: Intent) {
        NoticeAction.entries.firstOrNull { it.action == intent.action }?.let { model.noticeAction = it }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receiveNotice(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) receiveNotice(intent)
        enableEdgeToEdge()
        setContent {
            val loaded = model.data != null
            LaunchedEffect(model, loaded) {
                if (loaded) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    model.refreshCourseNotice()
                    model.checkBackgroundOnForeground()
                    awaitCancellation()
                }
            }
            LaunchedEffect(model) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    model.refreshDormElectricityOnOpen()
                    model.checkReleaseUpdateOnOpen()
                    awaitCancellation()
                }
            }
            ToolkitTheme(dynamicColor = model.data?.dynamicColorEnabled ?: true) {
                ToolkitApp(model)
            }
        }
    }
}
