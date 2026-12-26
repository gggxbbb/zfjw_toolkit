package icu.gxb.xzhmu_toolkit

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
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
    SyncIndicatorStatus.NeedsAuth -> "需登录"
    SyncIndicatorStatus.PartialOrFailed -> "同步异常"
    SyncIndicatorStatus.Offline -> "后台联网已跳过"
}

private val SyncIndicatorStatus.meaning get() = when (this) {
    SyncIndicatorStatus.NeedsAuth -> Meaning.Warning
    SyncIndicatorStatus.SyncingData -> Meaning.Info
    SyncIndicatorStatus.UpToDate -> Meaning.Success
    SyncIndicatorStatus.PartialOrFailed -> Meaning.Danger
    else -> Meaning.Neutral
}

@Composable
internal fun SyncStatusButton(model: ToolkitModel, show: () -> Unit) {
    val state = model.backgroundSync
    val status = state.status
    val finished = state.modules.count { it.status == SyncStep.Complete || it.status == SyncStep.Skipped }
    val count = state.modules.size
    val description = when (status) {
        SyncIndicatorStatus.Idle -> "查看教务数据同步"
        SyncIndicatorStatus.Offline -> "后台联网已跳过，查看同步详情"
        SyncIndicatorStatus.RefreshingSession -> "正在检查教务会话，查看同步详情"
        SyncIndicatorStatus.SyncingData -> "正在后台同步，已检查 $finished 项，共 $count 项，查看同步详情"
        SyncIndicatorStatus.NeedsAuth -> "数字徐医登录已过期，点击处理"
        else -> "${status.label}，查看同步详情"
    }
    IconButton(onClick = show, modifier = Modifier.semantics { contentDescription = description }) {
        when (status) {
            SyncIndicatorStatus.SyncingData, SyncIndicatorStatus.RefreshingSession, SyncIndicatorStatus.UpToDate ->
                SyncProgressIcon(complete = status == SyncIndicatorStatus.UpToDate)
            SyncIndicatorStatus.NeedsAuth, SyncIndicatorStatus.PartialOrFailed -> {
                val color = status.meaning.colors().accent
                BadgedBox(badge = { Badge(Modifier.testTag("教务同步异常角标"), containerColor = color) }) {
                    Icon(if (status == SyncIndicatorStatus.NeedsAuth) Icons.Rounded.Lock else Icons.Rounded.ErrorOutline,
                        contentDescription = null, tint = color)
                }
            }
            else -> Icon(Icons.Rounded.Sync, null)
        }
    }
}

@Composable
internal fun SyncProgressIcon(complete: Boolean) {
    val transition = updateTransition(complete, label = "同步结果")
    val progress by transition.animateFloat(
        transitionSpec = { if (targetState) spring(dampingRatio = 0.56f, stiffness = 320f) else snap() },
        label = "同步完成",
    ) { if (it) 1f else 0f }
    val rotation = if (!complete || !transition.currentState) {
        rememberInfiniteTransition(label = "同步中").animateFloat(
            0f, 360f, infiniteRepeatable(tween(950, easing = LinearEasing)), label = "进度环旋转",
        )
    } else null
    val start = remember(complete) { if (complete) rotation?.value ?: 0f else 0f }
    val loading = MaterialTheme.colorScheme.primary
    val success = Meaning.Success.colors().accent
    val path = remember { Path() }
    Canvas(Modifier.size(22.dp).then(if (complete) Modifier else Modifier.progressSemantics())) {
        val fraction = progress.coerceIn(0f, 1f)
        val angle = if (complete) (if (start > 180f) start - 360f else start) * (1f - fraction)
            else checkNotNull(rotation).value
        val radius = size.minDimension / 2 - 1.dp.toPx()
        // 两段圆弧的控制点逐渐移到对勾的两条直线上。
        fun point(arc: Float, check: Float) = center.x + radius * (arc + (check - arc) * progress)
        path.reset()
        path.moveTo(point(-1f, -0.8f), point(0f, 0f))
        path.cubicTo(point(-1f, -0.64f), point(0.77f, 0.16f), point(-0.17f, -0.46f), point(1.25f, 0.34f),
            point(0.5f, -0.28f), point(0.866f, 0.52f))
        path.cubicTo(point(1.167f, 0.09f), point(0.48f, 0.15f), point(1.167f, 0.46f), point(-0.48f, -0.22f),
            point(0.5f, 0.83f), point(-0.866f, -0.59f))
        rotate(angle) {
            drawPath(path, lerp(loading, success, fraction), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun SyncNotice(status: SyncIndicatorStatus, signIn: () -> Unit, showSync: () -> Unit, dismiss: () -> Unit) {
    val expired = status == SyncIndicatorStatus.NeedsAuth
    val colors = status.meaning.colors()
    Surface(shape = MaterialTheme.shapes.medium, color = colors.container, contentColor = colors.onContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (expired) "数字徐医登录已过期，离线数据仍可查看" else "部分教务数据同步失败",
                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = if (expired) signIn else showSync, enabled = !LocalBusy.current,
                contentPadding = PaddingValues(horizontal = 4.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = colors.onContainer)) {
                Text(if (expired) "去登录" else "查看")
            }
            IconButton(onClick = dismiss) { Icon(Icons.Rounded.Close, "关闭同步提示", Modifier.size(18.dp)) }
        }
    }
}

@Composable
internal fun SyncStatusView(model: ToolkitModel, fullScreen: Boolean, dismiss: () -> Unit, open: (Destination) -> Unit) {
    val state = model.backgroundSync
    val data = model.data
    var configuringTerm by rememberSaveable { mutableStateOf<String?>(null) }
    var history by rememberSaveable { mutableStateOf(false) }
    val pendingTerms = data?.pendingTimetables.orEmpty()
    val storedTimes = mapOf(
        CaptureKind.Grades to data?.gradeHistory?.firstOrNull()?.capturedAt,
        CaptureKind.Plan to data?.rawPlan?.savedAt,
        CaptureKind.Exams to data?.exams?.maxOfOrNull(ExamSchedule::checkedAt),
        CaptureKind.Timetable to data?.terms?.maxOfOrNull(TimetableTerm::checkedAt),
    )
    val checks = data?.lastModuleChecks.orEmpty()
    val last = (storedTimes.values + checks.values.map { it.checkedAt } + data?.syncPreferences?.lastSilentAt + state.lastSuccessAt)
        .filterNotNull().filter { it > 0 }.maxOrNull()
    val now = Instant.now()
    val busy = LocalBusy.current
    val actions: @Composable () -> Unit = {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            when (state.status) {
                SyncIndicatorStatus.NeedsAuth -> {
                    Button(onClick = { open(Destination.SyncLogin) }, enabled = !busy) { Text("去登录数字徐医") }
                }
                SyncIndicatorStatus.PartialOrFailed -> {
                    Button(onClick = { open(Destination.Sync) }, enabled = !busy) { Text("重试同步") }
                }
                SyncIndicatorStatus.SyncingData, SyncIndicatorStatus.RefreshingSession -> {
                    TextButton(onClick = {
                        model.cancelBackgroundSync()
                        model.message("后台同步已取消")
                    }) { Text("取消后台同步") }
                    if (!fullScreen) Button(onClick = { open(Destination.SyncProgress) }) { Text("切至前台查看") }
                }
                else -> {
                    TextButton(onClick = { open(Destination.Settings) }, enabled = !busy) { Text("自动同步设置") }
                    Button(onClick = { open(Destination.Sync) }, enabled = !busy) { Text("立即同步全部") }
                }
            }
        }
    }
    val details: @Composable () -> Unit = {
        SessionSummary(state, now)
        for (term in pendingTerms) {
            ToolkitCard(onClick = { configuringTerm = term.term }) {
                Text(term.label, style = MaterialTheme.typography.titleSmall)
                Text("设置开学日期")
            }
        }
        state.networkHint?.let { hint ->
            SheetNoticeBox(Meaning.Neutral) { Text(hint, style = MaterialTheme.typography.bodyMedium) }
        }
        val idle = !state.status.refreshing
        SheetCard {
            state.modules.forEachIndexed { index, module ->
                val saved = checks[module.kind]
                val historical = storedTimes[module.kind]
                val checked = listOfNotNull(module.checkedAt, saved?.checkedAt, historical).maxOrNull()
                val hasHistory = historical != null || (module.kind == CaptureKind.Plan && data?.rawPlan != null)
                val restored = state.status != SyncIndicatorStatus.SyncingData && module.status == SyncStep.Pending && hasHistory
                val summary = when {
                    module.status == SyncStep.Skipped -> module.status.text
                    idle && saved != null && module.status == SyncStep.Complete && saved.checkedAt == module.checkedAt -> saved.summary
                    module.summary.isNotBlank() -> module.summary
                    idle && saved != null -> saved.summary
                    restored -> "已同步"
                    else -> module.status.text
                }
                if (index > 0) {
                    HorizontalDivider(Modifier.padding(horizontal = 14.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
                Surface(
                    onClick = { open(module.kind.destination) },
                    enabled = idle && !busy,
                    color = Color.Transparent,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            IconLine(module.kind.icon, module.kind.label)
                            checked?.let {
                                Text(syncTime(it, now), style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        StatusPill(summary, module.status.meaning)
                    }
                }
            }
        }
        TextButton(onClick = { history = true }, modifier = Modifier.fillMaxWidth()) { Text("查看历史更新记录") }
        if (state.issues.isNotEmpty()) {
            SheetNoticeBox(Meaning.Danger) {
                state.issues.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
    val lastSync = last?.let { syncTime(it, now) } ?: "尚未同步"
    if (fullScreen) {
        ToolkitScreen("同步进度", dismiss) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f)) {
                    Content(PaddingValues()) {
                        item {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                                StatusPill(state.status.label, state.status.meaning)
                                Text(lastSync, Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { details() } }
                    }
                }
                Column(Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    actions()
                }
            }
        }
    } else if (!history) {
        ToolkitBottomSheet("教务数据同步", dismiss, subtitle = lastSync,
            headerBadge = { StatusPill(state.status.label, state.status.meaning) },
            footer = { actions() }) { details() }
    }
    if (history) {
        HistoryUpdatesSheet(model, { history = false }) {
            history = false
            if (fullScreen) dismiss()
            open(it)
        }
    }
    pendingTerms.firstOrNull { it.term == configuringTerm }?.let { term ->
        val lastCourseWeek = term.sessions.lastWeek()
        TermSettingsDialog(null, lastCourseWeek, lastCourseWeek, { configuringTerm = null }, term.term) { date, weeks ->
            model.update({ configurePendingTerm(term.term, date, weeks) }) { configuringTerm = null }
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
    val (portal, academic) = state.sessions
    val (text, meaning) = when {
        portal == SessionHealth.Expired -> "数字徐医登录已过期，离线数据仍可查看" to Meaning.Warning
        portal == SessionHealth.NotSignedIn -> "尚未登录数字徐医，可开始首次同步" to Meaning.Neutral
        academic == SessionHealth.Valid -> "教学管理平台会话有效" to Meaning.Success
        portal == SessionHealth.Valid -> "数字徐医已登录，教务连接失败" to Meaning.Warning
        academic == SessionHealth.Expired -> "教学管理平台会话已失效" to Meaning.Warning
        else -> "尚未确认教务会话状态" to Meaning.Neutral
    }
    val checked = state.sessionCheckedAt?.takeIf { academic == SessionHealth.Valid }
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
