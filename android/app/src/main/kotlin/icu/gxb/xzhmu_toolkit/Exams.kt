package icu.gxb.xzhmu_toolkit

import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

internal val campusZone = java.time.ZoneId.of("Asia/Shanghai")
private val examPattern = Regex("""\s*(\d{4}-\d{2}-\d{2})\s*[（(]\s*(\d{1,2}:\d{2})\s*[-–—至]\s*(\d{1,2}:\d{2})\s*[）)]\s*""")
private val hm = DateTimeFormatter.ofPattern("H:mm").withResolverStyle(ResolverStyle.STRICT)

internal data class Exam(
    val code: String, val name: String, val time: String, val venue: String, val campus: String,
    val examName: String, val note: String, val method: String,
) {
    private val dateTime = examPattern.matchEntire(time)?.groupValues
    val start: LocalDateTime? = dateTime?.let { LocalDate.parse(it[1]).atTime(LocalTime.parse(it[2], hm)) }
    val end: LocalDateTime? = dateTime?.let {
        val finish = LocalDate.parse(it[1]).atTime(LocalTime.parse(it[3], hm))
        if (finish.isBefore(start)) finish.plusDays(1) else finish
    }
    val location get() = listOf(campus, venue).filter(String::isNotBlank).joinToString(" · ")

    fun toJson() = jsonObject("code" to code, "name" to name, "time" to time, "venue" to venue, "campus" to campus,
        "examName" to examName, "note" to note, "method" to method)

    companion object {
        val fields = listOf("code", "name", "time", "venue", "campus", "examName", "note", "method")
        fun fromJson(it: JSONObject) = Exam(it.getString("code"), it.getString("name"), it.getString("time"),
            it.getString("venue"), it.getString("campus"), it.getString("examName"), it.getString("note"), it.getString("method"))
    }
}

internal data class ExamCapture(val term: String, val label: String, val exams: List<Exam>)

internal data class ExamAgenda(val schedule: ExamSchedule?, val nextExam: Exam?)

internal fun ToolkitData.examAgenda(now: LocalDateTime): ExamAgenda {
    val upcoming = exams.asSequence().flatMap { schedule ->
        schedule.exams.asSequence()
            .filter { it.start != null && it.end != null && it.end > it.start && it.end > now }
            .map { schedule to it }
    }.minByOrNull { checkNotNull(it.second.start) }
    if (upcoming != null) return ExamAgenda(upcoming.first, upcoming.second)

    val currentTerm = terms.homeTermAt(now.toLocalDate())?.id
    return ExamAgenda(exams.firstOrNull { it.id == currentTerm } ?: exams.firstOrNull(), null)
}

internal fun parseExams(payload: JSONObject): ExamCapture {
    val term = payload.getString("term")
    val label = payload.getString("label")
    require(term.isNotBlank() && label.isNotBlank()) { "考试安排缺少学期信息" }
    val exams = payload.getJSONArray("rows").objects().map {
        Exam(it.text("kch"), it.text("kcmc"), it.text("kssj"), it.text("cdmc"), it.text("cdxqmc"),
            it.text("ksmc"), it.text("ksbz"), it.text("ksfs"))
    }
    require(exams.all { it.name.isNotBlank() }) { "考试安排缺少课程名称" }
    return ExamCapture(term, label, exams)
}
