package icu.gxb.xzhmu_toolkit

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.ui.graphics.vector.ImageVector

internal const val portalUrl = "https://ehall.xzhmu.edu.cn/"
internal const val portalHost = "ehall.xzhmu.edu.cn"
internal val portalHomePaths = setOf("/", "/index.html", "/2026/index.html")
internal const val authHost = "authserver.xzhmu.edu.cn"
internal const val academicHost = "jwpt.xzhmu.edu.cn"
internal const val channelName = "toolkitCapture"

internal enum class CaptureKind(val label: String, val path: String, val menu: String, val script: String) {
    Grades("成绩", "/cjcx/cjcx_cxDgXscj.html", "N305005", "grades.js"),
    Plan("教学计划", "/jxzxjhgl/jxzxjhck_cxJxzxjhckIndex.html", "N153540", "plan.js"),
    Exams("考表", "/kwgl/kscx_cxXsksxxIndex.html", "N358105", "exams.js"),
    Timetable("课表", "/kbcx/xskbcx_cxXskbcxIndex.html", "N2151", "timetable.js"),
    ;

    val url get() = "https://$academicHost$path?gnmkdm=$menu&layout=default"
}

internal data class CaptureBatch(
    val grades: List<CourseRecord>? = null,
    val gradeSource: String = "webview",
    val plan: TeachingPlan? = null,
    val exams: ExamCapture? = null,
    val timetable: TimetableCapture? = null,
    val calendars: Map<String, TermCalendar> = emptyMap(),
) {
    val isEmpty get() = grades == null && plan == null && exams == null && timetable == null
    fun contains(kind: CaptureKind) = when (kind) {
        CaptureKind.Grades -> grades != null
        CaptureKind.Plan -> plan != null
        CaptureKind.Exams -> exams != null
        CaptureKind.Timetable -> timetable != null
    }
}

internal enum class CapturePurpose { Foreground, DataSync, SessionKeepAlive }
internal enum class SyncStep(val text: String, val meaning: Meaning) {
    Pending("待开始", Meaning.Neutral), Active("进行中", Meaning.Info),
    Complete("已完成", Meaning.Success), Skipped("已跳过", Meaning.Warning),
}

internal val CaptureKind.icon: ImageVector get() = when (this) {
    CaptureKind.Grades -> Icons.Rounded.Assessment
    CaptureKind.Plan -> Icons.Rounded.School
    CaptureKind.Exams -> Icons.Rounded.Event
    CaptureKind.Timetable -> Icons.Rounded.CalendarMonth
}
