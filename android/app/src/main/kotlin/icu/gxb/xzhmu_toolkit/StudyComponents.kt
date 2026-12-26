package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException

@Composable
internal fun StudyAction(label: String, icon: ImageVector, modifier: Modifier = Modifier, click: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = click, modifier = modifier, shape = MaterialTheme.shapes.medium,
        color = scheme.secondaryContainer, contentColor = scheme.onSecondaryContainer) {
        Column(Modifier.fillMaxSize().padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
            Icon(icon, null, Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun AcademicActions(open: (Destination) -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StudyAction("学分核对", Icons.Rounded.FactCheck, Modifier.weight(1f)) { open(Destination.CreditAudit) }
        StudyAction("待出分", Icons.Rounded.PendingActions, Modifier.weight(1f)) { open(Destination.AwaitedGrades) }
        StudyAction("成绩反推", Icons.Rounded.Calculate, Modifier.weight(1f)) { open(Destination.FinalScore) }
    }
}

@Composable
internal fun SecondaryText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun StudyTermPicker(terms: Map<String, String>, selected: String, select: (String) -> Unit) {
    var pick by rememberSaveable { mutableStateOf(false) }
    if (terms.size > 1) {
        FilledTonalButton({ pick = true }, Modifier.fillMaxWidth()) {
            Text(terms.getValue(selected), Modifier.weight(1f))
            Icon(Icons.Rounded.KeyboardArrowDown, "选择学期")
        }
    } else Heading(terms.getValue(selected))
    if (pick) ToolkitPickerSheet("选择学期", terms.keys.toList(), { terms.getValue(it) },
        { pick = false }, current = selected) {
        select(it)
        pick = false
    }
}

@Composable
internal fun WithSchedule(
    term: TimetableTerm?, model: ToolkitModel, content: @Composable (TimetableVersion?) -> Unit,
) {
    if (term == null) {
        content(null)
        return
    }
    var retry by remember { mutableIntStateOf(0) }
    val result by key(term) {
        produceState<Result<TimetableVersion?>?>(null, retry) {
            value = try {
                Result.success(model.store.latestTimetable(term.id))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }
    }
    val loaded = result
    if (loaded == null || loaded.isFailure) {
        LoadState(PaddingValues(), loaded?.exceptionOrNull()?.message ?: if (loaded == null) null else "读取课表失败") { retry++ }
    } else content(loaded.getOrNull())
}
