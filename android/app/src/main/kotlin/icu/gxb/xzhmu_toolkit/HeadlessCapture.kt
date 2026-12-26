package icu.gxb.xzhmu_toolkit

import android.content.Context
import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal class HeadlessCapture(
    context: Context,
    purpose: CapturePurpose,
    requestedPlanId: String?,
    private val kinds: List<CaptureKind> = CaptureKind.entries,
    save: (CaptureBatch, List<String>, CampusSessions) -> Deferred<Unit>,
) {
    private var saving: Deferred<Unit>? = null
    private val progress = MutableStateFlow(0)
    private val browser = CampusCapture(
        context.applicationContext, if (purpose == CapturePurpose.DataSync) kinds else emptyList(),
        requestedTimetable = null, purpose = purpose, requestedPlanId = requestedPlanId,
        onOnlineResult = { batch, issues, sessions -> saving = save(batch, issues, sessions) },
        onProgress = { progress.value++ },
    )

    suspend fun run(report: (List<ModuleSyncState>) -> Unit): HeadlessCaptureOutcome {
        fun modules() = kinds.map { ModuleSyncState(it, browser.progress(it)) }
        try {
            browser.startHidden()
            while (browser.inProgress) {
                val current = progress.value
                report(modules())
                val next = withTimeoutOrNull(browser.timeoutMillis) { progress.first { it != current } }
                if (next == null && progress.value == current && browser.inProgress) browser.timedOut()
            }
            val outcome = HeadlessCaptureOutcome(
                browser.result, modules(), browser.sessions,
                browser.issues.toList().ifEmpty { listOfNotNull(browser.failure) },
            )
            report(outcome.modules)
            saving?.await()
            if (outcome.sessions.academic == SessionHealth.Valid || outcome.sessions.portal == SessionHealth.Valid) {
                withContext(Dispatchers.IO) { CookieManager.getInstance().flush() }
            }
            return outcome
        } finally {
            close()
        }
    }

    fun close() = browser.close()
}
