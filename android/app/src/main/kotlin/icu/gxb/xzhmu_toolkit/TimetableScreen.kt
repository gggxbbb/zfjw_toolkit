@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package icu.gxb.xzhmu_toolkit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters

@Composable
internal fun TimetableScreen(
    data: ToolkitData,
    model: ToolkitModel,
    open: (Destination) -> Unit,
    showSync: () -> Unit,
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
    var forcedDays by rememberSaveable { mutableStateOf<Int?>(null) }
    var menu by remember { mutableStateOf(false) }
    var session by remember { mutableStateOf<ClassSession?>(null) }
    var conflict by remember { mutableStateOf(emptyList<ClassSession>()) }
    var retry by remember { mutableIntStateOf(0) }
    val now by produceState(LocalDateTime.now(campusZone)) {
        while (true) {
            delay(15_000)
            value = LocalDateTime.now(campusZone)
        }
    }
    val today = now.toLocalDate()
    val actualWeek = term?.weekAt(today)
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
    val sessionsByWeek = remember(current) { current?.sessions.orEmpty().groupBy(ClassSession::week) }
    val days = forcedDays ?: if (sessionsByWeek[week].orEmpty().any { it.day > 5 }) 7 else 5
    val closeHistory: () -> Unit = {
        when {
            compared != null -> compared = null
            viewed != null -> viewed = null
            else -> history = false
        }
    }
    BackHandler(history, onBack = closeHistory)
    ToolkitScreen(
        title = when {
            comparison != null -> "课表差异"
            selected != null -> "课表快照"
            history -> "历史快照"
            else -> term?.label ?: "课表"
        },
        titleOverflow = TextOverflow.MiddleEllipsis,
        back = if (history) closeHistory else back,
        actions = {
            if (!history && term == null) SyncStatusButton(model, compact = true, show = showSync)
            if (!history && term != null) {
                IconButton(onClick = { forcedDays = if (days == 5) 7 else 5 }) {
                    Icon(Icons.Rounded.CalendarViewWeek, "当前 $days 天视图，切换为 ${if (days == 5) 7 else 5} 天视图")
                }
                SyncStatusButton(model, compact = true, show = showSync)
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "更多课表操作") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("切换学期") }, onClick = { menu = false; chooseTerm = true })
                        DropdownMenuItem(text = { Text("学期设置") }, onClick = { menu = false; editTerm = true })
                        DropdownMenuItem(text = { Text("历史快照") }, onClick = { menu = false; history = true })
                        if (forcedDays != null) DropdownMenuItem(
                            text = { Text("按本周课次选择列数") }, onClick = { menu = false; forcedDays = null },
                        )
                    }
                }
            }
        },
    ) { padding ->
        val loadError = versions?.exceptionOrNull()?.message
        if (term != null && (versions == null || loadError != null)) {
            LoadState(padding, loadError) { retry++ }
        } else {
            Content(padding, maxWidth = 1120.dp) {
                if (!history) item { switchSchedule() }
                when {
                    term == null -> item {
                        EmptyStateCard("暂无课表", "同步后可离线查看每周课次。", Icons.Rounded.CalendarViewWeek) {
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
                            ToolkitCard {
                                SnapshotCaption(selected, selected.id == current?.id)
                                if (list.size > 1) FilledTonalButton(onClick = { chooseComparison = true }) { Text("与另一快照比较") }
                            }
                        }
                        for ((number, sessions) in selected.sessions.groupBy(ClassSession::week).toSortedMap()) {
                            item { Heading("第 $number 周") }
                            items(sessions.size) { index -> SessionChoice(sessions[index]) { session = sessions[index] } }
                        }
                    }
                    history -> {
                        item { Heading(term.label) }
                        if (list.isEmpty()) item { Text("暂无课表快照") }
                        items(list.size, key = { list[it].id }) { index ->
                            val version = list[index]
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(9.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                                ToolkitCard(Modifier.weight(1f), onClick = { viewed = version.id }) {
                                    SnapshotCaption(version, index == 0)
                                    if (index == 0 && list.size > 1) TextButton(onClick = {
                                        viewed = version.id
                                        compared = list[1].id
                                    }) { Text("对比上一份快照") }
                                }
                            }
                        }
                    }
                    else -> {
                        item {
                            WeekControl(
                                term.weeks, week, actualWeek, onChoose = { chooseWeek = true },
                                onPrevious = { model.selectedWeek = week - 1 }, onNext = { model.selectedWeek = week + 1 },
                                onReset = { model.selectedWeek = null },
                            )
                        }
                        item {
                            key(term.id) {
                                WeekPager(term, week, now, sessionsByWeek, forcedDays, { model.selectedWeek = it }) { choices ->
                                    if (choices.size == 1) session = choices.single() else conflict = choices
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (chooseTerm) {
        ToolkitPickerSheet("切换学期", data.terms, TimetableTerm::label, { chooseTerm = false }, current = term) {
            model.selectedTerm = it.id
            model.selectedWeek = null
            chooseTerm = false
        }
    }
    if (chooseWeek && term != null) {
        ToolkitBottomSheet("选择教学周", { chooseWeek = false }) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (choice in 1..term.weeks) {
                    FilterChip(
                        selected = choice == week, label = { Text("第 $choice 周") },
                        onClick = { model.selectedWeek = choice; chooseWeek = false },
                        modifier = Modifier.semantics {
                            contentDescription = "第 $choice 周" + if (choice == actualWeek) "，本周" else ""
                        },
                    )
                }
            }
        }
    }
    if (chooseComparison && selected != null) {
        ToolkitPickerSheet("与另一课表快照比较", list.filterNot { it.id == selected.id }, { instantLabel(it.capturedAt) },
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
    if (conflict.isNotEmpty()) {
        ToolkitBottomSheet("时间冲突课次", { conflict = emptyList() }) {
            for (choice in conflict) SessionChoice(choice) {
                conflict = emptyList()
                session = choice
            }
        }
    }
    session?.let { SessionDetails(it) { session = null } }
}

@Composable
private fun WeekControl(
    weeks: Int, week: Int, actualWeek: Int?, onChoose: () -> Unit,
    onPrevious: () -> Unit, onNext: () -> Unit, onReset: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(onClick = onChoose) {
            Text("第 $week 周")
            Icon(Icons.Rounded.KeyboardArrowDown, "选择教学周", Modifier.size(18.dp))
        }
        Box(Modifier.weight(1f).padding(start = 8.dp), contentAlignment = Alignment.CenterStart) {
            if (week == actualWeek) StatusPill("本周", Meaning.Info)
            else if (actualWeek in 1..weeks) TextButton(onClick = onReset, contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)) {
                Text("回本周", style = MaterialTheme.typography.labelMedium)
            }
        }
        IconButton(onClick = onPrevious, enabled = week > 1) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "上一周") }
        IconButton(onClick = onNext, enabled = week < weeks) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "下一周") }
    }
}

@Composable
private fun WeekPager(
    term: TimetableTerm, week: Int, now: LocalDateTime, sessions: Map<Int, List<ClassSession>>, forcedDays: Int?,
    select: (Int) -> Unit, open: (List<ClassSession>) -> Unit,
) {
    val pager = rememberPagerState(initialPage = week - 1) { term.weeks }
    val requested by rememberUpdatedState(week)
    val onSelect by rememberUpdatedState(select)
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(week) {
        if (pager.settledPage != week - 1) pager.animateScrollToPage(week - 1)
    }
    LaunchedEffect(pager, haptic) {
        snapshotFlow { pager.settledPage }.drop(1).collect { index ->
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            if (requested != index + 1) onSelect(index + 1)
        }
    }
    HorizontalPager(pager, modifier = Modifier.fillMaxWidth().testTag("周课表")) { index ->
        val classes = sessions[index + 1].orEmpty()
        val days = forcedDays ?: if (classes.any { it.day > 5 }) 7 else 5
        Column(Modifier.testTag("第 ${index + 1} 周课表")) {
            if (classes.isEmpty()) Text("本周暂无课次", Modifier.padding(bottom = 8.dp))
            WeekGrid(term, index + 1, now, days, classes, open)
        }
    }
}

private data class PlacedSession(val session: ClassSession, val lane: Int)
private data class Overlap(val placements: List<PlacedSession>, val lanes: Int)

private fun overlapLayout(sessions: List<ClassSession>): List<Overlap> {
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
    return groups.map { group ->
        val ends = mutableListOf<Int>()
        val placed = group.map { session ->
            val existing = ends.indexOfFirst { it < session.start }
            val lane = if (existing < 0) ends.size.also { ends.add(session.end) }
            else existing.also { ends[it] = session.end }
            PlacedSession(session, lane)
        }
        Overlap(placed, ends.size)
    }
}

private val periodHeight = 58.dp
private val breakHeight = 14.dp
private val headerHeight = 48.dp
private fun periodTop(period: Int) = periodHeight * (period - 1) + breakHeight * ((period - 1) / 5).coerceAtMost(2)

@Composable
private fun WeekGrid(
    term: TimetableTerm, week: Int, now: LocalDateTime, days: Int, sessions: List<ClassSession>,
    open: (List<ClassSession>) -> Unit,
) {
    val count = maxOf(13, sessions.maxOfOrNull(ClassSession::end) ?: 0)
    val overlaps = remember(sessions, days) { (1..days).map { day -> overlapLayout(sessions.filter { it.day == day }) } }
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val trackWidth = 38.dp
        val dayWidth = (maxWidth - trackWidth) / days
        Row {
            Column(Modifier.width(trackWidth)) {
                Box(Modifier.height(headerHeight), contentAlignment = Alignment.CenterStart) {
                    Text("节次", style = MaterialTheme.typography.labelSmall)
                }
                for (period in 1..count) {
                    if (period == 6 || period == 11) {
                        Box(Modifier.fillMaxWidth().height(breakHeight), contentAlignment = Alignment.Center) {
                            Text(if (period == 6) "午休" else "晚间",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 12.sp),
                                color = scheme.onSurfaceVariant)
                        }
                    }
                    Column(Modifier.height(periodHeight), verticalArrangement = Arrangement.Center) {
                        Text("$period", style = MaterialTheme.typography.labelMedium)
                        Text(periodTime(period), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"))
                    }
                }
            }
            for ((day, groups) in overlaps.withIndex()) {
                val date = term.dateFor(week, day + 1)
                val today = date == now.toLocalDate()
                Column(Modifier.width(dayWidth)) {
                    Column(Modifier.height(headerHeight).fillMaxWidth().background(scheme.surfaceContainerLow),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(weekdays[day], style = MaterialTheme.typography.labelMedium)
                        Surface(shape = CircleShape, color = if (today) scheme.primary else scheme.surfaceContainerLow,
                            contentColor = if (today) scheme.onPrimary else scheme.onSurfaceVariant) {
                            Text("${date.monthValue}/${date.dayOfMonth}", Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Box(Modifier.height(periodTop(count) + periodHeight).fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()) {
                            for (period in 1..count) {
                                if (period == 6 || period == 11) Box(Modifier.height(breakHeight).fillMaxWidth().background(scheme.surfaceContainer))
                                Box(Modifier.height(periodHeight).fillMaxWidth()) { HorizontalDivider(color = scheme.outlineVariant) }
                            }
                        }
                        Box(Modifier.width(1.dp).fillMaxHeight().background(scheme.outlineVariant))
                        for (group in groups) {
                            val choices = group.placements.map(PlacedSession::session)
                            val laneWidth = dayWidth / group.lanes
                            if (group.lanes > 1 && laneWidth < 48.dp) {
                                val first = choices.first()
                                val end = choices.maxOf(ClassSession::end)
                                CourseBlock(first, choices, Modifier.offset(y = periodTop(first.start)).width(dayWidth)
                                    .height(periodTop(end) + periodHeight - periodTop(first.start)), opensGroup = true, open = open)
                            } else {
                                for ((classSession, lane) in group.placements) {
                                    CourseBlock(classSession, choices, Modifier.offset(x = laneWidth * lane, y = periodTop(classSession.start))
                                        .width(laneWidth).height(periodTop(classSession.end) + periodHeight - periodTop(classSession.start)), open = open)
                                }
                            }
                        }
                        if (today) {
                            for (number in 1..count) {
                                val starts = date.atStartOfDay().plusMinutes(periodMinute(number).toLong())
                                val ends = date.atStartOfDay().plusMinutes(periodMinute(number, end = true).toLong())
                                if (now >= starts && now <= ends) {
                                    val fraction = Duration.between(starts, now).seconds.toFloat() /
                                        Duration.between(starts, ends).seconds
                                    Box(Modifier.offset(y = periodTop(number) + periodHeight * fraction)
                                        .height(2.dp).fillMaxWidth().background(scheme.primary)
                                        .semantics { contentDescription = "当前时间" })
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
private fun CourseBlock(
    session: ClassSession, related: List<ClassSession>, bounds: Modifier, opensGroup: Boolean = false,
    open: (List<ClassSession>) -> Unit,
) {
    val palette = TimetablePalette.colors(session.name)
    val scheme = MaterialTheme.colorScheme
    val warning = Meaning.Warning.colors()
    val conflict = related.size > 1
    val adjusted = if (opensGroup) related.any(ClassSession::adjusted) else session.adjusted
    val room = session.end - session.start
    Surface(
        onClick = { open(if (opensGroup) related else listOf(session)) },
        modifier = bounds.padding(1.dp).semantics {
            contentDescription = buildString {
                append("${session.name}，${session.whenText}")
                if (adjusted) append("，平台调课")
                if (conflict) append("，${related.size} 个课次时间冲突")
            }
        },
        color = palette.container, contentColor = palette.content,
        shape = RoundedCornerShape(10.dp),
        border = if (adjusted) BorderStroke(1.dp, warning.accent) else null,
    ) {
        Box {
            if (conflict) Box(Modifier.width(3.dp).fillMaxHeight().background(scheme.error))
            Column(Modifier.fillMaxWidth().padding(start = 5.dp, end = 3.dp, top = 4.dp)) {
                if (conflict || adjusted) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                        val badgeStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 11.sp)
                        if (conflict) Text("冲突${related.size}", style = badgeStyle, color = scheme.onErrorContainer,
                            modifier = Modifier.background(scheme.errorContainer, CircleShape).padding(horizontal = 1.dp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (adjusted) Text("调", style = badgeStyle, color = warning.onContainer,
                            modifier = Modifier.background(warning.container, CircleShape).padding(horizontal = 2.dp))
                    }
                }
                Text(session.name, style = MaterialTheme.typography.labelSmall, maxLines = if (room > 0) 4 else 2,
                    overflow = TextOverflow.Ellipsis)
                if (room > 0 && session.location.isNotBlank()) {
                    Text(session.location, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SnapshotCaption(version: TimetableVersion, current: Boolean) {
    Text(instantLabel(version.capturedAt), style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${version.sessions.size} 次课", style = MaterialTheme.typography.bodySmall)
        if (current) StatusPill("当前课表", Meaning.Success)
    }
}

@Composable
private fun SessionChoice(session: ClassSession, open: () -> Unit) {
    ToolkitCard(onClick = open, modifier = Modifier.semantics { contentDescription = "查看${session.name}课次详情" }) {
        Text(session.name, style = MaterialTheme.typography.titleMedium)
        Text(listOf(session.whenText, session.location).filter(String::isNotBlank).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun SessionDetails(session: ClassSession, close: () -> Unit) {
    val palette = TimetablePalette.colors(session.name)
    ToolkitBottomSheet(session.name, close) {
        Surface(shape = MaterialTheme.shapes.small, color = palette.container, contentColor = palette.content) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                session.teachingType?.let { StatusPill(it.label, Meaning.Info) }
                IconLine(Icons.Rounded.AccessTime, "${session.whenText} · ${session.timeText}")
            }
        }
        if (session.adjusted) StatusPill("教务系统标记为调课", Meaning.Warning)
        if (session.location.isNotBlank()) IconLine(Icons.Rounded.LocationOn, session.location)
        if (session.teacher.isNotBlank()) IconLine(Icons.Rounded.Person, session.teacher)
        if (session.group.isNotBlank()) IconLine(Icons.Rounded.Groups, session.group)
        if (session.rawTime.isNotBlank()) IconLine(Icons.Rounded.Description, "原始安排 ${session.rawTime}")
    }
}

@Composable
internal fun ChangeTotals(changes: List<SessionChange>) {
    val counts = changes.groupingBy(SessionChange::meaning).eachCount()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StatusPill("新增 ${counts[Meaning.Success] ?: 0}", Meaning.Success)
        StatusPill("取消 ${counts[Meaning.Danger] ?: 0}", Meaning.Danger)
        StatusPill("调整 ${counts[Meaning.Warning] ?: 0}", Meaning.Warning)
    }
}

internal fun LazyListScope.changeItems(changes: List<SessionChange>) {
    item { ChangeTotals(changes) }
    if (changes.isEmpty()) item { Text("课表无变化") }
    for ((kind, rows) in changes.groupBy(SessionChange::action)) {
        item { Heading("$kind · ${rows.size} 次课") }
        items(rows.size) { index ->
            val change = rows[index]
            ToolkitCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(kind, change.meaning)
                    Text(change.course.name, style = MaterialTheme.typography.titleMedium)
                }
                if (change.before != null && change.after != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChangePeriod("变动前", change.before, Modifier.weight(1f))
                        ChangePeriod("变动后", change.after, Modifier.weight(1f))
                    }
                } else change.details.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

@Composable
private fun ChangePeriod(label: String, session: ClassSession, modifier: Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(session.whenText, style = MaterialTheme.typography.bodySmall)
            for (line in listOf(session.location, session.teacher, session.group).filter(String::isNotBlank)) {
                Text(line, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun utcMillis(date: LocalDate) = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun dateFromPicker(millis: Long) = Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC).toLocalDate()

@Composable
internal fun TermSettingsDialog(
    initial: LocalDate?, count: Int, minimum: Int, close: () -> Unit, save: (LocalDate, Int) -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(count.toString()) }
    var date by rememberSaveable { mutableStateOf(initial?.toString()) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    ToolkitBottomSheet(if (calendar) "选择第一周的周一" else "学期设置", close,
        horizontalPadding = if (calendar) 0.dp else 20.dp) {
        if (calendar) {
            val default = LocalDate.now(campusZone).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val state = rememberDatePickerState(
                initialSelectedDateMillis = date?.let { utcMillis(LocalDate.parse(it)) },
                initialDisplayedMonthMillis = utcMillis(date?.let(LocalDate::parse) ?: default),
                selectableDates = object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long) = dateFromPicker(utcTimeMillis).dayOfWeek == DayOfWeek.MONDAY
                },
            )
            DatePicker(state, title = null)
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { calendar = false }) { Text("取消") }
                Button(enabled = state.selectedDateMillis != null, onClick = {
                    date = state.selectedDateMillis?.let { dateFromPicker(it).toString() }
                    calendar = false
                }) { Text("选择日期") }
            }
        } else {
            FilledTonalButton(onClick = { calendar = true }) {
                Icon(Icons.Rounded.Event, null, Modifier.padding(end = 8.dp))
                Text(date ?: "选择第一周的周一")
            }
            InputField("学期总周数", value, { value = it }, KeyboardType.Number, error)
            Button(onClick = {
                val monday = date?.let(LocalDate::parse)
                val weeks = value.toIntOrNull()
                if (monday == null) error = "请选择第一周的周一"
                else if (weeks == null || weeks !in minimum..60) error = "总周数须为 $minimum–60"
                else save(monday, weeks)
            }, enabled = !LocalBusy.current) { Text("确认") }
        }
    }
}
