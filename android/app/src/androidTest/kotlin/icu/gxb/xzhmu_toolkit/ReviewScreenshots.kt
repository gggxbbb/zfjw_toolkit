package icu.gxb.xzhmu_toolkit

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

internal fun captureReviewScreen(name: String) {
    if (InstrumentationRegistry.getArguments().getString("reviewScreenshots") != "true") return
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val directory = File(instrumentation.targetContext.cacheDir, "review-screens").apply { mkdirs() }
    val screenshot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
    try {
        File(directory, "$name.png").outputStream().use { output ->
            check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, output))
        }
    } finally {
        screenshot.recycle()
    }
}
