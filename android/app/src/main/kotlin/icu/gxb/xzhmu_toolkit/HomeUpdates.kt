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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first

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
        if (changes.size > 3) TextButton(
            onClick = openAll,
            colors = if (tone.isTinted) ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)
            else ButtonDefaults.textButtonColors(),
        ) { Text("查看全部 ${changes.size} 项更新") }
    }
}

@Composable
private fun ChangeDetails(change: AcademicChange, model: ToolkitModel, showHeader: Boolean = true) {
    LaunchedEffect(change.id) {
        snapshotFlow { model.busy }.first { !it }
        model.update({ markChangesRead(listOf(change.id)) })
    }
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
    select: (AcademicChange) -> Unit, examSchedule: () -> Unit) {
    val attachments: @Composable (List<AcademicChange>) -> Unit = { changes ->
        changes.firstOrNull()?.let { first ->
            SheetNoticeBox(first.tone) {
                ChangeDetails(first, model)
            }
        }
        changes.drop(1).forEach { ChangeRow(it, inCardContainer = true) { select(it) } }
    }
    when (detail) {
        is HomeDetail.Course -> SessionDetails(detail.item.session, colorIndex = colors[detail.item.session.name] ?: 0,
            changeDetails = { attachments(detail.changes) }, close = close)
        is HomeDetail.Examination -> ExamDetails(detail.exam, close, { attachments(detail.changes) }, examSchedule)
        is HomeDetail.Update -> ToolkitBottomSheet(
            title = detail.change.title,
            dismiss = close,
            subtitle = detail.change.kind.label,
            headerBadge = { StatusPill(detail.change.action, detail.change.tone) },
        ) {
            SheetCard {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChangeDetails(detail.change, model, showHeader = false)
                }
            }
        }
        is HomeDetail.Updates -> ToolkitBottomSheet(
            title = "教务更新",
            dismiss = close,
            scrollable = false,
            headerBadge = { StatusPill("${detail.changes.size} 项", Meaning.Info) },
        ) {
            val withGpa = detail.changes.lastGradeInBatch()
            LazyColumn(Modifier.heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(detail.changes, key = { it.id }) { change ->
                    ChangeRow(change, change.id in withGpa, inCardContainer = true) { select(change) }
                }
            }
        }
    }
}
