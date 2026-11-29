package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortTime = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val shortDate = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA)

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
        value = if (data.timetableEnabled && term != null) {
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
    val nextExam = data.exams.flatMap(ExamSchedule::exams).filter { it.end?.let { end -> end > now } == true }
        .minByOrNull { checkNotNull(it.start) }
    val priorityExam = nextExam?.start?.let { it <= now.plusDays(2) || nextClass == null || it < nextClass.starts } == true
    val courseChanges = remember(term, recent, today) {
        if (term == null || recent.size < 2) emptyList() else {
            diffTimetable(recent[1].sessions, recent[0].sessions).filter { change ->
                listOfNotNull(change.before, change.after).any {
                    term.dateFor(it.week, it.day) in today..today.plusDays(7)
                }
            }
        }
    }
    val todayCount = upcomingClasses.count { it.date == today && it.ends > now }
    val hasSchoolData = data.gradeHistory.isNotEmpty() || data.rawPlan != null || data.terms.isNotEmpty() || data.exams.isNotEmpty()
    var course by remember { mutableStateOf<ClassSession?>(null) }
    Screen("徐医工具箱") { padding ->
        Content(padding) {
            item {
                Text("${today.format(shortDate)} · ${weekdays[today.dayOfWeek.value - 1]}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
            }
            if (!hasSchoolData) item {
                EmptyContent("连接数字徐医", "登录后可同步成绩、计划、课程和考试安排。") {
                    Button(onClick = { open(Destination.Sync) }) { Text("同步教务数据") }
                }
            }
            if (priorityExam) item { NextExam(checkNotNull(nextExam), today) { open(Destination.Exams) } }
            if (nextClass != null) item {
                val inProgress = nextClass.starts <= now
                val session = nextClass.session
                Card(colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (inProgress) "正在上课" else "下一节课", style = MaterialTheme.typography.labelLarge)
                        Heading(session.name)
                        Text("${relativeDate(nextClass.starts, today)} · ${session.timeText}")
                        if (session.location.isNotBlank()) Text(session.location)
                        if (todayCount > 1) Text("今天还有 $todayCount 次课")
                        TextButton(onClick = { course = session }) { Text("课程详情") }
                    }
                }
            }
            if (!priorityExam && nextExam != null) item { NextExam(nextExam, today) { open(Destination.Exams) } }
            if (courseChanges.isNotEmpty()) item {
                Section("未来七天的课表调整") {
                    for (change in courseChanges.take(3)) {
                        Text("${change.action} · ${change.course.name}", style = MaterialTheme.typography.titleSmall)
                        Text(change.details.firstOrNull().orEmpty(), style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { open(Destination.Timetable) }) { Text("查看课表") }
                }
            }
            val stats = data.stats
            if (stats != null) item {
                Section("成绩") {
                    Metric("总 GPA", display(stats.all.gpa))
                    Metric("学位 GPA", display(stats.degree.gpa))
                    if (stats.failing.isNotEmpty()) {
                        Text("${stats.failing.size} 门课程未通过", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { open(Destination.Academic) }) { Text("查看成绩") }
                }
            }
            if (hasSchoolData) item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { open(Destination.Sync) }) { Text("同步教务数据") }
                    if (nextExam == null) TextButton(onClick = { open(Destination.Exams) }) { Text("查看考表") }
                    if (data.timetableEnabled && nextClass == null) {
                        TextButton(onClick = { open(Destination.Timetable) }) { Text("查看课表") }
                    }
                }
            }
        }
    }
    course?.let { SessionDetails(it) { course = null } }
}

@Composable
private fun NextExam(exam: Exam, today: LocalDate, open: () -> Unit) {
    Section("最近一场考试") {
        Heading(exam.name)
        val start = checkNotNull(exam.start)
        Text("${relativeDate(start, today)}–${exam.end?.format(shortTime).orEmpty()}")
        if (exam.location.isNotBlank()) Text(exam.location)
        TextButton(onClick = open) { Text("查看考表") }
    }
}

@Composable
internal fun ScheduleScreen(data: ToolkitData, model: ToolkitModel, open: (Destination) -> Unit) {
    val exam = model.scheduleExamTab || !data.timetableEnabled
    val state = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val choices: @Composable () -> Unit = {
        if (data.timetableEnabled) ChoiceBar(listOf("课表", "考表"), if (exam) 1 else 0) { model.scheduleExamTab = it == 1 }
    }
    state.SaveableStateProvider(exam) {
        if (exam) ExamsScreen(data, open, switchSchedule = choices)
        else TimetableScreen(data, model, open, switchSchedule = choices)
    }
}

@Composable
internal fun ExamsScreen(
    data: ToolkitData,
    open: (Destination) -> Unit,
    back: (() -> Unit)? = null,
    switchSchedule: @Composable () -> Unit = {},
) {
    var choice by rememberSaveable { mutableStateOf<String?>(null) }
    var pick by rememberSaveable { mutableStateOf(false) }
    val schedule = data.exams.firstOrNull { it.id == choice } ?: data.exams.firstOrNull()
    val now = LocalDateTime.now(campusZone)
    val exams = schedule?.exams.orEmpty().sortedBy { it.start ?: LocalDateTime.MAX }
    val upcoming = exams.filter { it.end?.isAfter(now) == true }
    val past = exams.filter { it.end?.let { end -> end <= now } == true }
    val pending = exams.filter { it.start == null }
    Screen("考表", back) { padding ->
        Content(padding) {
            item { switchSchedule() }
            if (schedule == null) item {
                EmptyContent("暂无考表", "同步教务数据后，可查看考试时间与地点。") {
                    Button(onClick = { open(Destination.CaptureExams) }) { Text("同步考表") }
                }
            } else {
                item {
                    Section(schedule.label) {
                        Metric("最近同步", instantLabel(schedule.checkedAt))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { open(Destination.CaptureExams) }) { Text("同步考表") }
                            if (data.exams.size > 1) TextButton(onClick = { pick = true }) { Text("切换学期") }
                        }
                    }
                }
                if (exams.isEmpty()) item { Text("本学期暂无考试安排") }
                for ((label, rows) in listOf("即将考试" to upcoming, "时间待定" to pending, "已结束" to past)) {
                    if (rows.isEmpty()) continue
                    item { Heading(label) }
                    items(rows.size) { index ->
                        val entry = rows[index]
                        Section(entry.name) {
                            Metric("考试时间", entry.time.ifBlank { "待定" })
                            Metric("考试地点", entry.location.ifBlank { "待定" })
                            if (entry.method.isNotBlank()) Metric("考试方式", entry.method)
                            if (entry.examName.isNotBlank()) Metric("考试名称", entry.examName)
                            if (entry.note.isNotBlank()) Metric("备注", entry.note)
                        }
                    }
                }
            }
        }
    }
    if (pick) PickerDialog("切换考表学期", data.exams, ExamSchedule::label, { pick = false }) {
        choice = it.id
        pick = false
    }
}
