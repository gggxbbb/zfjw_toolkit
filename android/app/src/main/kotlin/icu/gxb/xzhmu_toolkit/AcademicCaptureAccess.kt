package icu.gxb.xzhmu_toolkit

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class ScheduledReport(
    val summaries: Map<CaptureKind, String>, val checkedAt: Long, val issues: List<String>, val sessions: CampusSessions,
)

// WebView 和页面的采集状态都由主线程管理。定时任务共用教务 Cookie，依次执行。
internal object AcademicCaptureAccess {
    private val workers = Mutex()
    private val foreground = mutableSetOf<Any>()
    private var running: Job? = null
    val scheduled get() = running != null
    val reports = MutableSharedFlow<ScheduledReport>()
    val dataAccess = Mutex()

    fun enter(owner: Any) {
        foreground.add(owner)
        running?.cancel()
    }

    fun leave(owner: Any) {
        foreground.remove(owner)
    }

    suspend fun <T : Any> scheduled(block: suspend () -> T): T? = workers.withLock {
        withContext(Dispatchers.Main.immediate) {
            if (foreground.isNotEmpty()) return@withContext null
            val task = async(start = CoroutineStart.LAZY) { block() }
            running = task
            try {
                task.await()
            } catch (cancelled: CancellationException) {
                currentCoroutineContext().ensureActive()
                null
            } finally {
                running = null
            }
        }
    }
}
