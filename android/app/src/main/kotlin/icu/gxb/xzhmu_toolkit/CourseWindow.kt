package icu.gxb.xzhmu_toolkit

import java.time.LocalDateTime

internal val courseLeadMinutes = listOf(0, 5, 10, 15)

internal data class CourseNotice(
    val courses: List<CampusClass>, val inClass: Boolean, val next: CampusClass?,
) {
    val course get() = courses.first()
    val deadline get() = if (inClass) course.ends else course.starts
    val visit get() = courses.singleOrNull()?.takeIf { it.session.teachingType?.label == "见习" }
    val title get() = when {
        visit != null -> if (inClass) "见习中" else "即将见习"
        else -> if (inClass) "上课中" else "即将上课"
    } + " · " + courses.joinToString(" / ") { it.session.name }
    val location get() = courses.joinToString(" / ") { it.session.location.ifBlank { "地点待定" } }
    val nextLabel get() = next?.let {
        listOf("下一节", it.starts.format(studyClock), it.session.name, it.session.location)
            .filter(String::isNotBlank).joinToString(" · ")
    }

    fun details(preparation: VisitPreparation?): List<String> = buildList {
        add("$location · ${course.session.timeText}")
        if (visit != null && preparation != null) {
            if (preparation.meeting.isNotBlank()) add("集合 · ${preparation.meeting}")
            val missing = preparation.items.filterNot(VisitItem::ready)
            if (missing.isNotEmpty()) add("待带 · " + missing.joinToString("、", limit = 3) { it.name })
        }
        nextLabel?.let(::add)
    }
}

internal data class CourseWindow(val notice: CourseNotice?, val updateAt: LocalDateTime?)

internal fun courseWindow(classes: List<CampusClass>, now: LocalDateTime, leadMinutes: Int): CourseWindow {
    require(leadMinutes in courseLeadMinutes)
    val future = classes.filter { it.ends > now }.sortedWith(compareBy(CampusClass::starts, CampusClass::ends))
    if (future.isEmpty()) return CourseWindow(null, null)
    val first = future.first()
    val begins = first.starts.minusMinutes(leadMinutes.toLong())
    if (now < begins) return CourseWindow(null, begins)
    val inClass = first.starts <= now
    val courses = if (inClass) future.takeWhile { it.starts <= now }.sortedBy(CampusClass::ends)
        else future.takeWhile { it.starts == first.starts }
    val next = future.firstOrNull { it.date == first.date && it.starts >= courses.first().ends }
    val notice = CourseNotice(courses, inClass, next)
    val nextStart = future.firstOrNull { it.starts > now }?.starts
    return CourseWindow(notice, minOf(notice.deadline, nextStart ?: notice.deadline))
}
