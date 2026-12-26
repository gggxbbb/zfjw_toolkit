package icu.gxb.xzhmu_toolkit

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

internal val studyDate: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日")
internal val studyClock: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
internal val LocalDate.dayTitle get() = "${format(studyDate)} ${weekdays[dayOfWeek.value - 1]}"
internal fun LocalDate.monday() = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
internal fun minutesText(minutes: Long) = when {
    minutes < 60 -> "$minutes 分钟"
    minutes % 60 == 0L -> "${minutes / 60} 小时"
    else -> "${minutes / 60} 小时 ${minutes % 60} 分"
}

internal data class VisitItem(val name: String, val ready: Boolean)
internal data class VisitPreparation(val meeting: String = "", val items: List<VisitItem> = emptyList()) {
    fun toJson() = jsonObject("meeting" to meeting,
        "items" to JSONArray(items.map { jsonObject("name" to it.name, "ready" to it.ready) }))
}

internal fun readVisitPreparations(json: JSONObject?): Map<String, VisitPreparation> {
    if (json == null) return emptyMap()
    return json.keys().asSequence().associateWith { key ->
        val value = json.getJSONObject(key)
        val meeting = value.value("meeting")
        require(key.isNotBlank() && meeting is String && value.length() == 2) { "见习集合信息无效" }
        val items = value.getJSONArray("items").objects().map {
            val name = it.value("name")
            val ready = it.value("ready")
            require(name is String && name.isNotBlank() && ready is Boolean && it.length() == 2) { "见习清单无效" }
            VisitItem(name, ready)
        }
        VisitPreparation(meeting, items)
    }
}

internal val CampusClass.visitId get() = JSONArray(listOf(termId, session.name, session.week,
    session.day, session.start, session.end, session.group)).toString()

internal fun visitSchedule(term: TimetableTerm, sessions: List<ClassSession>) = sessions.asSequence()
    .filter { it.teachingType?.label == "见习" }
    .distinctBy(ClassSession::semanticKey)
    .map { CampusClass(term.id, term.dateFor(it.week, it.day), it) }
    .sortedBy(CampusClass::starts).toList()

internal fun compareWeeks(sessions: List<ClassSession>, week: Int): List<SessionChange> {
    // 在同一个周次比较星期与节次，展示结果时恢复各自实际周次。
    fun normalized(number: Int) = sessions.filter { it.week == number }
        .distinctBy(ClassSession::semanticKey).map { it.copy(week = week) }
    val differences = diffTimetable(normalized(week), normalized(week + 1))
    return differences.groupBy { it.course.courseKey }.values.flatMap { group ->
        val removed = group.singleOrNull { it.after == null }
        val added = group.singleOrNull { it.before == null }
        if (removed != null && added != null && removed.course.group == added.course.group) {
            group.filter { it != removed && it != added } + SessionChange(removed.before, added.after)
        } else group
    }.map { it.copy(after = it.after?.copy(week = week + 1)) }
        .sortedWith(compareBy({ it.course.day }, { it.course.start }, { it.course.name }))
}

internal data class StudyInterval(val start: LocalDateTime, val end: LocalDateTime) {
    val minutes get() = Duration.between(start, end).toMinutes()
    val label get() = "${start.format(studyClock)}–${end.format(studyClock)}"
}

internal data class ExamDay(
    val date: LocalDate, val exams: List<Exam>, val free: List<StudyInterval>, val lessonCount: Int,
) {
    val freeMinutes = free.sumOf(StudyInterval::minutes)
}

internal val Exam.scheduled get() = start != null && end != null && end > start

internal fun examDays(monday: LocalDate, exams: List<Exam>, classes: List<CampusClass>): List<ExamDay> {
    val ordered = exams.filter(Exam::scheduled).sortedBy(Exam::start)
    val busy = (ordered.map { StudyInterval(checkNotNull(it.start), checkNotNull(it.end)) } +
        classes.map { StudyInterval(it.starts, it.ends) }).sortedBy(StudyInterval::start)
    return List(7) { index ->
        val date = monday.plusDays(index.toLong())
        val begin = date.atTime(8, 0)
        val end = date.atTime(22, 0)
        val free = buildList {
            var cursor = begin
            for (range in busy) {
                if (range.end <= cursor) continue
                if (range.start >= end) break
                if (cursor < range.start) add(StudyInterval(cursor, range.start))
                cursor = range.end
            }
            if (cursor < end) add(StudyInterval(cursor, end))
        }
        ExamDay(date, ordered.filter { it.start?.toLocalDate() == date }, free, classes.count { it.date == date })
    }
}

internal fun Exam.intervalAfter(previous: Exam): Long =
    Duration.between(checkNotNull(previous.end), checkNotNull(start)).toMinutes()

internal val Exam.timeRange get() = if (scheduled) {
    val startTime = checkNotNull(start)
    val endTime = checkNotNull(end)
    val next = if (endTime.toLocalDate() != startTime.toLocalDate()) "次日 " else ""
    "${startTime.format(studyClock)}–$next${endTime.format(studyClock)}"
} else time.ifBlank { "时间待定" }
