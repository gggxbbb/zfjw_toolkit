package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalDateTime

@Composable
internal fun ExamWeekScreen(
    schedule: ExamSchedule, data: ToolkitData, model: ToolkitModel, now: LocalDateTime,
    back: () -> Unit, share: (LocalDate?) -> Unit,
) {
    val term = data.terms.firstOrNull { it.id == schedule.id }
    val exams = remember(schedule) { schedule.exams.filter(Exam::scheduled).sortedBy(Exam::start) }
    val pending = schedule.exams.filterNot(Exam::scheduled)
    val weeks = remember(exams) { exams.map { checkNotNull(it.start).toLocalDate().monday() }.distinct() }
    val nearest = exams.firstOrNull { checkNotNull(it.end) > now } ?: exams.lastOrNull()
    var index by rememberSaveable(weeks) { mutableIntStateOf(weeks.indexOf(nearest?.start?.toLocalDate()?.monday())) }
    val list = rememberLazyListState()
    var details by remember { mutableStateOf<Exam?>(null) }
    ToolkitScreen("考试周", back, actions = {
        IconButton({ share(weeks.getOrNull(index)) }) { Icon(Icons.Rounded.Share, "分享考表") }
    }) { padding ->
        WithSchedule(term, model) { version ->
            val classes = remember(term, version) { if (term != null && version != null) term.homeClasses(version) else emptyList() }
            Content(padding, modifier = Modifier.testTag("考试周内容"), state = list) {
                item { Heading(schedule.label) }
                if (index in weeks.indices) {
                    val monday = weeks[index]
                    val days = examDays(monday, exams, classes)
                    item {
                        ExamWeekBody(days, exams, now, version != null, index, weeks.size,
                            { index = it; list.requestScrollToItem(0) }, { details = it })
                    }
                }
                if (pending.isNotEmpty()) {
                    item { Heading("时间待定 · ${pending.size} 场") }
                    items(pending) { exam ->
                        ToolkitCard(onClick = { details = exam }) {
                            Text(exam.name, style = MaterialTheme.typography.titleMedium)
                            SecondaryText(exam.location.ifBlank { "考场待定" })
                            if (exam.time.isNotBlank()) SecondaryText(exam.time)
                        }
                    }
                }
            }
        }
    }
    details?.let { ExamDetails(it, { details = null }, fullSchedule = back) }
}

@Composable
private fun ExamWeekBody(
    days: List<ExamDay>, exams: List<Exam>, now: LocalDateTime, hasTimetable: Boolean,
    weekIndex: Int, weekCount: Int, selectWeek: (Int) -> Unit, show: (Exam) -> Unit,
) {
    val first = days.first().date
    val last = days.last().date
    var selected by rememberSaveable(first) {
        val day = days.firstOrNull { it.exams.any { exam -> checkNotNull(exam.end) > now } }
            ?: days.first { it.exams.isNotEmpty() }
        mutableIntStateOf(days.indexOf(day))
    }
    val day = days[selected]
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ selectWeek(weekIndex - 1) }, enabled = weekIndex > 0) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "上一个考试周")
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${first.format(studyDate)} 至 ${last.format(studyDate)}", style = MaterialTheme.typography.titleMedium)
                SecondaryText("共 ${days.sumOf { it.exams.size }} 场 · ${days.count { it.exams.isNotEmpty() }} 天有考试")
            }
            IconButton({ selectWeek(weekIndex + 1) }, enabled = weekIndex < weekCount - 1) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, "下一个考试周")
            }
        }
        ExamDayStrip(days, selected) { selected = it }
        Heading("${day.date.dayTitle} · ${day.exams.size} 场")
        for ((position, exam) in exams.withIndex()) {
            if (exam.start?.toLocalDate() != day.date) continue
            val previous = exams.subList(0, position).maxByOrNull { checkNotNull(it.end) }
            if (previous != null) {
                val gap = exam.intervalAfter(previous)
                if (gap < 0) StatusPill("与${previous.name}时间冲突", Meaning.Danger)
                else {
                    val daysBetween = gap / 1440
                    val rest = gap % 1440
                    val duration = listOfNotNull(
                        if (daysBetween > 0) "$daysBetween 天" else null,
                        if (rest > 0 || gap == 0L) minutesText(rest) else null,
                    ).joinToString(" ")
                    StatusPill("距上一场结束 $duration", if (gap < 60) Meaning.Warning else Meaning.Neutral)
                }
            }
            val starts = checkNotNull(exam.start)
            val ends = checkNotNull(exam.end)
            ToolkitCard(onClick = { show(exam) }) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(exam.timeRange, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    when {
                        now >= ends -> StatusPill("已结束")
                        now >= starts -> StatusPill("进行中", Meaning.Info)
                        exam.method.isNotBlank() -> StatusPill(exam.method)
                    }
                }
                Text(exam.name, style = MaterialTheme.typography.titleMedium)
                IconLine(Icons.Rounded.LocationOn, exam.location.ifBlank { "考场待定" })
            }
        }
        HeroCard {
            Text("可复习 ${minutesText(day.freeMinutes)}", style = MaterialTheme.typography.titleLarge)
            val occupied = listOfNotNull(
                "${day.lessonCount} 次课".takeIf { day.lessonCount > 0 },
                "${day.exams.size} 场考试".takeIf { day.exams.isNotEmpty() },
            )
            val period = when {
                !hasTimetable -> "08:00–22:00 · 缺少课表，仅扣除考试"
                occupied.isEmpty() -> "08:00–22:00"
                else -> "08:00–22:00 · 已扣除 " + occupied.joinToString("和")
            }
            Text(period, style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                day.free.forEach { StatusPill(it.label, Meaning.Info) }
            }
        }
    }
}

@Composable
private fun ExamDayStrip(days: List<ExamDay>, selectedIndex: Int, pick: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = if (maxWidth >= 252.dp * scale + 24.dp) 7 else 4
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (row in days.indices.chunked(columns)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (index in row) {
                        val day = days[index]
                        val active = selectedIndex == index
                        val amount = day.exams.size
                        Surface(onClick = { pick(index) }, shape = MaterialTheme.shapes.medium,
                            color = when {
                                active -> scheme.primary
                                amount > 0 -> scheme.secondaryContainer
                                else -> scheme.surfaceContainer
                            },
                            modifier = Modifier.weight(1f).semantics {
                                selected = active
                                contentDescription = "${day.date.dayTitle}，$amount 场考试"
                            }) {
                            Column(Modifier.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(weekdays[index], style = MaterialTheme.typography.labelMedium)
                                Text(day.date.dayOfMonth.toString(), style = MaterialTheme.typography.titleLarge)
                                Text("$amount 场", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
