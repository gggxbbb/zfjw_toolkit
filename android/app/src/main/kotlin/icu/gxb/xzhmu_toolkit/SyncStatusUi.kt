package icu.gxb.xzhmu_toolkit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.format.DateTimeFormatter

private val SyncIndicatorStatus.label get() = when (this) {
    SyncIndicatorStatus.Idle -> "可同步"
    SyncIndicatorStatus.RefreshingSession -> "正在检查会话"
    SyncIndicatorStatus.SyncingData -> "正在同步"
    SyncIndicatorStatus.UpToDate -> "已是最新"
    SyncIndicatorStatus.PendingReview -> "待核对"
    SyncIndicatorStatus.NeedsAuth -> "需登录"
    SyncIndicatorStatus.PartialOrFailed -> "同步异常"
    SyncIndicatorStatus.Offline -> "后台联网已跳过"
}

private val SyncIndicatorStatus.meaning get() = when (this) {
    SyncIndicatorStatus.NeedsAuth -> Meaning.Warning
    SyncIndicatorStatus.SyncingData, SyncIndicatorStatus.PendingReview -> Meaning.Info
    SyncIndicatorStatus.UpToDate -> Meaning.Success
    SyncIndicatorStatus.PartialOrFailed -> Meaning.Danger
    else -> Meaning.Neutral
}

@Composable
internal fun SyncStatusButton(model: ToolkitModel, compact: Boolean = false, show: () -> Unit) {
    val state = model.backgroundSync
    val status = state.status
    val finished = state.modules.count { it.status == SyncStep.Complete || it.status == SyncStep.Skipped }
    val count = state.modules.size
    val updates = model.pendingSync?.updateCount ?: 0
    val description = when (status) {
        SyncIndicatorStatus.Idle -> "查看教务数据同步"
        SyncIndicatorStatus.Offline -> "后台联网已跳过，查看同步详情"
        SyncIndicatorStatus.RefreshingSession -> "正在检查数字徐医会话，查看同步详情"
        SyncIndicatorStatus.SyncingData -> "正在后台同步，已检查 $finished 项，共 $count 项，查看同步详情"
        SyncIndicatorStatus.PendingReview -> "有 $updates 项教务更新待核对，查看同步详情"
        SyncIndicatorStatus.NeedsAuth -> "数字徐医登录已过期，点击处理"
        else -> "${status.label}，查看同步详情"
    }
    if (compact) {
        CompactSyncButton(status, description, show)
    } else {
        AnimatedContent(status, Modifier.animateContentSize(), label = "同步状态") { shown ->
            if (shown in setOf(SyncIndicatorStatus.Idle, SyncIndicatorStatus.Offline, SyncIndicatorStatus.RefreshingSession)) {
                CompactSyncButton(shown, description, show)
                return@AnimatedContent
            }
            val scheme = MaterialTheme.colorScheme
            val colors = shown.meaning.colors()
            val checking = shown == SyncIndicatorStatus.SyncingData
            Surface(onClick = show, modifier = Modifier.padding(end = 4.dp).semantics { contentDescription = description },
                shape = CircleShape, color = if (checking) scheme.surfaceContainerHigh else colors.container,
                contentColor = if (checking) scheme.onSurface else colors.onContainer) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (checking) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    else Icon(when (shown) {
                        SyncIndicatorStatus.UpToDate -> Icons.Rounded.Check
                        SyncIndicatorStatus.NeedsAuth -> Icons.Rounded.Lock
                        SyncIndicatorStatus.PartialOrFailed -> Icons.Rounded.ErrorOutline
                        else -> Icons.Rounded.Sync
                    }, null, Modifier.size(14.dp))
                    Text(when (shown) {
                        SyncIndicatorStatus.SyncingData -> "$finished/$count"
                        SyncIndicatorStatus.PendingReview -> "$updates 项更新"
                        else -> shown.label
                    }, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun CompactSyncButton(status: SyncIndicatorStatus, description: String, show: () -> Unit) {
    IconButton(onClick = show) {
        val checking = status == SyncIndicatorStatus.SyncingData
        Box(Modifier.size(26.dp).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
            if (checking) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 1.5.dp)
            Icon(Icons.Rounded.Sync, null, Modifier.size(if (checking) 14.dp else 24.dp))
            if (status in setOf(SyncIndicatorStatus.PendingReview, SyncIndicatorStatus.NeedsAuth, SyncIndicatorStatus.PartialOrFailed)) {
                Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(status.meaning.colors().accent, CircleShape))
            }
        }
    }
}

@Composable
internal fun SyncStatusSheet(model: ToolkitModel, dismiss: () -> Unit, open: (Destination) -> Unit) {
    val state = model.backgroundSync
    val data = model.data
    val storedTimes = mapOf(
        CaptureKind.Grades to data?.gradeHistory?.firstOrNull()?.capturedAt,
        CaptureKind.Plan to data?.rawPlan?.savedAt,
        CaptureKind.Exams to data?.exams?.maxOfOrNull(ExamSchedule::checkedAt),
        CaptureKind.Timetable to data?.terms?.maxOfOrNull(TimetableTerm::checkedAt),
    )
    val last = state.lastSuccessAt ?: (storedTimes.values + data?.syncPreferences?.lastSilentAt).filterNotNull().filter { it > 0 }.maxOrNull()
    val now = Instant.now()
    val busy = LocalBusy.current
    ToolkitBottomSheet("教务数据同步", dismiss, footer = {
        FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (state.status) {
                SyncIndicatorStatus.PendingReview -> {
                    Button(onClick = { open(Destination.SyncReview) }, enabled = !busy) { Text("核对并保存更新") }
                    TextButton(onClick = { open(Destination.Sync) }, enabled = !busy) { Text("重新同步全部") }
                }
                SyncIndicatorStatus.NeedsAuth -> Button(onClick = { open(Destination.SyncLogin) }, enabled = !busy) { Text("去登录数字徐医") }
                SyncIndicatorStatus.PartialOrFailed -> {
                    Button(onClick = { open(Destination.Sync) }, enabled = !busy) { Text("重试同步") }
                    TextButton(onClick = { open(Destination.SyncLogin) }, enabled = !busy) { Text("重新登录数字徐医") }
                }
                SyncIndicatorStatus.SyncingData, SyncIndicatorStatus.RefreshingSession -> {
                    Button(onClick = { open(Destination.Sync) }, enabled = !busy) { Text("切至前台查看") }
                    TextButton(onClick = model::cancelBackgroundSync) { Text("取消后台同步") }
                }
                else -> {
                    Button(onClick = { open(Destination.Sync) }, enabled = !busy) { Text("立即同步全部") }
                    TextButton(onClick = { open(Destination.Settings) }, enabled = !busy) { Text("自动同步设置") }
                }
            }
        }
    }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(last?.let { syncTime(it, now) } ?: "尚未同步", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            StatusPill(state.status.label, state.status.meaning)
        }
        SessionSummary(state, now)
        for (module in state.modules) {
            val historical = storedTimes[module.kind]
            val checked = module.checkedAt ?: historical
            val idle = state.status !in setOf(SyncIndicatorStatus.SyncingData, SyncIndicatorStatus.RefreshingSession)
            val hasHistory = historical != null || (module.kind == CaptureKind.Plan && data?.rawPlan != null)
            val restored = state.status != SyncIndicatorStatus.SyncingData && module.status == SyncStep.Pending && hasHistory
            val summary = module.summary.ifBlank { if (restored) "已同步" else module.status.text }
            ToolkitCard(onClick = if (idle && !busy) ({ open(module.kind.destination) }) else null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconLine(module.kind.icon, module.kind.label)
                        checked?.let { Text(syncTime(it, now), style = MaterialTheme.typography.labelSmall) }
                    }
                    StatusPill(summary, module.status.meaning)
                }
            }
        }
        if (state.status == SyncIndicatorStatus.Offline) Text("当前网络未满足后台联网条件。")
        if (state.status == SyncIndicatorStatus.PartialOrFailed || state.status == SyncIndicatorStatus.PendingReview) {
            state.issues.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

private val CaptureKind.destination get() = when (this) {
    CaptureKind.Grades -> Destination.CaptureGrades
    CaptureKind.Plan -> Destination.CapturePlan
    CaptureKind.Exams -> Destination.CaptureExams
    CaptureKind.Timetable -> Destination.CaptureTimetable
}

@Composable
private fun SessionSummary(state: BackgroundSyncState, now: Instant) {
    val (text, meaning) = when (state.session) {
        SessionHealth.Unknown -> "尚未检查数字徐医会话" to Meaning.Neutral
        SessionHealth.NotSignedIn -> "尚未登录数字徐医，可开始首次同步" to Meaning.Neutral
        SessionHealth.Expired -> "数字徐医登录已过期，离线数据仍可查看" to Meaning.Warning
        SessionHealth.Valid -> "数字徐医会话有效" to Meaning.Success
    }
    val checked = state.sessionCheckedAt?.takeIf { state.session == SessionHealth.Valid }
    val colors = meaning.colors()
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, color = colors.container, contentColor = colors.onContainer) {
        Row(
            Modifier.padding(horizontal = toolkitCardContentPadding, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconLine(Icons.Rounded.VerifiedUser, text, Modifier.weight(1f))
            if (checked != null) {
                Text("${relativeSyncTime(checked, now)}检查", Modifier.padding(end = statusPillHorizontalPadding),
                    style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun PendingSyncNotice(pending: PendingSyncReview?, visible: Boolean, dismiss: () -> Unit, review: () -> Unit) {
    AnimatedVisibility(visible && pending != null) {
        if (pending != null) ToolkitCard {
            IconLine(Icons.Rounded.Sync, "检测到教务数据更新")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (pending.hasGradeChanges) StatusPill("新成绩", Meaning.Info)
                if (pending.hasPlanChanges) StatusPill("教学计划更新", Meaning.Info)
                if (pending.hasExamChanges) StatusPill("考表更新", Meaning.Info)
                if (pending.timetableReview?.term == null && pending.batch.timetable != null) StatusPill("新学期课表", Meaning.Info)
            }
            pending.timetableReview?.changes?.takeIf { it.isNotEmpty() }?.let { ChangeTotals(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = review) { Text("去核对") }
                TextButton(onClick = dismiss) { Text("稍后") }
            }
        }
    }
}

private val syncClock = DateTimeFormatter.ofPattern("HH:mm")

private fun syncTime(seconds: Long, now: Instant): String {
    val time = Instant.ofEpochSecond(seconds).atZone(campusZone)
    return if (time.toLocalDate() == now.atZone(campusZone).toLocalDate()) {
        "今天 ${time.format(syncClock)} · ${relativeSyncTime(seconds, now)}"
    } else instantLabel(seconds)
}

private fun relativeSyncTime(seconds: Long, now: Instant): String {
    val minutes = ((now.epochSecond - seconds).coerceAtLeast(0)) / 60
    return when {
        minutes == 0L -> "刚刚"
        minutes < 60 -> "$minutes 分钟前"
        minutes < 1440 -> "${minutes / 60} 小时前"
        else -> "${minutes / 1440} 天前"
    }
}
