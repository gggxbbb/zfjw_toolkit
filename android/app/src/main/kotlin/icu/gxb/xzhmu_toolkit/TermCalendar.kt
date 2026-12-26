package icu.gxb.xzhmu_toolkit

import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

internal data class SchoolTerm(val year: Int, val semester: Int) {
    val id get() = "$year/${if (semester == 1) 3 else 12}"
    val schoolYear get() = "$year-${year + 1}"

    fun accepts(monday: LocalDate) = monday.dayOfWeek == DayOfWeek.MONDAY && when (semester) {
        1 -> monday.year == year && monday.monthValue in 7..10
        2 -> monday.year == year + 1 && monday.monthValue in 1..4
        else -> false
    }

    companion object {
        private val idPattern = Regex("""(\d{4})/(3|12)""")
        fun fromId(id: String): SchoolTerm? {
            val (year, code) = idPattern.matchEntire(id)?.destructured ?: return null
            return SchoolTerm(year.toInt(), if (code == "3") 1 else 2)
        }
    }
}

internal data class TermCalendar(val monday: LocalDate, val weeks: Int? = null)

// 本科生院公布的学年安排包括第 19、20 周的考试。
internal val publishedCalendars = mapOf(
    "2026/3" to TermCalendar(LocalDate.of(2026, 8, 31), 20),
    "2026/12" to TermCalendar(LocalDate.of(2027, 2, 22), 20),
)

private val calendarHeader = Regex("""(\d{4})-(\d{4})学年第?([12])学期[（(](\d{4}-\d{2}-\d{2})至(\d{4}-\d{2}-\d{2})[）)]""")
private val weekHeader = Regex("""第(\d{1,2})周(\d{4}-\d{2}-\d{2})/(\d{4}-\d{2}-\d{2})""")

private fun String.asCalendarDate(): LocalDate? = try {
    LocalDate.parse(this)
} catch (_: DateTimeParseException) {
    null
}

internal fun readSchoolCalendar(reply: JSONObject): Pair<SchoolTerm, TermCalendar>? {
    val (first, second, number, start, end) = calendarHeader.matchEntire(reply.text("heading"))?.destructured ?: return null
    val term = SchoolTerm(first.toInt(), number.toInt())
    val monday = start.asCalendarDate() ?: return null
    val sunday = end.asCalendarDate() ?: return null
    if (second.toInt() != term.year + 1 || !term.accepts(monday) || reply.text("firstMonday") != start ||
        sunday.dayOfWeek != DayOfWeek.SUNDAY || ChronoUnit.DAYS.between(monday, sunday) !in 6..251) return null

    // 首页日历把寒暑假也编入周次。只去掉学期末连续标为寒暑假的日期，保留考试周。
    val holidays = reply.optJSONArray("holidays") ?: return null
    val daysOff = (0 until holidays.length()).mapTo(mutableSetOf()) { holidays.optString(it) }
    var last = sunday
    while (last >= monday && last.toString() in daysOff) last = last.minusDays(1)
    if (last < monday) return null
    val weeks = if (last < sunday) ChronoUnit.WEEKS.between(monday, last).toInt() + 1 else null
    return term to TermCalendar(monday, weeks)
}

internal fun SchoolTerm.readTeachingWeek(reply: JSONObject): TermCalendar? {
    if (reply.text("year") != schoolYear || reply.text("semester") != semester.toString()) return null
    val (week, start, end) = weekHeader.matchEntire(reply.text("week"))?.destructured ?: return null
    val number = week.toInt()
    val from = start.asCalendarDate() ?: return null
    if (number !in 1..36 || from.plusDays(6) != end.asCalendarDate()) return null
    val monday = from.minusWeeks(number - 1L)
    return if (accepts(monday)) TermCalendar(monday) else null
}

internal enum class CalendarPage(val path: String, query: String, val script: String) {
    Home("/xtgl/index_initMenu.html", "jsdm=xs&echarts=1", "calendar.js"),
    Week("/kbcx/xskbcxMobile_cxTimeTableIndex.html", "gnmkdm=Y253511", "teaching-week.js");

    val url = "https://$academicHost$path?$query"
}

internal class CalendarLookup(captured: String, configured: Set<String>, pending: List<String>) {
    private val terms = (listOf(captured) + pending).distinct().filterNot(configured::contains).mapNotNull(SchoolTerm::fromId)
    private val found = mutableMapOf<String, TermCalendar>()
    private var homeChecked = false
    private var next = 0
    val requested get() = terms.getOrNull(next)
    val page get() = when {
        requested == null -> null
        !homeChecked -> CalendarPage.Home
        else -> CalendarPage.Week
    }

    fun accept(reply: JSONObject?) {
        val current = checkNotNull(requested)
        if (!homeChecked) {
            homeChecked = true
            val (term, calendar) = reply?.let(::readSchoolCalendar) ?: return
            if (term in terms) found[term.id] = calendar
        } else {
            reply?.let { current.readTeachingWeek(it) }?.let { found[current.id] = it }
            next++
        }
        while (requested?.id in found) next++
    }

    fun results(): Map<String, TermCalendar> = terms.mapNotNull { term ->
        val published = publishedCalendars[term.id]
        val date = found[term.id] ?: published ?: return@mapNotNull null
        term.id to if (date.weeks == null && published?.monday == date.monday) published else date
    }.toMap()
}
