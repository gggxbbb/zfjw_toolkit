@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package icu.gxb.xzhmu_toolkit

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.drop
import kotlin.math.roundToInt
import java.time.DayOfWeek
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
    openCourseProgress: (String) -> Unit,
) {
    var chooseTerm by rememberSaveable { mutableStateOf(false) }
    var chooseWeek by rememberSaveable { mutableStateOf(false) }
    var editTerm by rememberSaveable { mutableStateOf(false) }
    var pendingTermId by rememberSaveable { mutableStateOf<String?>(null) }
    var history by rememberSaveable { mutableStateOf(false) }
    var viewed by rememberSaveable { mutableStateOf<String?>(null) }
    var snapshotSearch by rememberSaveable(viewed) { mutableStateOf("") }
    var snapshotWeek by rememberSaveable(viewed) { mutableStateOf<Int?>(null) }
    var compared by rememberSaveable { mutableStateOf<String?>(null) }
    var chooseComparison by rememberSaveable { mutableStateOf(false) }
    var session by remember { mutableStateOf<ClassSession?>(null) }
    var otherWeek by remember { mutableStateOf<OtherWeekCourse?>(null) }
    var exam by remember { mutableStateOf<Exam?>(null) }
    var conflict by remember { mutableStateOf(emptyList<WeekBlock>()) }
    var retry by remember { mutableIntStateOf(0) }
    val now by rememberTimetableTime()
    val today = now.toLocalDate()
    val term = data.terms.timetableAt(today, model.selectedTerm)
    val actualWeek = term?.weekAt(today)
    val week = term?.let { (model.selectedWeek ?: it.weekAt(today)).coerceIn(1, it.weeks) } ?: 1
    val versions by key(term?.id) {
        produceState<Result<List<TimetableVersion>>?>(null, term, history, retry) {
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
    }
    val list = versions?.getOrNull().orEmpty()
    val current = list.firstOrNull()
    val allSessions = current?.sessions.orEmpty()
    val courses = remember(term, current) {
        if (term != null) courseSchedules(term, allSessions) else emptyList()
    }
    val coursesByName = remember(courses) { courses.associateBy(CourseSchedule::name) }
    val exams = data.exams.firstOrNull { it.id == term?.id }?.exams.orEmpty()
    val colorOrder = remember(current) { courseColorOrder(allSessions) }
    val selected = list.firstOrNull { it.id == viewed }
    val snapshotWeeks = remember(selected) { selected?.sessions.orEmpty().map(ClassSession::week).distinct().sorted() }
    val snapshotGroups = remember(selected, snapshotSearch, snapshotWeek) {
        val query = snapshotSearch.trim()
        selected?.sessions.orEmpty().filter { item ->
            (snapshotWeek == null || item.week == snapshotWeek) &&
                (item.name.contains(query, true) || item.teacher.contains(query, true) || item.location.contains(query, true))
        }.groupBy(ClassSession::week).toSortedMap()
    }
    val comparison = list.firstOrNull { it.id == compared }
    val days = if (data.showTimetableWeekends) 7 else 5
    val weekend = remember(term, week, days, allSessions, exams) {
        term?.let { hiddenWeekendEvents(it, week, days, allSessions, exams) }
    }
    val selectBlock: (WeekBlock) -> Unit = { block ->
        when (block) {
            is WeekBlock.Course -> session = block.session
            is WeekBlock.Test -> exam = block.slot.exam
        }
    }
    val closeHistory: () -> Unit = {
        when {
            compared != null -> compared = null
            viewed != null -> viewed = null
            else -> history = false
        }
    }
    // 五个操作按钮和边距占用约 260 dp。窄屏将同一个菜单的入口合并到周次标题。
    val mergeWeekMenu = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.width.toDp() < 260.dp + 84.dp * fontScale
    }
    val haptic = LocalHapticFeedback.current
    BackHandler(history, closeHistory)
    ToolkitScreen(
        title = when {
            comparison != null -> "课表差异"
            selected != null -> "课表快照"
            history -> "历史快照"
            else -> "课表"
        },
        titleContent = if (term != null && !history) ({
            WeekTitle(term, week, today, actualWeek, mergeWeekMenu, { chooseWeek = true }, { model.selectedWeek = it }) {
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                model.selectedWeek = null
            }
        }) else null,
        back = if (history) closeHistory else null,
        actions = {
            if (!history && term != null) {
                if (current != null) {
                    IconButton(onClick = { openCourseProgress(term.id) }, enabled = !model.busy) {
                        Icon(Icons.Rounded.Timeline, contentDescription = "课程进度")
                    }
                }
                val colors = MaterialTheme.colorScheme
                BadgedBox(modifier = Modifier.padding(end = 4.dp), badge = {
                    if (weekend != null) Badge(containerColor = if (weekend.exams > 0) Meaning.Warning.colors().accent else colors.primary)
                }) {
                    Surface(
                        onClick = { model.setting(showTimetableWeekendsFlag, !data.showTimetableWeekends) },
                        enabled = !model.busy,
                        shape = CircleShape,
                        color = colors.secondaryContainer,
                        contentColor = colors.onSecondaryContainer,
                        modifier = Modifier.semantics {
                            contentDescription = "当前 $days 天视图，切换为 ${if (days == 5) 7 else 5} 天视图" +
                                (weekend?.let { "，周末有 ${it.summary}" } ?: "")
                        },
                    ) {
                        Text("${days}天", Modifier.width(44.dp).padding(horizontal = 6.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), maxLines = 1,
                            textAlign = TextAlign.Center, autoSize = TextAutoSize.StepBased(9.sp, 12.sp))
                    }
                }
                if (!mergeWeekMenu) IconButton(onClick = { chooseWeek = true }, enabled = !model.busy) {
                    Icon(Icons.Rounded.MoreVert, "课表更多选项")
                }
            }
        },
    ) { padding ->
        val loadError = versions?.exceptionOrNull()?.message
        if (term != null && (versions == null || loadError != null)) {
            LoadState(padding, loadError) { retry++ }
        } else {
            BoxWithConstraints {
                val viewport = maxHeight - padding.calculateTopPadding() - padding.calculateBottomPadding() - LocalDockSpacing.current
                val showingWeek = term != null && !history
                Content(
                    padding,
                    state = key(history, viewed, compared) { rememberLazyListState() },
                    maxWidth = if (showingWeek) Dp.Infinity else 1120.dp,
                    horizontalPadding = if (showingWeek) 0.dp else 16.dp,
                ) {
                if (!history && data.pendingTimetables.isNotEmpty()) {
                    item(key = "pending-terms") {
                        PendingTermsCard(
                            data.pendingTimetables,
                            modifier = if (showingWeek) Modifier.padding(horizontal = 16.dp) else Modifier,
                        ) { pendingTermId = it }
                    }
                    if (term == null) return@Content
                }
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
                        item(key = "snapshot-filters") {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                InputField("搜索课程、教师或地点", snapshotSearch, { snapshotSearch = it }, leadingIcon = Icons.Rounded.Search)
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("快照周次筛选"),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(snapshotWeek == null, { snapshotWeek = null }, { Text("全部周次") })
                                    snapshotWeeks.forEach { number ->
                                        FilterChip(snapshotWeek == number, { snapshotWeek = number }, { Text("第 $number 周") })
                                    }
                                }
                            }
                        }
                        if (snapshotGroups.isEmpty()) item { Text("没有符合条件的课次") }
                        for ((number, sessions) in snapshotGroups) {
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
                        if (weekend != null) item(key = "weekend") {
                            val colors = if (weekend.exams > 0) Meaning.Warning.colors() else Meaning.Info.colors()
                            Surface(
                                onClick = { model.setting(showTimetableWeekendsFlag, true) },
                                enabled = !model.busy,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                shape = MaterialTheme.shapes.medium,
                                color = colors.container,
                                contentColor = colors.onContainer,
                            ) {
                                Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.CalendarViewWeek, null, Modifier.size(18.dp))
                                    Text("周末有 ${weekend.summary} · 切换 7 天视图", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                        item {
                            key(term.id) {
                                WeekPager(term, week, now, allSessions, exams, colorOrder, days, weekGridMetrics(viewport, weekend != null),
                                    data.showNonCurrentWeekCourses, { model.selectedWeek = it }, { otherWeek = it }) { choices ->
                                    if (choices.size == 1) selectBlock(choices.single()) else conflict = choices
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
    data.pendingTimetables.firstOrNull { it.term == pendingTermId }?.let { pending ->
        val lastWeek = pending.sessions.lastWeek()
        TermSettingsDialog(null, lastWeek, lastWeek, { pendingTermId = null }, pending.term) { monday, weeks ->
            model.update({ configurePendingTerm(pending.term, monday, weeks) }) {
                model.selectedTerm = pending.term
                model.selectedWeek = null
                pendingTermId = null
            }
        }
    }
    if (chooseTerm) {
        ToolkitPickerSheet("切换学期", data.terms.sortedByDescending { it.monday }, TimetableTerm::label,
            { chooseTerm = false }, current = term) {
            model.selectedTerm = it.id
            model.selectedWeek = null
            chooseTerm = false
        }
    }
    if (chooseWeek && term != null) {
        val scheme = MaterialTheme.colorScheme
        ToolkitBottomSheet("选择教学周", { chooseWeek = false }, subtitle = term.shortLabel()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (row in (1..term.weeks).chunked(4)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (choice in row) {
                            val selected = choice == week
                            val isActual = choice == actualWeek
                            Surface(
                                onClick = {
                                    if (!selected) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    model.selectedWeek = choice
                                    chooseWeek = false
                                },
                                modifier = Modifier.weight(1f).semantics {
                                    contentDescription = "第 $choice 周" + if (isActual) "，本周" else ""
                                },
                                shape = MaterialTheme.shapes.small,
                                color = if (selected) scheme.primaryContainer else LocalCardContainer.current,
                                contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                                border = BorderStroke(
                                    width = if (isActual && !selected) 1.5.dp else 1.dp,
                                    color = when {
                                        selected -> scheme.primary
                                        isActual -> scheme.primary.copy(alpha = 0.55f)
                                        else -> scheme.outlineVariant.copy(alpha = 0.45f)
                                    },
                                ),
                            ) {
                                Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        "第 $choice 周",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFeatureSettings = "tnum",
                                            fontWeight = if (selected || isActual) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            SheetCard {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("显示非本周课程", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        data.showNonCurrentWeekCourses,
                        { model.setting(showNonCurrentWeekCoursesFlag, it) },
                        enabled = !model.busy,
                        modifier = Modifier.semantics { contentDescription = "显示非本周课程" },
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WeekSheetActionTile(Icons.Rounded.LocalHospital, "见习日程", Modifier.weight(1f)) {
                        chooseWeek = false
                        open(Destination.Visits)
                    }
                    WeekSheetActionTile(Icons.Rounded.CompareArrows, "两周对比", Modifier.weight(1f)) {
                        chooseWeek = false
                        open(Destination.CompareWeeks)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WeekSheetActionTile(Icons.Rounded.CalendarMonth, "切换学期", Modifier.weight(1f)) {
                        chooseWeek = false; chooseTerm = true
                    }
                    WeekSheetActionTile(Icons.Rounded.Event, "学期设置", Modifier.weight(1f)) {
                        chooseWeek = false; editTerm = true
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WeekSheetActionTile(Icons.Rounded.History, "历史快照与对比", Modifier.weight(1f)) {
                        chooseWeek = false; history = true
                    }
                    WeekSheetActionTile(Icons.Rounded.Description, "查看完整考表", Modifier.weight(1f)) {
                        chooseWeek = false; open(Destination.Exams)
                    }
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
        TermSettingsDialog(term.monday, term.configuredWeeks, current?.sessions.orEmpty().lastWeek(), { editTerm = false }, term.id) { monday, weeks ->
            model.update({ saveTermSettings(term.id, monday, weeks) }) { editTerm = false }
        }
    }
    if (conflict.isNotEmpty()) {
        ToolkitBottomSheet("时间冲突课次", { conflict = emptyList() }, subtitle = "请选择要查看的一项") {
            for (choice in conflict) {
                val choose = { conflict = emptyList(); selectBlock(choice) }
                when (choice) {
                    is WeekBlock.Course -> SessionChoice(choice.session, colorOrder[choice.session.name] ?: 0, choose)
                    is WeekBlock.Test -> {
                        val warning = Meaning.Warning.colors()
                        Surface(
                            onClick = choose,
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = LocalCardContainer.current,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Box(Modifier.width(4.dp).height(34.dp).clip(CircleShape).background(warning.accent))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(choice.slot.exam.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(choice.slot.exam.time, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                StatusPill("考试", Meaning.Warning)
                            }
                        }
                    }
                }
            }
        }
    }
    session?.let {
        SessionDetails(
            it,
            colorIndex = colorOrder[it.name] ?: 0,
            courseProgress = { if (!history) coursesByName[it.name]?.let { course -> CourseProgressCard(course, now) } },
        ) { session = null }
    }
    otherWeek?.let {
        SessionDetails(
            it.session, it.weeks, colorOrder[it.session.name] ?: 0,
            courseProgress = { coursesByName[it.session.name]?.let { course -> CourseProgressCard(course, now) } },
        ) { otherWeek = null }
    }
    exam?.let { ExamDetails(it, { exam = null }) { exam = null; open(Destination.Exams) } }
}

private val timetableSemester = Regex("""(\d{4}).*?([12一二])\s*学期""")
private fun TimetableTerm.shortLabel(): String {
    val (year, half) = timetableSemester.find(label)?.destructured
        ?: return "${monday.year}${if (monday.monthValue >= 7) "秋" else "春"}"
    return if (half == "1" || half == "一") "${year}秋" else "${year.toInt() + 1}春"
}

@Composable
private fun WeekTitle(
    term: TimetableTerm, week: Int, today: LocalDate, actualWeek: Int?, mergeWeekMenu: Boolean,
    choose: () -> Unit, select: (Int) -> Unit, reset: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val captionStyle = MaterialTheme.typography.labelSmall
    val haptic = LocalHapticFeedback.current
    val enabled = !LocalBusy.current
    val layoutDirection = LocalLayoutDirection.current
    val onSelect by rememberUpdatedState(select)
    var preview by remember(term, week, enabled, layoutDirection) { mutableStateOf<Int?>(null) }
    val shown = preview ?: week
    Column {
        Row(Modifier.clip(MaterialTheme.shapes.extraSmall)
            .pointerInput(term, week, enabled, layoutDirection) {
                if (!enabled || term.weeks < 2) return@pointerInput
                val step = 24.dp.toPx() * if (layoutDirection == LayoutDirection.Rtl) -1 else 1
                var start = 0f
                detectDragGestures(
                    orientationLock = Orientation.Horizontal,
                    shouldAwaitTouchSlop = { true },
                    onDragStart = { down, _, _ -> start = down.position.x },
                    onDragCancel = { preview = null },
                    onDragEnd = {
                        val target = preview
                        preview = null
                        if (target != null && target != week) onSelect(target)
                    },
                ) { change, _ ->
                    val next = (week + ((change.position.x - start) / step).roundToInt()).coerceIn(1, term.weeks)
                    if (next != (preview ?: week)) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    preview = next
                }
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = choose)
            .semantics { contentDescription = "选择教学周，当前第 $week 周" }, verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(shown, Modifier.weight(1f, fill = false).clipToBounds(), transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                (slideInVertically(tween(140)) { direction * it } + fadeIn(tween(110))) togetherWith
                    (slideOutVertically(tween(140)) { -direction * it } + fadeOut(tween(100)))
            }, label = "教学周滚动") { number ->
                Text("第 $number 周", style = MaterialTheme.typography.titleLarge,
                    maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 22.sp))
            }
            if (mergeWeekMenu) Icon(Icons.Rounded.MoreVert, "课表更多选项", Modifier.size(19.dp))
            else Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(19.dp))
        }
        BoxWithConstraints {
            val away = preview == null && actualWeek in 1..term.weeks && week != actualWeek
            val compact = maxWidth < (if (away) 206.dp else 158.dp) * LocalDensity.current.fontScale
            val status = when {
                preview != null -> {
                    val monday = term.dateFor(shown, 1)
                    val sunday = term.dateFor(shown, 7)
                    "${monday.monthValue}/${monday.dayOfMonth} – ${sunday.monthValue}/${sunday.dayOfMonth}"
                }
                actualWeek == null -> term.shortLabel()
                actualWeek < 1 -> if (compact) "尚未开学" else "尚未开学 · ${term.shortLabel()}"
                actualWeek > term.weeks -> if (compact) "假期中" else "假期中 · ${term.shortLabel()}"
                compact -> term.shortLabel()
                else -> "${today.monthValue}月${today.dayOfMonth}日 ${weekdays[today.dayOfWeek.value - 1]} · ${term.shortLabel()}"
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(status, Modifier.weight(1f, fill = false).padding(vertical = 2.dp), style = captionStyle,
                    color = colors.onSurfaceVariant, maxLines = 1, autoSize = TextAutoSize.StepBased(8.sp, 11.sp))
                if (away) {
                    Text(
                        "回本周",
                        Modifier.widthIn(max = this@BoxWithConstraints.maxWidth * 0.5f).clip(CircleShape).background(colors.secondaryContainer)
                            .clickable(enabled = enabled, role = Role.Button, onClick = reset)
                            .semantics { contentDescription = "回本周" }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        style = captionStyle, color = colors.onSecondaryContainer, maxLines = 1,
                        autoSize = TextAutoSize.StepBased(8.sp, 11.sp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WeekPager(
    term: TimetableTerm, week: Int, now: LocalDateTime, sessions: List<ClassSession>, exams: List<Exam>,
    colorOrder: Map<String, Int>, days: Int, metrics: WeekGridMetrics, showOther: Boolean,
    select: (Int) -> Unit, openOther: (OtherWeekCourse) -> Unit, open: (List<WeekBlock>) -> Unit,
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
            if (requested != index + 1) {
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onSelect(index + 1)
            }
        }
    }
    HorizontalPager(pager, modifier = Modifier.fillMaxWidth().testTag("周课表")) { index ->
        val selectedWeek = index + 1
        val tests = remember(term, selectedWeek, exams) { examSlots(term, selectedWeek, exams) }
        val classes = remember(sessions, selectedWeek) { sessions.filter { it.week == selectedWeek } }
        val other = remember(showOther, selectedWeek, sessions, tests) {
            if (showOther) otherWeekCourses(selectedWeek, sessions, tests) else emptyList()
        }
        val blocks = remember(classes, tests) { classes.map { WeekBlock.Course(it) } + tests.map { WeekBlock.Test(it) } }
        Column(Modifier.fillMaxWidth().testTag("第 ${index + 1} 周课表").padding(horizontal = 8.dp)) {
            WeekGrid(term, selectedWeek, now, days, blocks, other, colorOrder, metrics, openOther, open)
        }
    }
}

private sealed interface WeekBlock {
    val start: Int
    val end: Int
    val day: Int
    data class Course(val session: ClassSession) : WeekBlock {
        override val start get() = session.start
        override val end get() = session.end
        override val day get() = session.day
    }
    data class Test(val slot: ExamSlot) : WeekBlock {
        override val start get() = slot.start
        override val end get() = slot.end
        override val day get() = slot.day
    }
}

private data class PlacedBlock(val block: WeekBlock, val lane: Int)
private data class Overlap(val placements: List<PlacedBlock>, val lanes: Int)

private fun overlapLayout(blocks: List<WeekBlock>): List<Overlap> {
    val groups = mutableListOf<MutableList<WeekBlock>>()
    var clusterEnd = 0
    for (block in blocks.sortedWith(compareBy<WeekBlock> { it.start }.thenBy { it.end })) {
        if (groups.isEmpty() || block.start > clusterEnd) {
            groups += mutableListOf<WeekBlock>()
        }
        groups.last().add(block)
        clusterEnd = maxOf(clusterEnd, block.end)
    }
    return groups.map { group ->
        val ends = mutableListOf<Int>()
        val placed = group.map { block ->
            val existing = ends.indexOfFirst { it < block.start }
            val lane = if (existing < 0) ends.size.also { ends.add(block.end) }
            else existing.also { ends[it] = block.end }
            PlacedBlock(block, lane)
        }
        Overlap(placed, ends.size)
    }
}

private val periodGap = 4.dp
private data class WeekGridMetrics(val rowHeight: Dp, val headerHeight: Dp, val trackWidth: Dp, val timeStyle: TextStyle)

@Composable
private fun weekGridMetrics(viewport: Dp, hasReminder: Boolean): WeekGridMetrics {
    val type = MaterialTheme.typography
    val measurer = rememberTextMeasurer()
    val timeStyle = type.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp, fontFeatureSettings = "tnum")
    // 单行数字的实际高度受系统字体和缩放影响，按渲染尺寸为上下课时间各留一行。
    val time = measurer.measure("08:40", timeStyle).size
    val period = measurer.measure("12", type.labelMedium.copy(fontWeight = FontWeight.SemiBold)).size
    val weekday = measurer.measure("一", type.labelMedium).size
    val date = measurer.measure("12/31", type.labelSmall).size
    return with(LocalDensity.current) {
        val header = (weekday.height + date.height).toDp() + 6.dp
        val minimum = ((period.height + 2 * time.height).toDp() + 2.dp).coerceAtLeast(if (hasReminder) 42.dp else 46.dp)
        val available = viewport - 12.dp - header - periodGap * 2 - if (hasReminder) 60.dp else 0.dp
        val height = (available / 12).coerceAtMost(50.dp).coerceAtLeast(minimum)
        WeekGridMetrics(height, header, (time.width.toDp() + 6.dp).coerceAtLeast(36.dp), timeStyle)
    }
}

@Composable
private fun WeekGrid(
    term: TimetableTerm, week: Int, now: LocalDateTime, days: Int, blocks: List<WeekBlock>, other: List<OtherWeekCourse>,
    colorOrder: Map<String, Int>, metrics: WeekGridMetrics, openOther: (OtherWeekCourse) -> Unit, open: (List<WeekBlock>) -> Unit,
) {
    val (rowHeight, weekHeaderHeight, trackWidth, timeStyle) = metrics
    val count = maxOf(13, blocks.maxOfOrNull { it.end } ?: 0, other.maxOfOrNull { it.session.end } ?: 0)
    val overlaps = remember(blocks, days) { (1..days).map { day -> overlapLayout(blocks.filter { it.day == day }) } }
    val scheme = MaterialTheme.colorScheme
    val muted = if (isSystemInDarkTheme()) CourseColors(Color(0xFF232833), Color(0xFFB8C0CF))
        else CourseColors(Color(0xFFECEFF5), Color(0xFF60697A))
    val month = term.dateFor(week, 1).monthValue
    fun top(period: Int) = rowHeight * (period - 1) + periodGap * ((period - 1) / 5).coerceAtMost(2)
    fun blockHeight(start: Int, end: Int) = top(end) + rowHeight - top(start)
    val clockOffset = if ((1..days).any { term.dateFor(week, it) == now.toLocalDate() }) {
        val position = timetableTimePosition(now.hour * 60 + now.minute + now.second / 60f, count)
        val passedPeriods = position.toInt()
        val rowOffset = top(passedPeriods + 1) + rowHeight * (position - passedPeriods)
        if (position == 5f || position == 10f) rowOffset - periodGap / 2 else rowOffset
    } else null
    val targets = remember(blocks, other, days, metrics) { TouchTargets<WeekPreview>() }
    val enabled = !LocalBusy.current
    val held = remember(targets, enabled) { mutableStateOf<HeldBlock?>(null) }
    val haptic = LocalHapticFeedback.current
    BoxWithConstraints(Modifier.fillMaxWidth().then(targets.container).pointerInput(targets, enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val initial = targets.at(down.position) ?: return@awaitEachGesture
            val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            held.value = HeldBlock(initial, press.position)
            try {
                // 长按成立后先处理移动和抬手，避免触发下层的翻周或详情点击。
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == press.id } ?: break
                    change.consume()
                    if (!change.pressed || event.changes.size != 1) break
                    val next = targets.at(change.position)
                    if (next != null && next != held.value?.item) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    held.value = next?.let { HeldBlock(it, change.position) }
                }
            } finally {
                held.value = null
            }
        }
    }) {
        val dayWidth = (maxWidth - trackWidth) / days
        val gridLineColor = scheme.outlineVariant.copy(alpha = 0.22f)
        val breakLineColor = scheme.outlineVariant.copy(alpha = 0.48f)
        Row {
            Column(Modifier.width(trackWidth)) {
                Box(Modifier.height(weekHeaderHeight), contentAlignment = Alignment.CenterStart) {
                    Text("${month}月", style = MaterialTheme.typography.labelSmall)
                }
                for (period in 1..count) {
                    if (period == 6 || period == 11) Box(Modifier.height(periodGap))
                    Column(Modifier.height(rowHeight).semantics { contentDescription =
                        "第 $period 节，${periodTime(period)} 至 ${periodTime(period, true)}" }, verticalArrangement = Arrangement.Center) {
                        Text("$period", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Text(periodTime(period), Modifier.fillMaxWidth(), style = timeStyle, color = scheme.onSurfaceVariant, maxLines = 1)
                        Text(periodTime(period, true), Modifier.fillMaxWidth(), style = timeStyle, color = scheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
            for ((day, groups) in overlaps.withIndex()) {
                val date = term.dateFor(week, day + 1)
                val today = date == now.toLocalDate()
                Column(Modifier.width(dayWidth)) {
                    Column(Modifier.height(weekHeaderHeight).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(
                            weekdays[day].takeLast(1),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (today) scheme.primary else scheme.onSurface,
                            fontWeight = if (today) FontWeight.SemiBold else FontWeight.Medium,
                        )
                        Surface(shape = CircleShape, color = if (today) scheme.primary else Color.Transparent,
                            contentColor = if (today) scheme.onPrimary else scheme.onSurfaceVariant) {
                            Text("${date.monthValue}/${date.dayOfMonth}", Modifier.padding(horizontal = 3.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall, maxLines = 1, autoSize = TextAutoSize.StepBased(8.sp, 11.sp))
                        }
                    }
                    Box(Modifier.height(top(count) + rowHeight).fillMaxWidth().drawBehind {
                        val thinStroke = 0.5.dp.toPx()
                        val breakStroke = 1.dp.toPx()
                        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                        for (period in 1 until count) {
                            if (period == 5 || period == 10) {
                                val breakY = (top(period) + rowHeight + periodGap / 2).toPx()
                                drawLine(breakLineColor, Offset(0f, breakY), Offset(size.width, breakY), strokeWidth = breakStroke, pathEffect = dash)
                            } else {
                                val lineY = (top(period) + rowHeight).toPx()
                                drawLine(gridLineColor, Offset(0f, lineY), Offset(size.width, lineY), strokeWidth = thinStroke)
                            }
                        }
                    }) {
                        for (candidate in other.filter { it.session.day == day + 1 }) {
                            val row = candidate.session
                            CourseBlock(row, muted, Modifier.offset(y = top(row.start)).width(dayWidth)
                                .height(blockHeight(row.start, row.end))
                                .then(targets.item(WeekPreview(WeekBlock.Course(row), candidate.weeks))),
                                weeks = candidate.weeks) { openOther(candidate) }
                        }
                        for (group in groups) {
                            val choices = group.placements.map(PlacedBlock::block)
                            val laneWidth = dayWidth / group.lanes
                            if (group.lanes > 1 && laneWidth < 48.dp) {
                                val first = choices.firstOrNull { it is WeekBlock.Test }
                                    ?: choices.firstOrNull { it is WeekBlock.Course && it.session.adjusted }
                                    ?: choices.first()
                                val start = choices.minOf { it.start }
                                val end = choices.maxOf { it.end }
                                WeekTile(first, choices, colorOrder, Modifier.offset(y = top(start)).width(dayWidth)
                                    .height(blockHeight(start, end))
                                    .then(targets.item(WeekPreview(first, conflicts = choices.size))), true) { open(choices) }
                            } else {
                                for ((block, lane) in group.placements) {
                                    WeekTile(block, choices, colorOrder, Modifier.offset(x = laneWidth * lane, y = top(block.start))
                                        .width(laneWidth).height(blockHeight(block.start, block.end))
                                        .then(targets.item(WeekPreview(block))), false) { open(listOf(block)) }
                                }
                            }
                        }
                        if (today && clockOffset != null) {
                            Box(Modifier.offset(y = clockOffset - 2.5.dp).height(5.dp).fillMaxWidth()) {
                                Box(Modifier.align(Alignment.CenterStart).height(1.5.dp).fillMaxWidth().background(scheme.primary))
                                Box(Modifier.align(Alignment.CenterStart).size(5.dp).background(scheme.primary, CircleShape))
                            }
                        }
                    }
                }
            }
        }
        if (clockOffset != null) {
            val time = now.toLocalTime().withSecond(0).withNano(0).toString()
            val halfLabelHeight = with(LocalDensity.current) { 11.sp.toDp() / 2 } + 2.dp
            Text(time, Modifier.offset(y = weekHeaderHeight + clockOffset - halfLabelHeight)
                .background(scheme.primary, CircleShape).padding(horizontal = 3.dp, vertical = 2.dp)
                .semantics { contentDescription = "当前时间 $time" },
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 11.sp, fontFeatureSettings = "tnum"),
                color = scheme.onPrimary, maxLines = 1)
        }
        WeekPreviewPopup(held)
    }
}

private data class WeekPreview(val block: WeekBlock, val weeks: List<Int> = emptyList(), val conflicts: Int = 1)
private data class HeldBlock(val item: WeekPreview, val position: Offset)

@Composable
private fun WeekPreviewPopup(held: State<HeldBlock?>) {
    val (item, point) = held.value ?: return
    val density = LocalDensity.current
    val gap = with(density) { 32.dp.roundToPx() }
    val top = WindowInsets.safeDrawing.getTop(density)
    val bottom = WindowInsets.safeDrawing.getBottom(density)
    val position = object : PopupPositionProvider {
        override fun calculatePosition(
            anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
        ): IntOffset {
            val x = anchorBounds.left + point.x.roundToInt() - popupContentSize.width / 2
            val y = anchorBounds.top + point.y.roundToInt()
            val above = y - gap - popupContentSize.height
            val target = if (above >= top) above else y + gap
            return IntOffset(
                x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
                target.coerceIn(top, (windowSize.height - bottom - popupContentSize.height).coerceAtLeast(top)),
            )
        }
    }
    Popup(popupPositionProvider = position) {
        Surface(
            Modifier.padding(8.dp).widthIn(max = 300.dp).testTag("课表长按预览"),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            AnimatedContent(item, transitionSpec = {
                fadeIn(tween(100)) togetherWith fadeOut(tween(70))
            }, label = "课表预览切换") { preview ->
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    when (val block = preview.block) {
                        is WeekBlock.Course -> with(block.session) {
                            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            if (preview.weeks.isNotEmpty()) Text("非本周 · ${formatWeeks(preview.weeks)}",
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            IconLine(Icons.Rounded.AccessTime, "${weekdays[day - 1]} $start–$end 节 · $timeText")
                            if (location.isNotBlank()) IconLine(Icons.Rounded.LocationOn, location)
                            val details = listOfNotNull(teacher, teachingType?.label, group, "调课".takeIf { adjusted })
                                .filter(String::isNotBlank)
                            if (details.isNotEmpty()) SecondaryText(details.joinToString(" · "))
                        }
                        is WeekBlock.Test -> with(block.slot.exam) {
                            Text("考试 · $name", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            IconLine(Icons.Rounded.AccessTime, "${weekdays[block.day - 1]} · $timeRange")
                            IconLine(Icons.Rounded.LocationOn, location.ifBlank { "考场待定" })
                        }
                    }
                    if (preview.conflicts > 1) StatusPill("${preview.conflicts} 项时间冲突", Meaning.Warning)
                }
            }
        }
    }
}

@Composable
private fun WeekTile(block: WeekBlock, related: List<WeekBlock>, orders: Map<String, Int>, bounds: Modifier, grouped: Boolean, open: () -> Unit) {
    when (block) {
        is WeekBlock.Course -> CourseBlock(block.session, TimetablePalette.colors(orders[block.session.name] ?: 0), bounds,
            related.size, grouped, open = open)
        is WeekBlock.Test -> ExamBlock(block.slot.exam, bounds, if (grouped) related.size else 1, open)
    }
}

@Composable
private fun WeekBlockContent(
    modifier: Modifier,
    conflicts: Int,
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    Column(modifier) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clipToBounds(), content = content)
        if (conflicts > 1) {
            val colors = MaterialTheme.colorScheme
            Text(
                "×$conflicts",
                Modifier.align(Alignment.End).background(colors.inverseSurface, CircleShape).padding(horizontal = 3.dp),
                color = colors.inverseOnSurface,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun CourseBlock(
    session: ClassSession, palette: CourseColors, bounds: Modifier, related: Int = 1, grouped: Boolean = false,
    weeks: List<Int> = emptyList(), open: () -> Unit,
) {
    Surface(
        onClick = open,
        modifier = bounds.padding(1.dp).semantics {
            contentDescription = buildString {
                if (weeks.isNotEmpty()) append("非本周，")
                append("${session.name}，${if (weeks.isEmpty()) session.whenText else formatWeeks(weeks)}")
                if (session.adjusted) append("，平台调课")
                if (related > 1) append("，$related 个课次时间冲突")
            }
        },
        color = palette.container, contentColor = palette.content,
        shape = RoundedCornerShape(8.dp),
    ) {
        WeekBlockContent(Modifier.fillMaxHeight().padding(horizontal = 4.dp, vertical = 3.dp), if (grouped) related else 1) {
            val lineHeight = with(LocalDensity.current) { 12.5.sp.toDp() }
            val details = buildAnnotatedString {
                withStyle(ParagraphStyle(lineHeight = 12.5.sp)) {
                    if (weeks.isNotEmpty()) {
                        withStyle(SpanStyle(fontSize = 9.sp)) { append("[非本周]") }
                        if (maxWidth < 48.dp) append('\n')
                    }
                    if (session.adjusted) withStyle(SpanStyle(fontSize = 9.sp, color = palette.content.copy(alpha = 0.92f))) { append("[调]") }
                    append(session.name)
                    append(session.teachingType?.symbol.orEmpty())
                }
                if (session.location.isNotBlank() || session.teacher.isNotBlank()) {
                    withStyle(ParagraphStyle(lineHeight = 11.5.sp)) {
                        if (session.location.isNotBlank()) withStyle(SpanStyle(fontSize = 10.sp, color = palette.content.copy(alpha = 0.92f))) {
                            append("@${session.location}")
                        }
                        if (session.teacher.isNotBlank()) withStyle(SpanStyle(fontSize = 10.sp, color = palette.content.copy(alpha = 0.85f))) {
                            if (session.location.isNotBlank()) append('\n')
                            append(session.teacher)
                        }
                    }
                }
            }
            Text(details, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold, lineHeight = 12.5.sp),
                maxLines = (maxHeight / lineHeight).toInt().coerceAtLeast(1), overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ExamBlock(exam: Exam, bounds: Modifier, related: Int, open: () -> Unit) {
    val colors = Meaning.Warning.colors()
    Surface(onClick = open, modifier = bounds.padding(1.dp).semantics {
        contentDescription = "查看${exam.name}考试详情" + if (related > 1) "，$related 项时间冲突" else ""
    }, color = colors.container, contentColor = colors.onContainer, shape = RoundedCornerShape(8.dp)) {
        WeekBlockContent(Modifier.fillMaxHeight().fillMaxWidth().drawBehind {
            drawRoundRect(colors.accent, cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()),
                style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 2.dp.toPx()))))
        }.padding(horizontal = 4.dp, vertical = 3.dp), related) {
            val availableHeight = maxHeight
            val inlineExamLabel = related > 1 && availableHeight < with(LocalDensity.current) { 40.sp.toDp() }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (!inlineExamLabel) Text("考", Modifier.background(colors.onContainer, CircleShape).padding(horizontal = 3.dp),
                    color = colors.container, fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (inlineExamLabel) "考 · ${exam.name}" else exam.name,
                    fontSize = 11.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = if (availableHeight < 64.dp) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (exam.location.isNotBlank()) Text(
                    "@${exam.location}",
                    fontSize = 10.sp,
                    lineHeight = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun formatWeeks(weeks: List<Int>): String {
    val ranges = mutableListOf<IntRange>()
    for (week in weeks) {
        val previous = ranges.lastOrNull()
        if (previous != null && week == previous.last + 1) ranges[ranges.lastIndex] = previous.first..week
        else ranges += week..week
    }
    return "第 ${ranges.joinToString("、") { if (it.first == it.last) "${it.first}" else "${it.first}–${it.last}" }} 周"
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
private fun WeekSheetActionTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = LocalCardContainer.current,
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, null, Modifier.size(18.dp), tint = scheme.primary)
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SessionChoice(session: ClassSession, colorIndex: Int = 0, open: () -> Unit) {
    val palette = TimetablePalette.colors(colorIndex)
    Surface(
        onClick = open,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "查看${session.name}课次详情" },
        shape = MaterialTheme.shapes.medium,
        color = LocalCardContainer.current,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(4.dp).height(34.dp).clip(CircleShape).background(palette.container))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(session.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    listOf(session.whenText, session.teacher, session.location).filter(String::isNotBlank).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun SessionDetails(session: ClassSession, weeks: List<Int> = emptyList(), colorIndex: Int = 0,
    changeDetails: @Composable () -> Unit = {}, courseProgress: @Composable () -> Unit = {}, close: () -> Unit) {
    val palette = TimetablePalette.colors(colorIndex)
    ToolkitBottomSheet(session.name, close) {
        changeDetails()
        Surface(shape = MaterialTheme.shapes.medium, color = palette.container, contentColor = palette.content) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                session.teachingType?.let { StatusPill(it.label, Meaning.Info, onTintedSurface = true) }
                IconLine(Icons.Rounded.AccessTime, "${session.whenText} · ${session.timeText}")
            }
        }
        if (session.adjusted) {
            SheetNoticeBox(Meaning.Warning) {
                Text("教务系统标记为调课", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
        }
        courseProgress()
        val rows = buildList {
            if (weeks.isNotEmpty()) add(Triple("实际开课周次", formatWeeks(weeks), Icons.Rounded.CalendarViewWeek))
            if (session.location.isNotBlank()) add(Triple("上课地点", session.location, Icons.Rounded.LocationOn))
            if (session.teacher.isNotBlank()) add(Triple("任课教师", session.teacher, Icons.Rounded.Person))
            if (session.group.isNotBlank()) add(Triple("教学班 / 分组", session.group, Icons.Rounded.Groups))
            if (session.rawTime.isNotBlank()) add(Triple("原始安排", session.rawTime, Icons.Rounded.Description))
        }
        if (rows.isNotEmpty()) {
            SheetCard {
                rows.forEachIndexed { index, (label, value, icon) ->
                    SheetInfoRow(label, value, icon, divider = index > 0, copyable = label == "上课地点" || label == "任课教师")
                }
            }
        }
    }
}

@Composable
internal fun ExamDetails(exam: Exam, close: () -> Unit, changeDetails: @Composable () -> Unit = {}, fullSchedule: () -> Unit) {
    ToolkitBottomSheet(
        title = exam.name,
        dismiss = close,
        subtitle = exam.examName.takeIf(String::isNotBlank),
        headerBadge = { StatusPill("考试", Meaning.Warning) },
        footer = {
            Button(onClick = fullSchedule, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "查看完整考表" }) {
                Text("查看完整考表")
            }
        },
    ) {
        changeDetails()
        SheetCard {
            SheetInfoRow("考试时间", exam.time, Icons.Rounded.AccessTime, copyable = exam.time.isNotBlank())
            SheetInfoRow("考试地点", exam.location.ifBlank { "考场待定" }, Icons.Rounded.LocationOn,
                divider = true, copyable = exam.location.isNotBlank())
            if (exam.method.isNotBlank()) SheetInfoRow("考试方式", exam.method, divider = true)
        }
        if (exam.note.isNotBlank()) {
            SheetNoticeBox(Meaning.Info) {
                IconLine(Icons.Rounded.Description, exam.note)
            }
        }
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
    initial: LocalDate?, count: Int, lastClassWeek: Int, close: () -> Unit, termId: String? = null, save: (LocalDate, Int) -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(maxOf(count, lastClassWeek).toString()) }
    var date by rememberSaveable { mutableStateOf(initial?.toString()) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val thisMonday = LocalDate.now(campusZone).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val schoolMonday = when (termId) {
        "2026/3" -> LocalDate.of(2026, 8, 31)
        "2026/12" -> LocalDate.of(2027, 2, 22)
        else -> null
    }
    ToolkitBottomSheet(
        if (calendar) "选择第一周的周一" else "学期设置",
        close,
        subtitle = if (calendar) "请点选第一教学周的周一（周二至周日不可选）" else null,
        horizontalPadding = if (calendar) 0.dp else 20.dp,
        footer = if (!calendar) ({
            Button(
                onClick = {
                    val monday = date?.let(LocalDate::parse)
                    val weeks = value.toIntOrNull()
                    if (monday == null) error = "请选择第一周的周一"
                    else if (weeks == null || weeks !in lastClassWeek..60) error = "总周数须为 $lastClassWeek–60"
                    else save(monday, weeks)
                },
                enabled = !LocalBusy.current,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("确认") }
        }) else null,
    ) {
        if (calendar) {
            val state = rememberDatePickerState(
                initialSelectedDateMillis = date?.let { utcMillis(LocalDate.parse(it)) },
                initialDisplayedMonthMillis = utcMillis(date?.let(LocalDate::parse) ?: thisMonday),
                selectableDates = object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long) = dateFromPicker(utcTimeMillis).dayOfWeek == DayOfWeek.MONDAY
                },
            )
            DatePicker(state, title = null)
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { calendar = false }) { Text("取消") }
                Button(enabled = state.selectedDateMillis != null, onClick = {
                    val selectedMonday = state.selectedDateMillis?.let(::dateFromPicker)
                    date = selectedMonday?.toString()
                    error = null
                    calendar = false
                }) { Text("选择日期") }
            }
        } else {
            FilledTonalButton(onClick = { calendar = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Event, null, Modifier.padding(end = 8.dp))
                Text(date ?: "选择第一周的周一")
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                if (schoolMonday != null) AssistChip(onClick = {
                    date = schoolMonday.toString()
                    error = null
                }, label = { Text("徐医开学日 · ${schoolMonday.format(studyDate)}") })
                listOf("上周一", "本周一", "下周一").forEachIndexed { index, label ->
                    AssistChip(onClick = {
                        date = thisMonday.plusWeeks(index - 1L).toString()
                        error = null
                    }, label = { Text(label) })
                }
            }
            InputField("学期总周数", value, { value = it }, keyboard = KeyboardType.Number, error = error)
        }
    }
}
