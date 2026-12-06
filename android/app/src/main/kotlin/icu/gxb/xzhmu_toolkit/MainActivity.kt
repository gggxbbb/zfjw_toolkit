package icu.gxb.xzhmu_toolkit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.awaitCancellation

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val model: ToolkitModel = viewModel()
            val loaded = model.data != null
            LaunchedEffect(model, loaded) {
                if (loaded) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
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
