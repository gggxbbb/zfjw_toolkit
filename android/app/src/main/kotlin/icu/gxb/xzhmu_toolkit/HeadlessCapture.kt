package icu.gxb.xzhmu_toolkit

import android.content.Context
import android.webkit.CookieManager
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class HeadlessCaptureOutcome(
    val batch: CaptureBatch?,
    val modules: List<ModuleSyncState>,
    val sessionVerified: Boolean,
    val needsAuth: Boolean,
    val issues: List<String>,
)

internal class HeadlessCapture(
    context: Context,
    purpose: CapturePurpose,
    requestedPlanId: String?,
    save: (CaptureBatch, List<String>) -> Deferred<Unit>,
) {
    private var saving: Deferred<Unit>? = null
    private val browser = CampusCapture(
        context.applicationContext, if (purpose == CapturePurpose.DataSync) CaptureKind.entries else emptyList(),
        requestedTimetable = null, purpose = purpose, requestedPlanId = requestedPlanId,
        onOnlineResult = { batch, issues -> saving = save(batch, issues) },
    )

    suspend fun run(report: (List<ModuleSyncState>) -> Unit): HeadlessCaptureOutcome = coroutineScope {
        val timeout = launch {
            snapshotFlow { browser.progressId to browser.inProgress }.collectLatest { (_, running) ->
                if (running) {
                    delay(browser.timeoutMillis)
                    browser.timedOut()
                }
            }
        }
        try {
            browser.startHidden()
            val outcome = snapshotFlow {
                HeadlessCaptureOutcome(
                    browser.result, CaptureKind.entries.map { ModuleSyncState(it, browser.progress(it)) },
                    browser.sessionVerified, browser.needsAuth, (browser.issues + listOfNotNull(browser.failure)).distinct(),
                ) to (browser.result != null || browser.needsAuth || browser.failure != null || browser.sessionCheckFinished)
            }.first { (outcome, finished) ->
                report(outcome.modules)
                finished
            }.first
            saving?.await()
            if (outcome.sessionVerified) withContext(Dispatchers.IO) { CookieManager.getInstance().flush() }
            outcome
        } finally {
            timeout.cancel()
            close()
        }
    }

    fun close() = browser.close()
}
