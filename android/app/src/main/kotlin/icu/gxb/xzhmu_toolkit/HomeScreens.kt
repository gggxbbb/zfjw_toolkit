package icu.gxb.xzhmu_toolkit

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.outlined.Aod
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Duration
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val shortTime = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val shortDate = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA)
internal fun homeDateTitle(date: LocalDate) = "${date.format(shortDate)} · ${weekdays[date.dayOfWeek.value - 1]}"

@Composable
internal fun HomeDateHeading(date: LocalDate, week: Int?) {
    val weekday = weekdays[date.dayOfWeek.value - 1]
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(date.format(shortDate), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                weekday,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (week != null) {
                Surface(
                    shape = CircleShape,
                    color = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                ) {
                    Text(
                        "第 $week 周",
                        Modifier.padding(horizontal = 8.dp, vertical = 1.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun relativeDate(date: LocalDateTime, today: LocalDate): String {
    val day = when (date.toLocalDate()) {
        today -> "今天"
        today.plusDays(1) -> "明天"
        else -> date.format(shortDate)
    }
    return "$day ${date.format(shortTime)}"
}

@Composable
internal fun HomeScreen(data: ToolkitData, model: ToolkitModel, showSync: () -> Unit, open: (Destination) -> Unit) {
    val now by produceState(LocalDateTime.now(campusZone)) {
        while (true) {
            delay(15_000 - System.currentTimeMillis() % 15_000)
            value = LocalDateTime.now(campusZone)
        }
    }
    HomeScreenContent(data, model, now, showSync, open)
}

@Composable
internal fun HomeScreenContent(
    data: ToolkitData, model: ToolkitModel, now: LocalDateTime, showSync: () -> Unit, open: (Destination) -> Unit,
) {
    val today = now.toLocalDate()
    val term = data.terms.homeTermAt(today)
    val relevantTerms = remember(data.terms, today) {
        listOfNotNull(term, data.terms.homeTermAt(today.plusDays(1))).distinctBy { it.id }
    }
    var schedules by remember(relevantTerms) { mutableStateOf<Map<String, List<CampusClass>?>?>(null) }
    var scheduleError by remember(relevantTerms) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(data, relevantTerms, attempt) {
        try {
            schedules = relevantTerms.associate { term ->
                term.id to model.store.latestTimetable(term.id)?.let(term::homeClasses)
            }
            scheduleError = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            schedules = null
            scheduleError = error.message ?: "课表加载失败"
        }
    }
    val agenda = schedules?.let { homeAgenda(now, data.terms, it) }
    val courseColors = remember(schedules) {
        courseColorOrder(schedules.orEmpty().values.filterNotNull().flatten().map(CampusClass::session))
    }
    val (examSchedule, nextExam) = remember(data.exams, data.terms, now) { data.examAgenda(now) }
    val priorityExam = nextExam?.start?.let { it <= now.plusHours(48) } == true
    val classes = when (agenda) {
        is HomeAgenda.Today -> agenda.classes
        is HomeAgenda.Tomorrow -> agenda.classes + listOfNotNull(agenda.next)
        else -> emptyList()
    }
    val classChanges = remember(classes, data.unreadChanges) {
        classes.associateWith { item -> data.unreadChanges.filter { it.term == item.termId && it.afterSession == item.session } }
    }
    val examChanges = data.unreadChanges.filter { nextExam != null && it.term == examSchedule?.id && it.afterExam == nextExam }
    val updates = data.unreadChanges.sortedBy { it.kind != CaptureKind.Grades }
    var selection by remember { mutableStateOf<HomeDetail?>(null) }
    var configure by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val (_, dormSnapshot) = rememberElectricitySnapshot()
    val (updateStore, updateSnapshot) = rememberReleaseUpdateSnapshot()
    val visibleUpdate = updateSnapshot.visibleUpdate
    val signal = dormSnapshot.homeSignal(now)
    val cards = orderedHomeCards(agenda, dormSnapshot.configured, signal.depleted, signal.low,
        signal.usageChange?.increased == true, priorityExam, updates.isNotEmpty(), data.pendingTimetables.isNotEmpty(),
        hasAppUpdate = visibleUpdate != null)
    val grid = rememberLazyGridState()
    val notice = model.backgroundSync.status.takeIf { it.hasNotice && !model.syncNoticeDismissed }
    val keepTop = remember(cards.first(), notice) { grid.firstVisibleItemIndex == 0 && grid.firstVisibleItemScrollOffset == 0 }
    LaunchedEffect(cards.first(), notice) {
        if (keepTop) grid.requestScrollToItem(0)
    }
    val showCourse: (CampusClass) -> Unit = { selection = HomeDetail.Course(it, classChanges[it].orEmpty()) }
    val showTimetable = {
        val day = when (agenda) {
            is HomeAgenda.Tomorrow -> today.plusDays(1)
            is HomeAgenda.Vacation -> agenda.nextStart ?: today
            else -> today
        }
        val selected = data.terms.homeTermAt(day) ?: data.terms.filter { it.monday <= day }.maxByOrNull(TimetableTerm::monday)
        model.selectTimetableWeek(selected?.id, selected?.weekAt(day)?.coerceIn(1, selected.configuredWeeks))
        open(Destination.Timetable)
    }
    val homeCanvas = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow
    val scope = rememberCoroutineScope()
    ToolkitScreen(
        title = homeDateTitle(today),
        titleContent = { HomeDateHeading(today, term?.weekAt(today)) },
        actions = {
            IconButton(onClick = { open(Destination.Standby) }, enabled = !model.busy) {
                Icon(Icons.Outlined.Aod, Destination.Standby.title)
            }
        },
        containerColor = homeCanvas,
    ) { padding ->
        HomeRefreshBox(padding, model.dormRefreshing, model.backgroundSync.status, onRefresh = {
            if (dormSnapshot.configured) model.refreshDormElectricityNow()
            scope.launch {
                val decision = model.refreshAcademicNow()
                if (!dormSnapshot.configured && !model.dormRefreshing && !model.backgroundSync.status.refreshing &&
                    decision != ManualSyncDecision.Start && decision != ManualSyncDecision.Busy) showSync()
            }
        }) { wide ->
            LazyVerticalGrid(columns = GridCells.Fixed(if (wide) 2 else 1), state = grid,
                modifier = Modifier.widthIn(max = 1120.dp).fillMaxWidth().testTag("首页内容"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = maxOf(24.dp, LocalDockSpacing.current)),
                verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (notice != null) item(key = "sync-notice", span = { GridItemSpan(maxLineSpan) }) {
                    SyncNotice(notice, { open(Destination.SyncLogin) }, showSync, model::dismissSyncNotice)
                }
                itemsIndexed(cards, key = { _, card -> card.name },
                    span = { index, _ -> GridItemSpan(if (index == 0) maxLineSpan else 1) }) { index, card ->
                    val focused = index == 0
                    Box(Modifier.testTag("首页卡片-${card.name}")) {
                        when (card) {
                            HomeCard.Electricity -> DormElectricityCard(dormSnapshot, signal, model.dormRefreshing,
                                { model.refreshDormElectricityNow() }, focused = focused) { open(Destination.DormElectricity) }
                            HomeCard.Classes -> HomeClasses(agenda, now, classChanges, courseColors, scheduleError,
                                focused, { attempt++ }, { open(Destination.Sync) }, showTimetable, showCourse)
                            HomeCard.Exam -> {
                                if (nextExam == null) ExamScheduleSummary(examSchedule) { open(Destination.Exams) }
                                else NextExam(nextExam, now, priorityExam, examChanges, focused, { open(Destination.Exams) }) {
                                    selection = HomeDetail.Examination(nextExam, examChanges)
                                }
                            }
                            HomeCard.Updates -> HomeUpdates(
                                updates,
                                focused,
                                select = { selection = HomeDetail.Update(it) },
                                openAll = { selection = HomeDetail.Updates(updates) },
                                acknowledge = {
                                    val shownIds = updates.map(AcademicChange::id)
                                    model.update({ markChangesRead(shownIds) })
                                },
                            )
                            HomeCard.AppUpdate -> visibleUpdate?.let { update ->
                                HomeAppUpdateCard(
                                    update = update,
                                    onOpen = { openProjectLink(context, model, update.url) },
                                    onDismiss = { updateStore.dismiss(update.tag) },
                                )
                            }
                            HomeCard.PendingTerm -> PendingTermsCard(
                                data.pendingTimetables, tone = if (focused) HomeCardTone.Focus else HomeCardTone.Standard,
                            ) { configure = it }
                        }
                    }
                }
            }
        }
    }
    selection?.let { detail ->
        HomeDetailSheet(detail, courseColors, model, { selection = null }, { selection = HomeDetail.Update(it) }) {
            selection = null
            open(it)
        }
    }
    data.pendingTimetables.firstOrNull { it.term == configure }?.let { pending ->
        TermSettingsDialog(null, pending.sessions.lastWeek(), pending.sessions.lastWeek(), { configure = null }, pending.term) { monday, weeks ->
            model.update({ configurePendingTerm(pending.term, monday, weeks) }) { configure = null }
        }
    }
}

@Composable
internal fun HomeRefreshBox(
    padding: PaddingValues, dormRefreshing: Boolean, syncStatus: SyncIndicatorStatus, onRefresh: () -> Unit,
    content: @Composable (wide: Boolean) -> Unit,
) {
    val refreshing = dormRefreshing || syncStatus.refreshing
    BoxWithConstraints(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
        val wide = maxWidth >= 840.dp
        PullToRefreshBox(
            isRefreshing = refreshing,
            modifier = Modifier.fillMaxSize().semantics { if (refreshing) stateDescription = "正在刷新首页" },
            contentAlignment = Alignment.TopCenter,
            onRefresh = onRefresh,
        ) { content(wide) }
    }
}

@Composable
internal fun PendingTermsCard(
    terms: List<PendingTimetable>,
    modifier: Modifier = Modifier,
    tone: HomeCardTone = HomeCardTone.Standard,
    configure: (String) -> Unit,
) {
    HomeCardSurface(tone, modifier) {
        HomeSummaryCardHeader(Icons.Rounded.CalendarMonth, "待设置学期", onTintedSurface = tone.isTinted)
        for (pending in terms) {
            Text(pending.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            FilledTonalButton(
                onClick = { configure(pending.term) },
                modifier = Modifier.semantics { contentDescription = "设置${pending.label}开学日期" },
            ) { Text("设置开学日期") }
        }
    }
}

@Composable
private fun HomeAppUpdateCard(
    update: ReleaseUpdate.Available,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    HomeCardSurface(HomeCardTone.Standard, modifier = Modifier.testTag("应用更新卡片")) {
        HomeSummaryCardHeader(
            Icons.Rounded.SystemUpdate,
            "发现新版本",
            badge = { StatusPill("v${update.version}", Meaning.Info) },
        )
        Text(
            "${BuildConfig.VERSION_NAME} → ${update.version}",
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold),
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(onClick = onOpen) { Text("查看更新") }
            TextButton(onClick = onDismiss) { Text("忽略此版本") }
        }
    }
}

@Composable
internal fun HomeSummaryCardHeader(
    icon: ImageVector,
    label: String,
    accent: Color = MaterialTheme.colorScheme.primary,
    loading: Boolean = false,
    onTintedSurface: Boolean = false,
    badge: (@Composable () -> Unit)? = null,
) {
    val content = LocalContentColor.current
    FlowRow(
        Modifier.fillMaxWidth(),
        itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.padding(end = if (badge != null) 10.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = if (onTintedSurface) content.copy(alpha = 0.12f) else accent.copy(alpha = 0.12f),
                modifier = Modifier.size(30.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(17.dp), tint = if (onTintedSurface) content else accent)
                }
            }
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = if (onTintedSurface) content.copy(alpha = 0.84f) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (loading) {
                CircularProgressIndicator(
                    Modifier.size(13.dp).semantics { contentDescription = "正在刷新$label" },
                    strokeWidth = 1.8.dp,
                    color = if (onTintedSurface) content else MaterialTheme.colorScheme.primary,
                )
            }
        }
        badge?.invoke()
    }
}

@Composable
private fun HomeClasses(
    agenda: HomeAgenda?, now: LocalDateTime, changes: Map<CampusClass, List<AcademicChange>>,
    courseColors: Map<String, Int>, error: String?, focused: Boolean, retry: () -> Unit, sync: () -> Unit, timetable: () -> Unit,
    details: (CampusClass) -> Unit,
) {
    if (error != null) {
        HomeCardSurface {
            Text(error, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = retry) { Text("重新读取课表") }
        }
        return
    }
    when (agenda) {
        null -> HomeCardSurface { HomeSummaryCardHeader(Icons.Rounded.AccessTime, "正在读取课表", loading = true) }
        HomeAgenda.ClassesFinished -> Unit
        HomeAgenda.Missing -> EmptyStateCard("尚未同步课表", "同步后可查看上课时间和地点。", Icons.Rounded.School) {
            Button(onClick = sync, modifier = Modifier.fillMaxWidth()) { Text("同步教务数据") }
        }
        is HomeAgenda.Vacation -> HomeCardSurface(onClick = timetable) {
            HomeSummaryCardHeader(Icons.Rounded.CalendarMonth, "假期中")
            val label = if (agenda.termEnded) "本学期课程已结束" else "新学期即将开始"
            val start = agenda.nextStart?.let { "${it.format(shortDate)}开学" }
            Text(listOfNotNull(label, start).joinToString(" · "), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
        }
        is HomeAgenda.Today -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val first = agenda.classes.first()
            val color = TimetablePalette.colors(courseColors[first.session.name] ?: 0).container
            UpcomingClassCard(first, now, changes[first].orEmpty(), color, focused) { details(first) }
            if (agenda.classes.size > 1) HomeCardSurface {
                HomeSummaryCardHeader(
                    Icons.Rounded.CalendarMonth,
                    "今日剩余课次",
                    badge = {
                        TextButton(onClick = timetable, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                            Text("查看课表")
                        }
                    },
                )
                ClassRows(agenda.classes.drop(1), changes, courseColors, details)
            }
        }
        is HomeAgenda.Tomorrow -> TomorrowClassesCard(agenda, changes, courseColors, focused, timetable, details)
    }
}

private fun CampusClass.dayPeriod() = when (session.start) {
    in 1..5 -> "上午"
    in 6..10 -> "下午"
    else -> "晚上"
}

@Composable
private fun TomorrowClassesCard(
    agenda: HomeAgenda.Tomorrow,
    changes: Map<CampusClass, List<AcademicChange>>,
    courseColors: Map<String, Int>,
    focused: Boolean,
    timetable: () -> Unit,
    details: (CampusClass) -> Unit,
) {
    val single = agenda.classes.singleOrNull()
    val badge = when {
        single != null -> single.dayPeriod()
        agenda.classes.isNotEmpty() -> "${agenda.classes.size} 个课次"
        else -> null
    }
    val tone = if (focused && agenda.classes.isNotEmpty()) HomeCardTone.Focus else HomeCardTone.Standard
    val content = LocalContentColor.current
    HomeCardSurface(
        tone = tone,
        onClick = single?.let { item -> { details(item) } },
        modifier = if (single == null) Modifier else Modifier.semantics { contentDescription = "查看${single.session.name}课次详情" },
    ) {
        HomeSummaryCardHeader(Icons.Rounded.CalendarMonth, "明日课程",
            onTintedSurface = tone.isTinted,
            badge = badge?.let { label -> { StatusPill(label, Meaning.Info, onTintedSurface = tone.isTinted) } })
        when {
            single != null -> {
                val session = single.session
                val courseColor = TimetablePalette.colors(courseColors[session.name] ?: 0).container
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.width(4.dp).height(24.dp).clip(CircleShape).background(courseColor))
                    Text(session.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
                IconLine(Icons.Rounded.AccessTime, session.timeText)
                if (session.location.isNotBlank()) IconLine(Icons.Rounded.LocationOn, session.location)
                AttachedChangeSummary(changes[single].orEmpty())
            }
            agenda.classes.isEmpty() -> {
                Text("明天无课", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                agenda.next?.let { next ->
                    Text("下次上课 · ${homeDateTitle(next.date)}", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TomorrowCourseRow(
                        next,
                        changes[next].orEmpty(),
                        TimetablePalette.colors(courseColors[next.session.name] ?: 0).container,
                        tone.isTinted,
                    ) { details(next) }
                }
            }
            else -> for ((period, courses) in agenda.classes.groupBy(CampusClass::dayPeriod)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        period,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (tone.isTinted) LocalContentColor.current.copy(alpha = 0.86f) else MaterialTheme.colorScheme.primary,
                    )
                    for (item in courses) TomorrowCourseRow(
                        item,
                        changes[item].orEmpty(),
                        TimetablePalette.colors(courseColors[item.session.name] ?: 0).container,
                        tone.isTinted,
                    ) { details(item) }
                }
            }
        }
        TextButton(
            onClick = timetable,
            colors = if (tone.isTinted) ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)
            else ButtonDefaults.textButtonColors(),
        ) { Text("查看课表") }
    }
}

@Composable
private fun TomorrowCourseRow(
    item: CampusClass,
    changes: List<AcademicChange>,
    courseColor: Color,
    onTintedSurface: Boolean,
    open: () -> Unit,
) {
    val session = item.session
    val scheme = MaterialTheme.colorScheme
    val content = LocalContentColor.current
    Surface(
        onClick = open,
        shape = MaterialTheme.shapes.small,
        color = if (onTintedSurface) content.copy(alpha = 0.09f) else scheme.surfaceContainerLow,
        modifier = Modifier.semantics { contentDescription = "查看${session.name}课次详情" },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(courseColor))
                Text(session.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    session.timeText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = if (onTintedSurface) content.copy(alpha = 0.78f) else scheme.onSurfaceVariant,
                )
                if (session.location.isNotBlank()) Text(
                    session.location,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (onTintedSurface) content.copy(alpha = 0.78f) else scheme.onSurfaceVariant,
                )
            }
            AttachedChangeSummary(changes)
        }
    }
}

@Composable
private fun UpcomingClassCard(
    item: CampusClass,
    now: LocalDateTime,
    changes: List<AcademicChange>,
    courseColor: Color,
    focused: Boolean,
    open: () -> Unit,
) {
    val session = item.session
    val active = now >= item.starts
    val remaining = Duration.between(now, if (active) item.ends else item.starts).seconds.coerceAtLeast(0)
    val minutes = (remaining + 59) / 60
    val countdown = when {
        minutes < 60 -> "$minutes 分钟"
        minutes < 1440 -> "${minutes / 60} 小时 ${minutes % 60} 分钟"
        else -> "${minutes / 1440} 天 ${minutes / 60 % 24} 小时"
    }
    val tone = if (focused) HomeCardTone.Focus else HomeCardTone.Standard
    val content = LocalContentColor.current
    HomeCardSurface(
        tone = tone,
        onClick = open,
        modifier = Modifier.semantics { contentDescription = "查看${session.name}课次详情" },
    ) {
        HomeSummaryCardHeader(
            icon = Icons.Rounded.AccessTime,
            label = if (active) "正在上课 · 剩余 $countdown" else "下一节课 · $countdown 后开始",
            onTintedSurface = tone.isTinted,
            badge = session.teachingType?.let { type ->
                { StatusPill(type.label, Meaning.Info, onTintedSurface = tone.isTinted) }
            },
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.width(4.dp).height(26.dp).clip(CircleShape).background(courseColor))
            Text(session.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        AttachedChangeSummary(changes)
        if (active) {
            val total = Duration.between(item.starts, item.ends).seconds.coerceAtLeast(1)
            AnimatedProgress(
                value = Duration.between(item.starts, now).seconds.toFloat() / total,
                label = "当前课次进度",
                color = if (tone.isTinted) content else MaterialTheme.colorScheme.primary,
                trackColor = if (tone.isTinted) content.copy(alpha = 0.16f) else ProgressIndicatorDefaults.linearTrackColor,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HomeMetaChip(Icons.Rounded.AccessTime, "${item.date.format(shortDate)} · ${session.timeText}", tone.isTinted)
            if (session.location.isNotBlank()) HomeMetaChip(Icons.Rounded.LocationOn, session.location, tone.isTinted)
            if (session.teacher.isNotBlank()) HomeMetaChip(Icons.Rounded.Person, session.teacher, tone.isTinted)
        }
    }
}

@Composable
private fun ClassRows(items: List<CampusClass>, changes: Map<CampusClass, List<AcademicChange>>,
    courseColors: Map<String, Int>, details: (CampusClass) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEachIndexed { index, item ->
            val session = item.session
            val colors = TimetablePalette.colors(courseColors[session.name] ?: 0)
            Surface(onClick = { details(item) }, shape = MaterialTheme.shapes.small, color = Color.Transparent,
                modifier = Modifier.semantics { contentDescription = "查看${session.name}课次详情" }) {
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(
                        Modifier.fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(Modifier.padding(top = 4.dp).size(9.dp).background(colors.container, CircleShape))
                        if (index < items.lastIndex) {
                            Box(Modifier.weight(1f).width(2.5.dp).background(colors.container.copy(alpha = 0.32f), CircleShape))
                        }
                    }
                    Column {
                        Text(session.timeText, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                        Text(session.name, style = MaterialTheme.typography.titleSmall)
                        if (session.location.isNotBlank()) Text(session.location, style = MaterialTheme.typography.bodySmall)
                        AttachedChangeSummary(changes[item].orEmpty())
                    }
                }
            }
        }
    }
}

@Composable
private fun ExamScheduleSummary(schedule: ExamSchedule?, open: () -> Unit) {
    val pendingCount = schedule?.exams.orEmpty().count { it.start == null }
    HomeCardSurface(onClick = open, modifier = Modifier.semantics { contentDescription = "查看完整考表" }) {
        HomeSummaryCardHeader(Icons.Rounded.CalendarMonth, "考试安排") {
            StatusPill("查看考表", Meaning.Neutral)
        }
        val message = when {
            schedule == null -> "尚未同步考表"
            pendingCount > 0 -> "$pendingCount 场考试时间待定"
            else -> "暂无待考安排"
        }
        Text(message, style = MaterialTheme.typography.titleMedium)
        if (pendingCount > 0 && schedule != null) {
            Text(schedule.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NextExam(
    exam: Exam,
    now: LocalDateTime,
    priority: Boolean,
    changes: List<AcademicChange>,
    focused: Boolean,
    schedule: () -> Unit,
    details: () -> Unit,
) {
    val start = checkNotNull(exam.start)
    val today = now.toLocalDate()
    val days = ChronoUnit.DAYS.between(today, start.toLocalDate()).coerceAtLeast(0)
    val statusTone = if (days == 0L) Meaning.Danger else if (priority) Meaning.Warning else Meaning.Info
    val cardTone = when {
        days == 0L -> HomeCardTone.AlertDanger
        priority && focused -> HomeCardTone.AlertWarning
        focused -> HomeCardTone.Focus
        else -> HomeCardTone.Standard
    }
    HomeCardSurface(
        tone = cardTone,
        onClick = details,
        modifier = Modifier.semantics { contentDescription = "查看${exam.name}考试详情" },
    ) {
        HomeSummaryCardHeader(
            icon = Icons.Rounded.CalendarMonth,
            label = "最近一场考试",
            accent = if (days == 0L || priority) statusTone.colors().accent else MaterialTheme.colorScheme.primary,
            onTintedSurface = cardTone.isTinted,
            badge = exam.method.takeIf(String::isNotBlank)?.let { method ->
                { StatusPill(method, Meaning.Neutral, onTintedSurface = cardTone.isTinted) }
            },
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(exam.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                IconLine(Icons.Rounded.AccessTime, "${relativeDate(start, today)}–${exam.end?.format(shortTime).orEmpty()}")
                if (exam.location.isNotBlank()) IconLine(Icons.Rounded.LocationOn, exam.location)
            }
            ExamCountdownTile(now >= start, days, statusTone, cardTone.isTinted)
        }
        AttachedChangeSummary(changes)
        TextButton(
            onClick = schedule,
            colors = if (cardTone.isTinted) ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)
            else ButtonDefaults.textButtonColors(),
            modifier = Modifier.semantics { contentDescription = "查看完整考表" },
        ) { Text("查看完整考表") }
    }
}

@Composable
private fun ExamCountdownTile(inProgress: Boolean, days: Long, tone: Meaning, onTintedSurface: Boolean) {
    when {
        inProgress -> CountdownTile("进行中", tone = tone, onTintedSurface = onTintedSurface)
        days <= 1L -> CountdownTile(examCountdown(days), caption = "开考", tone = tone, onTintedSurface = onTintedSurface)
        else -> CountdownTile(days.toString(), caption = "天后", largeNumber = true, tone = tone, onTintedSurface = onTintedSurface)
    }
}

private fun examCountdown(days: Long) = when (days) {
    0L -> "今天"
    1L -> "明天"
    else -> "$days 天"
}

@Composable
internal fun ExamsScreen(
    data: ToolkitData,
    model: ToolkitModel,
    open: (Destination) -> Unit,
    back: () -> Unit,
) {
    var choice by rememberSaveable { mutableStateOf<String?>(null) }
    var pick by rememberSaveable { mutableStateOf(false) }
    var tool by rememberSaveable { mutableStateOf<ExamTool?>(null) }
    var expandPast by rememberSaveable(choice) { mutableStateOf(false) }
    val now by produceState(LocalDateTime.now(campusZone)) {
        while (true) {
            delay(30_000)
            value = LocalDateTime.now(campusZone)
        }
    }
    val schedule = remember(data.exams, data.terms, choice, now) {
        data.exams.firstOrNull { it.id == choice } ?: data.examAgenda(now).schedule
    }
    val today = now.toLocalDate()
    val exams = schedule?.exams.orEmpty().sortedBy { it.start ?: LocalDateTime.MAX }
    val upcoming = exams.filter { it.scheduled && it.end?.isAfter(now) == true }
    val past = exams.filter { it.scheduled && it.end?.let { end -> end <= now } == true }
    val pending = exams.filterNot(Exam::scheduled)
    var preselected by rememberSaveable(schedule?.id, schedule?.exams) { mutableStateOf<List<Int>?>(null) }
    if (tool != null && schedule != null && exams.isNotEmpty()) {
        val close: () -> Unit = { tool = if (tool == ExamTool.WeekShare) ExamTool.Week else null }
        BackHandler(onBack = close)
        key(schedule.id, schedule.exams) {
            val holder = rememberSaveableStateHolder()
            when (tool) {
                ExamTool.Week -> holder.SaveableStateProvider("week") {
                    ExamWeekScreen(schedule, data, model, now, close) { monday ->
                        preselected = monday?.let {
                            exams.indices.filter { i -> exams[i].scheduled && exams[i].start?.toLocalDate()?.monday() == monday }
                        }
                        tool = ExamTool.WeekShare
                    }
                }
                ExamTool.Share, ExamTool.WeekShare, ExamTool.SingleShare -> ExamShareScreen(
                    schedule, exams, model, preselected, tool == ExamTool.SingleShare, close)
                null -> Unit
            }
        }
        return
    }
    ToolkitScreen("考表", back, actions = {
        IconButton(onClick = { open(Destination.CaptureExams) }) { Icon(Icons.Rounded.Sync, "同步考表") }
    }) { padding ->
        Content(padding, modifier = Modifier.testTag("考表内容")) {
            if (schedule == null) item {
                EmptyStateCard("暂无考表", "同步后可查看考试时间与地点。", Icons.Rounded.CalendarMonth) {
                    Button(onClick = { open(Destination.CaptureExams) }) { Text("同步考表") }
                }
            } else {
                item {
                    ToolkitCard(onClick = if (data.exams.size > 1) ({ pick = true }) else null) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(schedule.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            if (data.exams.size > 1) Icon(Icons.Rounded.KeyboardArrowDown, "切换考表学期")
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            StatusPill("即将 ${upcoming.size} 场", Meaning.Info)
                            if (pending.isNotEmpty()) StatusPill("待定 ${pending.size} 场", Meaning.Info)
                            StatusPill("已结束 ${past.size} 场")
                            Text("同步于 ${instantLabel(schedule.checkedAt)}", Modifier.align(Alignment.CenterVertically),
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                if (exams.isEmpty()) item { Text("本学期暂无考试安排") } else item {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudyAction("考试周", Icons.Rounded.DateRange, Modifier.weight(1f)) {
                            choice = schedule.id
                            tool = ExamTool.Week
                        }
                        StudyAction("分享考表", Icons.Rounded.Share, Modifier.weight(1f)) {
                            choice = schedule.id
                            preselected = null
                            tool = ExamTool.Share
                        }
                    }
                }
                val shareExam: (Exam) -> Unit = { exam ->
                    choice = schedule.id
                    preselected = listOf(exams.indexOf(exam))
                    tool = ExamTool.SingleShare
                }
                for ((label, rows) in listOf("即将考试" to upcoming, "时间待定" to pending)) {
                    if (rows.isEmpty()) continue
                    item { Heading(label) }
                    items(rows.size) { index ->
                        ExamCard(rows[index], today, shareExam)
                    }
                }
                if (past.isNotEmpty()) {
                    item {
                        val arrowRotation by animateFloatAsState(if (expandPast) 180f else 0f, label = "考表展开箭头")
                        TextButton(onClick = { expandPast = !expandPast }) {
                            Text("已结束 · ${past.size} 场")
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                if (expandPast) "收起已结束考试" else "展开已结束考试",
                                Modifier.rotate(arrowRotation),
                            )
                        }
                    }
                    if (expandPast) items(past.size) { index -> ExamCard(past[past.lastIndex - index], today, shareExam, ended = true) }
                }
            }
        }
    }
    if (pick) ToolkitPickerSheet("切换考表学期", data.exams, ExamSchedule::label, { pick = false }, current = schedule) {
        choice = it.id
        pick = false
    }
}

private enum class ExamTool { Week, Share, WeekShare, SingleShare }

@Composable
private fun ExamCard(exam: Exam, today: LocalDate, share: (Exam) -> Unit, ended: Boolean = false) {
    val start = exam.start
    val days = start?.let { ChronoUnit.DAYS.between(today, it.toLocalDate()).coerceAtLeast(0) }
    val tone = when (days) {
        null -> Meaning.Neutral
        0L -> Meaning.Danger
        in 1L..3L -> Meaning.Warning
        else -> Meaning.Info
    }
    ToolkitCard(Modifier.alpha(if (ended) 0.72f else 1f)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(exam.name, style = MaterialTheme.typography.titleMedium)
                if (exam.method.isNotBlank()) StatusPill(exam.method, Meaning.Neutral)
                if (exam.examName.isNotBlank()) Text(exam.examName, style = MaterialTheme.typography.labelMedium)
                if (start != null) IconLine(Icons.Rounded.AccessTime, "${relativeDate(start, today)}–${exam.end?.format(shortTime).orEmpty()}")
                IconLine(Icons.Rounded.LocationOn, exam.location.ifBlank { "考场待定" })
            }
            Column(horizontalAlignment = Alignment.End) {
                if (!ended && days != null) {
                    val colors = tone.colors()
                    Surface(shape = MaterialTheme.shapes.small, color = colors.container, contentColor = colors.onContainer) {
                        Text(examCountdown(days), Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.titleSmall)
                    }
                } else if (!ended) StatusPill("时间待定")
                IconButton({ share(exam) }) {
                    Icon(Icons.Rounded.Share, "分享${exam.name}考试", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (exam.note.isNotBlank()) Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            IconLine(Icons.AutoMirrored.Rounded.Notes, exam.note, Modifier.fillMaxWidth().padding(10.dp))
        }
    }
}
