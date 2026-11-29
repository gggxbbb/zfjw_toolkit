package icu.gxb.xzhmu_toolkit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Duration
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val shortTime = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val shortDate = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA)
internal fun homeDateTitle(date: LocalDate) = "${date.format(shortDate)} · ${weekdays[date.dayOfWeek.value - 1]}"

private fun relativeDate(date: LocalDateTime, today: LocalDate): String {
    val day = when (date.toLocalDate()) {
        today -> "今天"
        today.plusDays(1) -> "明天"
        else -> date.format(shortDate)
    }
    return "$day ${date.format(shortTime)}"
}

private data class CampusClass(val date: LocalDate, val session: ClassSession) {
    val starts = session.startsOn(date)
    val ends = session.endsOn(date)
}

@Composable
internal fun HomeScreen(data: ToolkitData, model: ToolkitModel, open: (Destination) -> Unit) {
    val now by produceState(LocalDateTime.now(campusZone)) {
        while (true) {
            delay(15_000)
            value = LocalDateTime.now(campusZone)
        }
    }
    val today = now.toLocalDate()
    val term = data.terms.firstOrNull { it.weekAt(today) in 1..it.weeks }
    val recent by produceState(emptyList<TimetableVersion>(), data, term) {
        value = if (term != null) {
            try {
                model.store.recentTimetables(term.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                model.message(error.message ?: "课表加载失败")
                emptyList()
            }
        } else emptyList()
    }
    val upcomingClasses = remember(term, recent, today) {
        if (term == null) emptyList() else recent.firstOrNull()?.sessions.orEmpty().map {
            CampusClass(term.dateFor(it.week, it.day), it)
        }.filter { it.date in today..today.plusDays(7) }.sortedBy(CampusClass::starts)
    }
    val nextClass = upcomingClasses.firstOrNull { it.ends > now }
    val courseColors = remember(recent) { courseColorOrder(recent.firstOrNull()?.sessions.orEmpty()) }
    val nextExam = data.exams.flatMap(ExamSchedule::exams).filter { it.end?.let { end -> end > now } == true }
        .minByOrNull { checkNotNull(it.start) }
    val priorityExam = nextExam?.start?.let { it <= now.plusHours(48) } == true
    val courseChanges = remember(term, recent, today) {
        if (term == null || recent.size < 2) emptyList() else {
            diffTimetable(recent[1].sessions, recent[0].sessions).filter { change ->
                listOfNotNull(change.before, change.after).any {
                    term.dateFor(it.week, it.day) in today..today.plusDays(7)
                }
            }
        }
    }
    val remainingToday = upcomingClasses.filter { it !== nextClass && it.date == today && it.ends > now }
    val hasSchoolData = data.stats != null || data.plan != null || data.terms.isNotEmpty() || data.exams.isNotEmpty()
    var course by remember { mutableStateOf<ClassSession?>(null) }
    var dismissedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    val pending = model.pendingSync
    val (_, dormSnapshot) = rememberElectricitySnapshot()
    val showDormAlert = dormSnapshot.configured && dormSnapshot.alert.hasAlert
    val focus: @Composable () -> Unit = {
        nextClass?.let { UpcomingClassCard(it, now) { course = it.session } }
        if (remainingToday.isNotEmpty()) {
            TodayTimeline(remainingToday, courseColors, { open(Destination.Timetable) }) { course = it }
        }
        if (nextClass == null && term != null) {
            ToolkitCard(onClick = { open(Destination.Timetable) }) {
                HomeSummaryCardHeader(Icons.Rounded.AccessTime, "近期课程") {
                    StatusPill("查看课表", Meaning.Neutral)
                }
                Text("未来七天暂无课次", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    val examEntry: @Composable () -> Unit = {
        if (nextExam != null) NextExam(nextExam, today, priorityExam) { open(Destination.Exams) }
        else ToolkitCard(
            onClick = { open(Destination.Exams) },
            modifier = Modifier.semantics { contentDescription = "查看完整考表" },
        ) {
            HomeSummaryCardHeader(Icons.Rounded.CalendarMonth, "最近一场考试") {
                StatusPill(if (data.exams.isEmpty()) "去同步" else "查看全部", Meaning.Neutral)
            }
            Text(
                if (data.exams.isEmpty()) "尚未同步考表" else "暂无待考安排",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
    val overview: @Composable () -> Unit = {
        examEntry()
        if (dormSnapshot.configured && !showDormAlert) {
            DormElectricityCard(model.dormRefreshing, { model.refreshDormElectricityNow() }) {
                open(Destination.DormElectricity)
            }
        }
        if (courseChanges.isNotEmpty()) {
            ToolkitCard {
                Text("未来七天的课表变动", style = MaterialTheme.typography.titleMedium)
                for (change in courseChanges.take(3)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusPill(change.action, change.meaning)
                        Text(change.course.name, style = MaterialTheme.typography.titleSmall)
                    }
                    change.details.firstOrNull()?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                TextButton(onClick = { open(Destination.Timetable) }) { Text("查看课表") }
            }
        }
        data.stats?.let { stats ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeGpaTile("总 GPA", stats.all.gpa, data.goals.getValue(Goal.TotalTarget), Modifier.weight(1f)) {
                    open(Destination.Grades)
                }
                HomeGpaTile("学位 GPA", stats.degree.gpa, data.goals.getValue(Goal.DegreeTarget), Modifier.weight(1f)) {
                    open(Destination.Grades)
                }
            }
            if (stats.failing.isNotEmpty()) {
                val danger = Meaning.Danger.colors()
                Surface(
                    onClick = { open(Destination.Grades) },
                    shape = CircleShape,
                    color = danger.container,
                    contentColor = danger.onContainer,
                    modifier = Modifier.semantics { contentDescription = "${stats.failing.size} 门课程未通过，查看成绩" },
                ) {
                    Row(
                        Modifier.padding(horizontal = statusPillHorizontalPadding, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${stats.failing.size} 门课程未通过", style = MaterialTheme.typography.labelMedium)
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp))
                    }
                }
            }
        }
    }
    ToolkitScreen(
        title = homeDateTitle(today),
        titleBadge = { term?.let { StatusPill("第 ${it.weekAt(today)} 周", Meaning.Info) } },
    ) { padding ->
        BoxWithConstraints {
            val wide = maxWidth >= 840.dp
            Content(padding, maxWidth = if (wide) 1120.dp else 840.dp, modifier = Modifier.testTag("首页内容")) {
                if (pending != null) item {
                    PendingSyncNotice(pending, dismissedAt != pending.capturedAt,
                        { dismissedAt = pending.capturedAt }, { open(Destination.SyncReview) })
                }
                if (showDormAlert) item {
                    DormElectricityCard(model.dormRefreshing, { model.refreshDormElectricityNow() }) {
                        open(Destination.DormElectricity)
                    }
                }
                if (!hasSchoolData) item {
                    EmptyStateCard("连接数字徐医", "登录后可在这里查看自己的教务数据。", Icons.Rounded.School,
                        preview = { Text("离线课表 · 考表倒计时 · 绩点分析", style = MaterialTheme.typography.labelMedium) }) {
                        Button(onClick = { open(Destination.Sync) }, modifier = Modifier.fillMaxWidth()) { Text("同步教务数据") }
                    }
                }
                if (!hasSchoolData) {
                    if (dormSnapshot.configured && !showDormAlert) item {
                        DormElectricityCard(model.dormRefreshing, { model.refreshDormElectricityNow() }) {
                            open(Destination.DormElectricity)
                        }
                    }
                    item { examEntry() }
                } else {
                    if (wide) item {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { focus() }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { overview() }
                        }
                    } else {
                        item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { focus() } }
                        item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { overview() } }
                    }
                }
            }
        }
    }
    course?.let { SessionDetails(it, colorIndex = courseColors[it.name] ?: 0) { course = null } }
}

@Composable
internal fun HomeSummaryCardHeader(
    icon: ImageVector,
    label: String,
    accent: Color = MaterialTheme.colorScheme.primary,
    loading: Boolean = false,
    badge: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = accent)
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (loading) {
                CircularProgressIndicator(
                    Modifier.size(13.dp).semantics { contentDescription = "正在刷新$label" },
                    strokeWidth = 1.8.dp,
                )
            }
        }
        badge?.invoke()
    }
}

@Composable
private fun UpcomingClassCard(item: CampusClass, now: LocalDateTime, open: () -> Unit) {
    val session = item.session
    val active = now >= item.starts
    val remaining = Duration.between(now, if (active) item.ends else item.starts).seconds.coerceAtLeast(0)
    val minutes = (remaining + 59) / 60
    val countdown = when {
        minutes < 60 -> "$minutes 分钟"
        minutes < 1440 -> "${minutes / 60} 小时 ${minutes % 60} 分钟"
        else -> "${minutes / 1440} 天 ${minutes / 60 % 24} 小时"
    }
    ToolkitCard(
        onClick = open,
        modifier = Modifier.semantics { contentDescription = "查看${session.name}课次详情" },
    ) {
        HomeSummaryCardHeader(
            icon = Icons.Rounded.AccessTime,
            label = if (active) "正在上课 · 剩余 $countdown" else "下一节课 · $countdown 后开始",
            badge = session.teachingType?.let { type -> { StatusPill(type.label, Meaning.Info) } },
        )
        Text(session.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (active) {
            val total = Duration.between(item.starts, item.ends).seconds.coerceAtLeast(1)
            AnimatedProgress(Duration.between(item.starts, now).seconds.toFloat() / total, "当前课次进度")
        }
        IconLine(Icons.Rounded.AccessTime, "${item.date.format(shortDate)} · ${session.timeText}")
        if (session.location.isNotBlank() || session.teacher.isNotBlank()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (session.location.isNotBlank()) IconLine(Icons.Rounded.LocationOn, session.location)
                if (session.teacher.isNotBlank()) IconLine(Icons.Rounded.Person, session.teacher)
            }
        }
    }
}

@Composable
private fun TodayTimeline(items: List<CampusClass>, courseColors: Map<String, Int>, open: () -> Unit, details: (ClassSession) -> Unit) {
    ToolkitCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("今日剩余课次", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = open) { Text("查看课表") }
        }
        items.forEachIndexed { index, item ->
            val session = item.session
            val colors = TimetablePalette.colors(courseColors[session.name] ?: 0)
            Surface(onClick = { details(session) }, shape = MaterialTheme.shapes.small, color = Color.Transparent) {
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
                    }
                }
            }
        }
    }
}

@Composable
private fun NextExam(exam: Exam, today: LocalDate, priority: Boolean, open: () -> Unit) {
    val start = checkNotNull(exam.start)
    val days = ChronoUnit.DAYS.between(today, start.toLocalDate()).coerceAtLeast(0)
    val tone = if (days == 0L) Meaning.Danger else if (priority) Meaning.Warning else Meaning.Info
    ToolkitCard(onClick = open, modifier = Modifier.semantics { contentDescription = "查看完整考表" }) {
        HomeSummaryCardHeader(
            icon = Icons.Rounded.CalendarMonth,
            label = "最近一场考试",
            accent = if (days == 0L || priority) tone.colors().accent else MaterialTheme.colorScheme.primary,
            badge = { StatusPill(examCountdown(days), tone) },
        )
        Text(exam.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        IconLine(Icons.Rounded.AccessTime, "${relativeDate(start, today)}–${exam.end?.format(shortTime).orEmpty()}")
        if (exam.location.isNotBlank()) IconLine(Icons.Rounded.LocationOn, exam.location)
    }
}

private fun examCountdown(days: Long) = when (days) {
    0L -> "今天"
    1L -> "明天"
    else -> "$days 天"
}

@Composable
private fun HomeGpaTile(label: String, gpa: Double?, target: Double, modifier: Modifier, open: () -> Unit) {
    BentoStatTile(label, display(gpa), Icons.AutoMirrored.Rounded.TrendingUp, modifier, onClick = open, badge = {
        if (gpa != null) StatusPill(gpaDifference(gpa, target), if (gpa >= target) Meaning.Success else Meaning.Warning)
    }) {
        if (gpa != null && target > 0) AnimatedProgress((gpa / target).toFloat(), "$label 达成进度")
    }
}

@Composable
internal fun ExamsScreen(
    data: ToolkitData,
    open: (Destination) -> Unit,
    back: () -> Unit,
) {
    var choice by rememberSaveable { mutableStateOf<String?>(null) }
    var pick by rememberSaveable { mutableStateOf(false) }
    var expandPast by rememberSaveable(choice) { mutableStateOf(false) }
    val schedule = data.exams.firstOrNull { it.id == choice } ?: data.exams.firstOrNull()
    val now by produceState(LocalDateTime.now(campusZone)) {
        while (true) {
            delay(30_000)
            value = LocalDateTime.now(campusZone)
        }
    }
    val today = now.toLocalDate()
    val exams = schedule?.exams.orEmpty().sortedBy { it.start ?: LocalDateTime.MAX }
    val upcoming = exams.filter { it.end?.isAfter(now) == true }
    val past = exams.filter { it.end?.let { end -> end <= now } == true }
    val pending = exams.filter { it.start == null }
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
                            StatusPill("已结束 ${past.size} 场")
                            Text("同步于 ${instantLabel(schedule.checkedAt)}", Modifier.align(Alignment.CenterVertically),
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                if (exams.isEmpty()) item { Text("本学期暂无考试安排") }
                for ((label, rows) in listOf("即将考试" to upcoming, "时间待定" to pending)) {
                    if (rows.isEmpty()) continue
                    item { Heading(label) }
                    items(rows.size) { index ->
                        ExamCard(rows[index], today)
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
                    if (expandPast) items(past.size) { index -> ExamCard(past[past.lastIndex - index], today, ended = true) }
                }
            }
        }
    }
    if (pick) ToolkitPickerSheet("切换考表学期", data.exams, ExamSchedule::label, { pick = false }, current = schedule) {
        choice = it.id
        pick = false
    }
}

@Composable
private fun ExamCard(exam: Exam, today: LocalDate, ended: Boolean = false) {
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
            if (!ended && days != null) {
                val colors = tone.colors()
                Surface(shape = MaterialTheme.shapes.small, color = colors.container, contentColor = colors.onContainer) {
                    Text(examCountdown(days), Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.titleSmall)
                }
            } else if (!ended) StatusPill("时间待定")
        }
        if (exam.note.isNotBlank()) Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            IconLine(Icons.AutoMirrored.Rounded.Notes, exam.note, Modifier.fillMaxWidth().padding(10.dp))
        }
    }
}
