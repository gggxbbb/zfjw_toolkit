package icu.gxb.xzhmu_toolkit

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs

internal val weekdays = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

internal data class TeachingType(val symbol: String, val label: String, val known: Boolean = true) {
    fun toJson() = jsonObject("symbol" to symbol, "label" to label, "known" to known)

    companion object {
        val values = listOf(
            TeachingType("★", "讲课"), TeachingType("○", "实验"), TeachingType("●", "实践"),
            TeachingType("◆", "讨论"), TeachingType("※", "见习"), TeachingType("△", "线上自学"),
        )
    }
}

internal data class ClassSession(
    val name: String, val week: Int, val day: Int, val start: Int, val end: Int,
    val teachingType: TeachingType? = null, val teacher: String = "", val location: String = "",
    val adjusted: Boolean = false, val rawTitle: String = "", val rawTime: String = "", val group: String = "",
) {
    val courseKey get() = JSONArray(listOf(name, teachingType?.symbol.orEmpty(), teachingType?.label.orEmpty())).toString()
    val slot get() = listOf(week, day, start, end)
    val semanticKey get() = JSONArray(listOf(courseKey, slot, teacher, location, group)).toString()
    val whenText get() = "第 $week 周 ${weekdays[day - 1]} $start–$end 节"
    val timeText get() = "${periodTime(start)}–${periodTime(end, end = true)}"

    fun toJson() = jsonObject(
        "name" to name, "week" to week, "day" to day, "start" to start, "end" to end,
        "teachingType" to teachingType?.toJson(), "teacher" to teacher, "location" to location,
        "adjusted" to adjusted, "rawTitle" to rawTitle, "rawTime" to rawTime, "group" to group,
    )

    companion object {
        fun fromJson(json: JSONObject): ClassSession {
            val type = json.optJSONObject("teachingType")?.let {
                TeachingType(it.text("symbol"), it.text("label"), it.optBoolean("known", true))
            }
            return ClassSession(
                json.getString("name"), json.getInt("week"), json.getInt("day"), json.getInt("start"), json.getInt("end"),
                type, json.text("teacher"), json.text("location"), json.optBoolean("adjusted"),
                json.text("rawTitle"), json.text("rawTime"), json.text("group"),
            )
        }
    }
}

private val periodFormat = DateTimeFormatter.ofPattern("HH:mm")

internal fun periodMinute(period: Int, end: Boolean = false) =
    when {
        period <= 5 -> 480 + (period - 1) * 50
        period <= 10 -> 840 + (period - 6) * 50
        else -> 1140 + (period - 11) * 50
    } + if (end) 40 else 0

internal fun timetableTimePosition(minute: Float, periods: Int): Float {
    for (period in 1..periods) {
        val end = periodMinute(period, end = true)
        if (minute <= end) {
            val start = periodMinute(period)
            return period - 1 + ((minute - start) / (end - start)).coerceAtLeast(0f)
        }
    }
    return periods.toFloat()
}

internal fun ClassSession.startsOn(date: LocalDate) = date.atStartOfDay().plusMinutes(periodMinute(start).toLong())
internal fun ClassSession.endsOn(date: LocalDate) = date.atStartOfDay().plusMinutes(periodMinute(end, true).toLong())

internal fun periodTime(period: Int, end: Boolean = false): String {
    val minutes = periodMinute(period, end)
    return if (minutes < 1440) LocalTime.of(minutes / 60, minutes % 60).format(periodFormat)
        else "%02d:%02d".format(java.util.Locale.ROOT, minutes / 60, minutes % 60)
}

internal val sessionOrder = compareBy(ClassSession::week, ClassSession::day, ClassSession::start,
    ClassSession::end, ClassSession::semanticKey)
internal fun List<ClassSession>.fingerprint() = map(ClassSession::semanticKey).sorted()
internal fun List<ClassSession>.lastWeek() = maxOfOrNull(ClassSession::week) ?: 1

internal fun courseColorOrder(sessions: List<ClassSession>): Map<String, Int> =
    sessions.map(ClassSession::name).toSortedSet().withIndex().associate { it.value to it.index }

internal data class ExamSlot(val exam: Exam, val day: Int, val start: Int, val end: Int)
internal data class OtherWeekCourse(val session: ClassSession, val weeks: List<Int>)

internal data class WeekendEvents(val classes: Int, val exams: Int) {
    val summary get() = listOfNotNull(
        if (exams > 0) "$exams 场考试" else null,
        if (classes > 0) "$classes 次课" else null,
    ).joinToString("、")
}

internal fun hiddenWeekendEvents(
    term: TimetableTerm, week: Int, days: Int, sessions: List<ClassSession>, exams: List<Exam>,
): WeekendEvents? {
    if (days != 5) return null
    val classes = sessions.count { it.week == week && it.day in 6..7 }
    val tests = examSlots(term, week, exams).count { it.day in 6..7 }
    return if (classes + tests > 0) WeekendEvents(classes, tests) else null
}

internal fun lastExamWeek(monday: LocalDate, exams: List<Exam>): Int {
    val lastDay = exams.mapNotNull { exam ->
        exam.end?.takeIf { end -> exam.start?.isBefore(end) == true }?.toLocalDate()
    }.maxOrNull() ?: return 1
    val days = ChronoUnit.DAYS.between(monday, lastDay).coerceAtLeast(0)
    return (days / 7 + 1).coerceAtMost(60).toInt()
}

internal fun examSlots(term: TimetableTerm, week: Int, exams: List<Exam>): List<ExamSlot> {
    val firstDay = term.dateFor(week, 1)
    val periods = 1..13
    return exams.distinctBy { listOf(it.code, it.name, it.time) }.mapNotNull { exam ->
        val start = exam.start ?: return@mapNotNull null
        val end = exam.end?.takeIf { it > start } ?: return@mapNotNull null
        val day = ChronoUnit.DAYS.between(firstDay, start.toLocalDate()).toInt() + 1
        if (day !in 1..7) return@mapNotNull null
        val startMinute = start.hour * 60 + start.minute
        val endMinute = if (end.toLocalDate() > start.toLocalDate()) 1440 else end.hour * 60 + end.minute
        val occupied = periods.filter { periodMinute(it) < endMinute && periodMinute(it, true) > startMinute }
        val first = occupied.firstOrNull() ?: periods.minBy {
            abs((periodMinute(it) + periodMinute(it, true)) - (startMinute + endMinute))
        }
        ExamSlot(exam, day, first, occupied.lastOrNull() ?: first)
    }
}

internal fun otherWeekCourses(week: Int, sessions: List<ClassSession>, exams: List<ExamSlot>): List<OtherWeekCourse> {
    val active = sessions.filter { it.week == week }
    val shown = mutableListOf<OtherWeekCourse>()
    fun ClassSession.overlaps(day: Int, start: Int, end: Int) = this.day == day && this.start <= end && this.end >= start
    val candidates = sessions.groupBy { it.copy(week = 0).semanticKey }.values.filter { rows -> rows.none { it.week == week } }
        .map { rows -> OtherWeekCourse(rows.minBy { abs(it.week - week) }, rows.map(ClassSession::week).distinct().sorted()) }
        .sortedWith(compareBy({ abs(it.session.week - week) }, { it.session.day }, { it.session.start }, { it.session.name }))
    for (candidate in candidates) {
        val (row) = candidate
        if (active.any { row.overlaps(it.day, it.start, it.end) } || exams.any { row.overlaps(it.day, it.start, it.end) } ||
            shown.any { row.overlaps(it.session.day, it.session.start, it.session.end) }) continue
        shown += candidate
    }
    return shown
}

internal data class TimetableCapture(val term: String, val label: String, val sessions: List<ClassSession>)
internal data class TimetableVersion(val id: String, val capturedAt: Long, val sessions: List<ClassSession>)
internal data class TimetableTerm(
    val id: String, val label: String, val monday: LocalDate, val weeks: Int, val checkedAt: Long,
    val configuredWeeks: Int = weeks,
) {
    fun weekAt(date: LocalDate): Int = Math.floorDiv(ChronoUnit.DAYS.between(monday, date).toInt(), 7) + 1
    fun dateFor(week: Int, day: Int): LocalDate = monday.plusDays(((week - 1) * 7 + day - 1).toLong())
}

internal fun List<TimetableTerm>.timetableAt(today: LocalDate, selected: String?): TimetableTerm? =
    firstOrNull { it.id == selected }
        ?: filter { it.weekAt(today) in 1..it.weeks }.maxByOrNull(TimetableTerm::monday)
        ?: filter { it.monday > today }.minByOrNull(TimetableTerm::monday)
        ?: maxByOrNull(TimetableTerm::monday)

internal fun validateTerm(monday: LocalDate, weeks: Int, lastWeek: Int) {
    require(monday.dayOfWeek == DayOfWeek.MONDAY) { "请选择周一作为学期起始日期" }
    require(weeks in 1..60) { "学期总周数须为 1–60" }
    require(weeks >= lastWeek) { "总周数至少需要覆盖最后一个课次所在的第 $lastWeek 周" }
}

private val weekPattern = Regex("""第?(\d+)(?:-(\d+))?(?:周)?(?:\(([单双])(?:周)?\))?""")
private val periodPattern = Regex("""[（(](\d+)(?:-(\d+))?节[）)]\s*(.+)""")
private val unknownSymbol = Regex("[\u25a0-\u27ff]$")

internal fun parseWeeks(raw: String): List<Int> {
    val compact = raw.filterNot(Char::isWhitespace).replace('（', '(').replace('）', ')')
        .replace('，', ',').replace('、', ',')
    val weeks = sortedSetOf<Int>()
    for (part in compact.split(',')) {
        val match = requireNotNull(weekPattern.matchEntire(part)) { "无法解析周次 $raw" }
        val first = match.groupValues[1].toInt()
        val last = match.groupValues[2].toIntOrNull() ?: first
        require(first in 1..60 && last in first..60) { "周次范围无效 $raw" }
        weeks += (first..last).filter { week ->
            when (match.groupValues[3]) {
                "单" -> week % 2 == 1
                "双" -> week % 2 == 0
                else -> true
            }
        }
    }
    require(weeks.isNotEmpty()) { "周次为空 $raw" }
    return weeks.toList()
}

internal fun parseTimetable(payload: JSONObject): TimetableCapture {
    require(payload.text("status") == "ok") { payload.text("message").ifEmpty { "课表未完整加载" } }
    val term = payload.text("term")
    val label = payload.text("label")
    require(term.isNotEmpty() && label.isNotEmpty()) { "缺少学期信息" }
    val rows = payload.getJSONArray("rows").objects()
    require(rows.isNotEmpty() || payload.optBoolean("explicitEmpty")) { "未找到课次，且页面未明确显示无课" }
    val sessions = rows.flatMap { row ->
        val title = row.text("title").trim()
        val titleWithoutMarker = title.replace("【调】", "").trim()
        val type = TeachingType.values.firstOrNull { titleWithoutMarker.endsWith(it.symbol) }
            ?: unknownSymbol.find(titleWithoutMarker)?.value?.let { TeachingType(it, "未知类型 $it", false) }
        val name = titleWithoutMarker.removeSuffix(type?.symbol.orEmpty()).trim()
        val time = row.text("time").trim()
        val match = periodPattern.matchEntire(time)
        val day = row.text("day").toIntOrNull()
        require(name.isNotEmpty() && match != null && day != null && day in 1..7) { "无法解析课程、星期或节次 $title $time" }
        val start = match.groupValues[1].toInt()
        val end = match.groupValues[2].toIntOrNull() ?: start
        require(start in 1..16 && end in start..16) { "节次范围无效 $title $time" }
        parseWeeks(match.groupValues[3]).map { week ->
            ClassSession(name, week, day, start, end, type, row.text("teacher").trim(), row.text("location").trim(),
                title.contains("【调】"), title, time, row.text("group").trim())
        }
    }
    return TimetableCapture(term, label, sessions.sortedWith(sessionOrder))
}

internal data class SessionChange(val before: ClassSession?, val after: ClassSession?) {
    val action get() = when {
        before == null -> "新增"
        after == null -> "取消"
        else -> "调整"
    }
    val course get() = checkNotNull(after ?: before)
    val details get() = if (before == null || after == null) {
        listOf(course.whenText, course.teacher, course.location).filter(String::isNotBlank)
    } else buildList {
        if (before.slot != after.slot) add("时间 ${before.whenText} → ${after.whenText}")
        if (before.teacher != after.teacher) add("教师 ${before.teacher} → ${after.teacher}")
        if (before.location != after.location) add("地点 ${before.location} → ${after.location}")
        if (before.group != after.group) add("教学班 ${before.group} → ${after.group}")
    }
}

internal fun diffTimetable(before: List<ClassSession>, after: List<ClassSession>): List<SessionChange> {
    val beforeGroups = before.groupBy(ClassSession::courseKey)
    val afterGroups = after.groupBy(ClassSession::courseKey)
    return (beforeGroups.keys + afterGroups.keys).sorted().flatMap { key ->
        val old = beforeGroups[key].orEmpty().sortedWith(sessionOrder)
        val next = afterGroups[key].orEmpty().sortedWith(sessionOrder)
        val pairs = mutableMapOf<Int, Int>()
        val used = mutableSetOf<Int>()
        fun pair(i: Int, j: Int) {
            pairs[i] = j
            used.add(j)
        }

        for (i in old.indices) {
            next.indices.firstOrNull { it !in used && old[i].semanticKey == next[it].semanticKey }?.let { pair(i, it) }
        }
        for (i in old.indices.filterNot(pairs::containsKey)) {
            val slot = old[i].slot
            val unique = next.indices.filter { it !in used && next[it].slot == slot }.singleOrNull()
            if (unique != null && old.indices.count { it !in pairs && old[it].slot == slot } == 1) pair(i, unique)
        }
        val anchors = pairs.keys.sorted()
        if (anchors.zipWithNext().all { (a, b) -> pairs.getValue(a) < pairs.getValue(b) }) {
            for ((left, right) in (listOf(-1) + anchors + old.size).zipWithNext()) {
                val newLeft = if (left < 0) -1 else pairs.getValue(left)
                val newRight = if (right == old.size) next.size else pairs.getValue(right)
                val previous = (left + 1 until right).filterNot(pairs::containsKey)
                val updated = (newLeft + 1 until newRight).filterNot(used::contains)
                val candidates = previous.zip(updated)
                if (previous.size == updated.size && candidates.all { (i, j) ->
                        old[i].teacher == next[j].teacher && old[i].location == next[j].location && old[i].group == next[j].group
                    }) {
                    candidates.forEach { (i, j) -> pair(i, j) }
                }
            }
        }

        buildList {
            for ((i, item) in old.withIndex()) {
                val updated = pairs[i]?.let(next::get)
                if (updated?.semanticKey != item.semanticKey) add(SessionChange(item, updated))
            }
            next.indices.filterNot(used::contains).forEach { add(SessionChange(null, next[it])) }
        }
    }
}
