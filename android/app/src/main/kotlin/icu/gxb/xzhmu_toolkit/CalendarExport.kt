package icu.gxb.xzhmu_toolkit

import biweekly.Biweekly
import biweekly.ICalendar
import biweekly.component.VAlarm
import biweekly.component.VEvent
import biweekly.parameter.Related
import biweekly.property.Trigger
import biweekly.util.Duration
import java.util.Date
import java.util.UUID

internal suspend fun ToolkitDatabase.calendarFile(kind: CalendarKind, minutes: Set<Int>): ByteArray {
    val entries = calendarEntries().getValue(kind)
    require(entries.isNotEmpty()) { "没有已确定时间的${kind.label}可供导出" }
    return calendarBytes(kind, entries, minutes)
}

internal fun calendarBytes(kind: CalendarKind, entries: List<CalendarEntry>, minutes: Set<Int>): ByteArray {
    val calendar = ICalendar().apply {
        setProductId("-//Xzhmu Toolkit//Academic Calendar//ZH")
        setName("徐医工具箱 · ${kind.label}")
    }
    for (entry in entries) {
        val event = VEvent().apply {
            val uid = UUID.nameUUIDFromBytes("${kind.name}/${entry.key}".toByteArray())
            setUid("$uid@xzhmu-toolkit")
            setSummary(entry.title)
            setDateStart(Date.from(entry.start.atZone(campusZone).toInstant()))
            setDateEnd(Date.from(entry.end.atZone(campusZone).toInstant()))
            if (entry.location.isNotBlank()) setLocation(entry.location)
            if (entry.description.isNotBlank()) setDescription(entry.description)
            for (minute in minutes.sorted()) {
                val trigger = Trigger(Duration.fromMillis(-minute * 60000L), Related.START)
                addAlarm(VAlarm.display(trigger, entry.title))
            }
        }
        calendar.addEvent(event)
    }
    return Biweekly.write(calendar).go().toByteArray()
}
