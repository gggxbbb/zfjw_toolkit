package icu.gxb.xzhmu_toolkit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal enum class BrowserStage { Idle, Fetching, Calendar, Probing, Portal, Review, Failed }

// 每次发起请求都创建独立对象，上一项留下的点击事件只能操作原请求。
internal class ModuleWait(val kind: CaptureKind, private val deadline: Long) {
    fun remainingMillis(now: Long) = (deadline - now).coerceAtLeast(0L)
}

internal class CaptureQueue(val kinds: List<CaptureKind>, private val purpose: CapturePurpose) {
    private val steps = mutableStateMapOf<CaptureKind, SyncStep>()
    private var request by mutableStateOf<ModuleWait?>(null)
    private var pausedMillis = 0L
    var position by mutableIntStateOf(0)
        private set
    var stage by mutableStateOf(BrowserStage.Idle)
    var inProgress by mutableStateOf(false)
    val current get() = kinds.getOrNull(position)
    val skipCandidate get() = request?.takeIf {
        purpose == CapturePurpose.Foreground && stage == BrowserStage.Fetching && inProgress &&
            position < kinds.lastIndex && current == it.kind && progress(it.kind) == SyncStep.Active
    }

    fun canSkip(expected: ModuleWait, now: Long) = skipCandidate === expected && expected.remainingMillis(now) == 0L

    fun hasPassedModule(path: String?) = (0 until position).any { kinds[it].path == path }

    fun progress(kind: CaptureKind) = steps[kind] ?: if (kind in kinds) SyncStep.Pending else SyncStep.Skipped

    fun reset() {
        position = 0
        steps.clear()
        request = null
        inProgress = false
        stage = BrowserStage.Idle
    }

    fun fetch(now: Long) {
        val kind = checkNotNull(current)
        stage = BrowserStage.Fetching
        steps[kind] = SyncStep.Active
        request = ModuleWait(kind, now + 10_000L)
        inProgress = true
    }

    fun awaitInput(now: Long) {
        request?.let { pausedMillis = it.remainingMillis(now) }
        request = null
        inProgress = false
    }

    fun progressReceived(now: Long) {
        if (request == null) request = ModuleWait(checkNotNull(current), now + pausedMillis)
        inProgress = true
    }

    fun advance(result: SyncStep) {
        steps[checkNotNull(current)] = result
        request = null
        position++
    }

    fun skipRemaining() {
        kinds.drop(position).forEach { steps[it] = SyncStep.Skipped }
        request = null
    }

    fun importGrades() {
        steps[CaptureKind.Grades] = SyncStep.Complete
        position = kinds.size
        request = null
    }
}
