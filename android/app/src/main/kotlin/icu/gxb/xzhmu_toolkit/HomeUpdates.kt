package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal sealed interface HomeDetail {
    data class Course(val item: CampusClass, val changes: List<AcademicChange>) : HomeDetail
    data class Examination(val exam: Exam, val changes: List<AcademicChange>) : HomeDetail
    data class Update(val change: AcademicChange) : HomeDetail
    data class Updates(val changes: List<AcademicChange>) : HomeDetail
}

private val AcademicChange.tone get() = when (action) {
    "取消" -> Meaning.Danger
    "新增" -> Meaning.Success
    else -> Meaning.Warning
}

@Composable
internal fun AttachedChangeSummary(changes: List<AcademicChange>) {
    val change = changes.firstOrNull() ?: return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        StatusPill(change.action, change.tone)
        change.details.firstOrNull()?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun ChangeRow(
    change: AcademicChange,
    showGpa: Boolean = false,
    onTintedSurface: Boolean = false,
    inCardContainer: Boolean = false,
    showHistory: Boolean = false,
    open: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val content = LocalContentColor.current
    val container = when {
        onTintedSurface -> content.copy(alpha = 0.09f)
        inCardContainer -> LocalCardContainer.current
        isSystemInDarkTheme() -> scheme.surfaceContainer
        else -> scheme.surfaceContainerLow
    }
    Surface(
        onClick = open,
        color = container,
        shape = MaterialTheme.shapes.small,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (showHistory) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                    if (change.isRead) StatusPill("已读", Meaning.Neutral) else StatusPill("未读", Meaning.Info)
                    Text("${change.kind.label} · ${instantLabel(change.capturedAt)}", Modifier.align(Alignment.CenterVertically),
                        style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(change.action, change.tone)
                Text(change.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            val preview = change.details.firstOrNull { change.kind != CaptureKind.Grades || "GPA" !in it }
            if (preview != null) Text(preview, style = MaterialTheme.typography.bodyMedium)
            if (showGpa) {
                change.details.filter { "GPA" in it }.forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall,
                        color = if (onTintedSurface) content.copy(alpha = 0.8f) else scheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun List<AcademicChange>.lastGradeInBatch() = filter { it.kind == CaptureKind.Grades }
    .associateBy { it.capturedAt to it.details.filter { line -> "GPA" in line } }.values.map { it.id }.toSet()

@Composable
internal fun HomeUpdates(
    changes: List<AcademicChange>,
    focused: Boolean = false,
    select: (AcademicChange) -> Unit,
    openAll: () -> Unit,
    acknowledge: () -> Unit,
) {
    val tone = if (focused) HomeCardTone.Focus else HomeCardTone.Standard
    HomeCardSurface(tone) {
        HomeSummaryCardHeader(
            Icons.Rounded.Sync,
            "教务更新",
            onTintedSurface = tone.isTinted,
            badge = { StatusPill("${changes.size} 项", Meaning.Info, onTintedSurface = tone.isTinted) },
        )
        val previews = changes.take(3)
        val withGpa = previews.lastGradeInBatch()
        previews.forEach { ChangeRow(it, it.id in withGpa, onTintedSurface = tone.isTinted) { select(it) } }
        val actionColors = if (tone.isTinted) ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)
        else ButtonDefaults.textButtonColors()
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            if (changes.size > 3) TextButton(onClick = openAll, colors = actionColors) {
                Text("查看全部 ${changes.size} 项更新")
            }
            TextButton(onClick = acknowledge, enabled = !LocalBusy.current, colors = actionColors) { Text("我知道了") }
        }
    }
}

@Composable
private fun ChangeDetails(change: AcademicChange, showHeader: Boolean = true) {
    if (showHeader) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
            StatusPill(change.action, change.tone)
            Text(change.kind.label, style = MaterialTheme.typography.labelLarge)
        }
    }
    change.details.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
internal fun HomeDetailSheet(detail: HomeDetail, colors: Map<String, Int>, model: ToolkitModel, close: () -> Unit,
    select: (AcademicChange) -> Unit, open: (Destination) -> Unit) {
    val attachments: @Composable (List<AcademicChange>) -> Unit = { changes ->
        changes.firstOrNull()?.let { first ->
            SheetNoticeBox(first.tone) {
                ChangeDetails(first)
                ChangeActions(first, model, close, open)
            }
        }
        changes.drop(1).forEach { ChangeRow(it, inCardContainer = true) { select(it) } }
    }
    when (detail) {
        is HomeDetail.Course -> SessionDetails(detail.item.session, colorIndex = colors[detail.item.session.name] ?: 0,
            changeDetails = { attachments(detail.changes) }, close = close)
        is HomeDetail.Examination -> ExamDetails(detail.exam, close, { attachments(detail.changes) }) { open(Destination.Exams) }
        is HomeDetail.Update -> UpdateDetailSheet(detail.change, model, close, open)
        is HomeDetail.Updates -> ToolkitBottomSheet(
            title = "教务更新",
            dismiss = close,
            scrollable = false,
            headerBadge = { StatusPill("${detail.changes.size} 项", Meaning.Info) },
            footer = {
                Button(onClick = { model.update({ markChangesRead(detail.changes.map(AcademicChange::id)) }, close) },
                    enabled = !LocalBusy.current, modifier = Modifier.fillMaxWidth()) { Text("全部标为已读") }
            },
        ) {
            val withGpa = detail.changes.lastGradeInBatch()
            LazyColumn(Modifier.heightIn(max = 520.dp).testTag("全部教务更新"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(detail.changes, key = { it.id }) { change ->
                    ChangeRow(change, change.id in withGpa, inCardContainer = true) { select(change) }
                }
            }
        }
    }
}

@Composable
private fun ChangeActions(change: AcademicChange, model: ToolkitModel, close: () -> Unit, open: (Destination) -> Unit) {
    val busy = LocalBusy.current
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        if (!change.isRead) {
            TextButton(onClick = { model.update({ markChangesRead(listOf(change.id)) }, close) }, enabled = !busy) {
                Text("标为已读")
            }
        }
        Button(onClick = {
            val destination = when (change.kind) {
                CaptureKind.Timetable -> {
                    if (model.data?.terms?.any { it.id == change.term } == true) {
                        val week = change.afterSession?.week ?: change.beforeSession?.week ?: model.selectedWeek
                        model.selectTimetableWeek(change.term, week)
                    } else {
                        model.selectTimetableWeek(model.selectedTerm, model.selectedWeek)
                    }
                    Destination.Timetable
                }
                CaptureKind.Exams -> Destination.Exams
                CaptureKind.Grades, CaptureKind.Plan -> Destination.Grades
            }
            open(destination)
        }, enabled = !busy) { Text("前往查看") }
    }
}

@Composable
private fun UpdateDetailSheet(change: AcademicChange, model: ToolkitModel, close: () -> Unit, open: (Destination) -> Unit) {
    ToolkitBottomSheet(
        title = change.title,
        dismiss = close,
        subtitle = "${change.kind.label} · ${instantLabel(change.capturedAt)}",
        headerBadge = { StatusPill(change.action, change.tone) },
        footer = { ChangeActions(change, model, close, open) },
    ) {
        SheetCard {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChangeDetails(change, showHeader = false)
            }
        }
    }
}

@Composable
internal fun HistoryUpdatesSheet(model: ToolkitModel, dismiss: () -> Unit, open: (Destination) -> Unit) {
    var filter by rememberSaveable { mutableStateOf<CaptureKind?>(null) }
    var selected by remember { mutableStateOf<AcademicChange?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val result = produceState<Result<List<AcademicChange>>?>(null, model.data?.unreadChanges, retry) {
        value = try {
            val records = model.store.recentChanges()
            Result.success(withContext(Dispatchers.Default) { records.map(StoredChange::toChange) })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }.value
    val list = rememberLazyListState()
    selected?.let { change ->
        UpdateDetailSheet(change, model, { selected = null }, open)
        return
    }
    ToolkitBottomSheet("历史更新记录", dismiss, scrollable = false, subtitle = "最近 100 条教务更新") {
        FlowRow(Modifier.fillMaxWidth().testTag("历史更新筛选"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (kind in listOf(null, CaptureKind.Timetable, CaptureKind.Exams, CaptureKind.Grades, CaptureKind.Plan)) {
                FilterChip(selected = filter == kind, onClick = {
                    filter = kind
                    list.requestScrollToItem(0)
                }, label = { Text(kind?.label ?: "全部") })
            }
        }
        when {
            result == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            result.isFailure -> SheetNoticeBox(Meaning.Danger) {
                Text(result.exceptionOrNull()?.message ?: "历史更新记录加载失败")
                TextButton(onClick = { retry++ }) { Text("重试") }
            }
            else -> {
                val matches = result.getOrThrow().filter { filter == null || it.kind == filter }
                if (matches.isEmpty()) Text("暂无${filter?.label.orEmpty()}更新")
                LazyColumn(Modifier.heightIn(max = 520.dp).testTag("历史教务更新"), state = list,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(matches, key = { it.id }) { change ->
                        ChangeRow(change, inCardContainer = true, showHistory = true) { selected = change }
                    }
                }
            }
        }
    }
}
