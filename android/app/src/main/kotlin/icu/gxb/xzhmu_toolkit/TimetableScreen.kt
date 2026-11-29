@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package icu.gxb.xzhmu_toolkit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters

@Composable
internal fun TimetableScreen(
    data: ToolkitData,
    model: ToolkitModel,
    open: (Destination) -> Unit,
    back: (() -> Unit)? = null,
    switchSchedule: @Composable () -> Unit = {},
) {
    val term = data.terms.firstOrNull { it.id == model.selectedTerm } ?: data.terms.firstOrNull()
    var chooseTerm by rememberSaveable { mutableStateOf(false) }
    var chooseWeek by rememberSaveable { mutableStateOf(false) }
    var editTerm by rememberSaveable { mutableStateOf(false) }
    var history by rememberSaveable { mutableStateOf(false) }
    var viewed by rememberSaveable { mutableStateOf<String?>(null) }
    var compared by rememberSaveable { mutableStateOf<String?>(null) }
    var chooseComparison by rememberSaveable { mutableStateOf(false) }
    var session by remember { mutableStateOf<ClassSession?>(null) }
    var retry by remember { mutableStateOf(0) }
    val today = LocalDate.now(campusZone)
    val week = term?.let { (model.selectedWeek ?: it.weekAt(today)).coerceIn(1, it.weeks) } ?: 1
    val versions by produceState<Result<List<TimetableVersion>>?>(null, term, history, retry) {
        value = null
        if (term == null) return@produceState
        value = try {
            Result.success(if (history) model.store.timetableHistory(term.id) else listOfNotNull(model.store.latestTimetable(term.id)))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
    val list = versions?.getOrNull().orEmpty()
    val current = list.firstOrNull()
    val selected = list.firstOrNull { it.id == viewed }
    val comparison = list.firstOrNull { it.id == compared }
    val closeHistory: () -> Unit = {
        when {
            compared != null -> compared = null
            viewed != null -> viewed = null
            else -> history = false
        }
    }
    BackHandler(history, onBack = closeHistory)
    Screen(
        title = when {
            comparison != null -> "比较课表"
            selected != null -> "课表快照"
            history -> "历史快照"
            else -> "课表"
        },
        back = if (history) closeHistory else back,
    ) { padding ->
        val loadError = versions?.exceptionOrNull()?.message
        if (term != null && (versions == null || loadError != null)) {
            LoadState(padding, loadError) { retry++ }
        } else {
            Content(padding) {
                if (!history) item { switchSchedule() }
                when {
                    term == null -> item {
                        EmptyContent("暂无课表", "同步教务课表后，可按周离线查看课程安排。") {
                            Button(onClick = { open(Destination.CaptureTimetable) }) { Text("同步课表") }
                        }
                    }
                    comparison != null && selected != null -> {
                        val ordered = listOf(selected, comparison).sortedByDescending { list.indexOf(it) }
                        item { Text("${instantLabel(ordered[0].capturedAt)} → ${instantLabel(ordered[1].capturedAt)}") }
                        changeItems(diffTimetable(ordered[0].sessions, ordered[1].sessions))
                    }
                    selected != null -> {
                        item {
                            Section(instantLabel(selected.capturedAt)) {
                                Text("${selected.sessions.size} 次课")
                                if (list.size > 1) FilledTonalButton(onClick = { chooseComparison = true }) { Text("与另一快照比较") }
                            }
                        }
                        for ((number, sessions) in selected.sessions.groupBy(ClassSession::week).toSortedMap()) {
                            item { Heading("第 $number 周") }
                            items(sessions.size) { index -> SessionListItem(sessions[index]) { session = sessions[index] } }
                        }
                    }
                    history -> {
                        item { Heading(term.label) }
                        if (list.isEmpty()) item { Text("暂无课表快照") }
                        items(list.size) { index ->
                            val version = list[index]
                            Surface(onClick = { viewed = version.id }) {
                                ListItem(headlineContent = { Text(instantLabel(version.capturedAt)) },
                                    supportingContent = { Text("${version.sessions.size} 次课" + if (index == 0) " · 当前课表" else "") })
                            }
                        }
                    }
                    else -> {
                        val sessions = current?.sessions.orEmpty().filter { it.week == week }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Heading(term.label)
                                Metric("最近检查", instantLabel(term.checkedAt))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { open(Destination.CaptureTimetable) }) { Text("同步课表") }
                                    FilledTonalButton(onClick = { chooseTerm = true }, enabled = data.terms.size > 1) { Text("切换学期") }
                                    TextButton(onClick = { editTerm = true }) { Text("学期设置") }
                                    TextButton(onClick = { history = true }) { Text("历史快照") }
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { model.selectedWeek = week - 1 }, enabled = week > 1) { Text("上一周") }
                                    FilledTonalButton(onClick = { chooseWeek = true }) { Text("第 $week 周") }
                                    TextButton(onClick = { model.selectedWeek = week + 1 }, enabled = week < term.weeks) { Text("下一周") }
                                    TextButton(onClick = { model.selectedWeek = null }, enabled = model.selectedWeek != null) { Text("回到本周") }
                                }
                            }
                        }
                        if (sessions.isEmpty()) item { Text("本周暂无课程") }
                        item { WeekGrid(term, week, today, sessions) { session = it } }
                    }
                }
            }
        }
    }
    if (chooseTerm) {
        PickerDialog("切换学期", data.terms, TimetableTerm::label, { chooseTerm = false }) {
            model.selectedTerm = it.id
            model.selectedWeek = null
            chooseTerm = false
        }
    }
    if (chooseWeek && term != null) {
        PickerDialog("选择教学周", (1..term.weeks).toList(), { "第 $it 周" }, { chooseWeek = false }) {
            model.selectedWeek = it
            chooseWeek = false
        }
    }
    if (chooseComparison && selected != null) {
        PickerDialog("与另一快照比较", list.filterNot { it.id == selected.id }, { instantLabel(it.capturedAt) },
            { chooseComparison = false }) {
            compared = it.id
            chooseComparison = false
        }
    }
    if (editTerm && term != null) {
        TermSettingsDialog(term.monday, term.weeks, current?.sessions.orEmpty().lastWeek(), { editTerm = false }) { monday, weeks ->
            model.update({ saveTermSettings(term.id, monday, weeks) }) { editTerm = false }
        }
    }
    session?.let { SessionDetails(it) { session = null } }
}

private data class PlacedSession(val session: ClassSession, val lane: Int, val count: Int)

private fun overlapLayout(sessions: List<ClassSession>): List<PlacedSession> {
    val groups = mutableListOf<MutableList<ClassSession>>()
    var clusterEnd = 0
    for (session in sessions.sortedWith(sessionOrder)) {
        if (groups.isEmpty() || session.start > clusterEnd) {
            groups += mutableListOf<ClassSession>()
            clusterEnd = 0
        }
        groups.last().add(session)
        clusterEnd = maxOf(clusterEnd, session.end)
    }
    return groups.flatMap { group ->
        val ends = mutableListOf<Int>()
        val placed = group.map { session ->
            val existing = ends.indexOfFirst { it < session.start }
            val lane = if (existing < 0) ends.size.also { ends.add(session.end) }
                else existing.also { ends[it] = session.end }
            session to lane
        }
        placed.map { (session, lane) -> PlacedSession(session, lane, ends.size) }
    }
}

@Composable
private fun WeekGrid(term: TimetableTerm, week: Int, today: LocalDate, sessions: List<ClassSession>, open: (ClassSession) -> Unit) {
    val count = maxOf(13, sessions.maxOfOrNull(ClassSession::end) ?: 0)
    val rowHeight = 56.dp
    val days = remember(sessions) { (1..7).map { day -> overlapLayout(sessions.filter { it.day == day }) } }
    val minWidth = (days.flatten().maxOfOrNull { it.count } ?: 1).coerceAtLeast(2) * 48
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val dayWidth = maxOf(((maxWidth - 40.dp) / 7), minWidth.dp)
        Row {
            Column(Modifier.width(40.dp)) {
                Box(Modifier.height(48.dp), contentAlignment = Alignment.CenterStart) { Text("节次", style = MaterialTheme.typography.labelSmall) }
                repeat(count) { index ->
                    Box(Modifier.height(rowHeight), contentAlignment = Alignment.TopStart) {
                        Text("${index + 1}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                for ((day, placements) in days.withIndex()) {
                    val date = term.dateFor(week, day + 1)
                    Column(Modifier.width(dayWidth)) {
                        Surface(
                            color = if (date == today) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.height(48.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center) {
                                Text(weekdays[day], style = MaterialTheme.typography.labelLarge)
                                Text("${date.monthValue}/${date.dayOfMonth}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Box(Modifier.height(rowHeight * count).fillMaxWidth()) {
                            Column { repeat(count) { Box(Modifier.height(rowHeight)) { HorizontalDivider() } } }
                            VerticalDivider()
                            for ((session, lane, lanes) in placements) {
                                val width = dayWidth / lanes
                                Surface(
                                    onClick = { open(session) },
                                    modifier = Modifier.offset(x = width * lane, y = rowHeight * (session.start - 1))
                                        .width(width).height(rowHeight * (session.end - session.start + 1)).padding(2.dp)
                                        .semantics { contentDescription = "${session.name} ${session.whenText}" },
                                    color = when {
                                        lanes > 1 -> MaterialTheme.colorScheme.errorContainer
                                        session.adjusted -> MaterialTheme.colorScheme.tertiaryContainer
                                        else -> MaterialTheme.colorScheme.secondaryContainer
                                    },
                                    shape = MaterialTheme.shapes.small,
                                ) {
                                    Column(Modifier.padding(5.dp)) {
                                        Text(session.name, style = MaterialTheme.typography.labelMedium, maxLines = 2,
                                            overflow = TextOverflow.Ellipsis)
                                        if (lanes > 1) Text("时间冲突", style = MaterialTheme.typography.labelSmall)
                                        else if (session.end > session.start && session.location.isNotBlank()) {
                                            Text(session.location, style = MaterialTheme.typography.labelSmall, maxLines = 2,
                                                overflow = TextOverflow.Ellipsis)
                                        }
                                        if (session.adjusted && session.end > session.start) {
                                            Text("调课", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionListItem(session: ClassSession, open: () -> Unit) {
    Surface(onClick = open, shape = MaterialTheme.shapes.medium) {
        ListItem(headlineContent = { Text(session.name) },
            supportingContent = { Text(listOf(session.whenText, session.location).filter(String::isNotBlank).joinToString(" · ")) })
    }
}

@Composable
internal fun SessionDetails(session: ClassSession, close: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(session.name) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${session.whenText} · ${session.timeText}")
            if (session.location.isNotBlank()) Metric("地点", session.location)
            if (session.teacher.isNotBlank()) Metric("教师", session.teacher)
            if (session.group.isNotBlank()) Metric("教学班", session.group)
            session.teachingType?.let { Metric("教学类型", it.label) }
            if (session.adjusted) Text("教务系统标记为调课", color = MaterialTheme.colorScheme.tertiary)
            if (session.rawTime.isNotBlank()) Metric("原始安排", session.rawTime)
        }
    }, confirmButton = { TextButton(onClick = close) { Text("关闭") } })
}

internal fun androidx.compose.foundation.lazy.LazyListScope.changeItems(changes: List<SessionChange>) {
    if (changes.isEmpty()) item { Text("课表无变化") }
    for ((kind, rows) in changes.groupBy(SessionChange::action)) {
        item { Heading("$kind · ${rows.size} 次课") }
        items(rows.size) { index ->
            val change = rows[index]
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = when (kind) {
                    "取消" -> MaterialTheme.colorScheme.errorContainer
                    "调整" -> MaterialTheme.colorScheme.tertiaryContainer
                    else -> MaterialTheme.colorScheme.secondaryContainer
                },
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(change.course.name, style = MaterialTheme.typography.titleMedium)
                    change.details.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

private fun utcMillis(date: LocalDate) = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun dateFromPicker(millis: Long) = Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC).toLocalDate()

@Composable
internal fun TermSettingsDialog(
    initial: LocalDate?,
    count: Int,
    minimum: Int,
    close: () -> Unit,
    save: (LocalDate, Int) -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(count.toString()) }
    var date by rememberSaveable { mutableStateOf(initial?.toString()) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    EditDialog("学期设置", close, error, confirm = "确认", onSave = {
        val monday = date?.let(LocalDate::parse)
        val weeks = value.toIntOrNull()
        if (monday == null) error = "请选择第一周的周一"
        else if (weeks == null || weeks !in minimum..60) error = "总周数须为 $minimum–60"
        else save(monday, weeks)
    }) {
        FilledTonalButton(onClick = { calendar = true }) { Text(date ?: "选择第一周的周一") }
        InputField("学期总周数", value, { value = it }, KeyboardType.Number)
    }
    if (calendar) {
        val default = LocalDate.now(campusZone).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date?.let { utcMillis(LocalDate.parse(it)) },
            initialDisplayedMonthMillis = utcMillis(date?.let(LocalDate::parse) ?: default),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = dateFromPicker(utcTimeMillis).dayOfWeek == DayOfWeek.MONDAY
            },
        )
        DatePickerDialog(
            onDismissRequest = { calendar = false },
            dismissButton = { TextButton(onClick = { calendar = false }) { Text("取消") } },
            confirmButton = {
                TextButton(enabled = state.selectedDateMillis != null, onClick = {
                    date = state.selectedDateMillis?.let { dateFromPicker(it).toString() }
                    calendar = false
                }) { Text("选择日期") }
            },
        ) { DatePicker(state) }
    }
}
