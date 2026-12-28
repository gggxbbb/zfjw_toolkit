package icu.gxb.xzhmu_toolkit

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.waterfall
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale

// Leaf3C 的色彩增强会提亮红色，深红让白底文字和反白标签都能保持清晰。
private val courseInk = Color(0xFF002BB8)
private val examInk = Color(0xFF900000)
private val chargingInk = Color(0xFF005020)
private val StandbyEvent.ink get() = if (isExam) examInk else courseInk

@Composable
private fun StandbyWindow() {
    val window = checkNotNull(LocalActivity.current).window
    val view = LocalView.current
    val keepOn = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
    val wasKeptOn = rememberSaveable { window.attributes.flags and keepOn != 0 }
    // 旋转后新窗口可能继承全屏状态，退出时使用首次进入待机前的系统栏设置。
    val visibleBars = rememberSaveable {
        val insets = ViewCompat.getRootWindowInsets(view)
        listOf(WindowInsetsCompat.Type.statusBars(), WindowInsetsCompat.Type.navigationBars())
            .filter { insets?.isVisible(it) != false }.fold(0, Int::or)
    }
    LifecycleResumeEffect(window, view) {
        val controller = WindowCompat.getInsetsController(window, view)
        val behavior = controller.systemBarsBehavior
        window.addFlags(keepOn)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onPauseOrDispose {
            if (!wasKeptOn) window.clearFlags(keepOn)
            controller.systemBarsBehavior = behavior
            controller.show(visibleBars)
        }
    }
}

private fun campusMinute() = LocalDateTime.now(campusZone).truncatedTo(ChronoUnit.MINUTES)

@Composable
internal fun StandbyScreen(data: ToolkitData, store: ToolkitStore, back: () -> Unit) {
    StandbyWindow()
    val context = LocalContext.current
    val activity = checkNotNull(LocalActivity.current)
    val power: StandbyBatteryModel = viewModel()
    var now by remember { mutableStateOf(campusMinute()) }
    LifecycleStartEffect(context) {
        val manager = context.getSystemService(BatteryManager::class.java)
        val ticks = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                    power.batteryChanged(intent, manager)
                } else {
                    now = campusMinute()
                    power.sample(manager)
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_TIME_TICK).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        // 直接读取系统保存的电池广播，首屏即可显示当前供电状态。
        ContextCompat.registerReceiver(context, ticks, filter, ContextCompat.RECEIVER_EXPORTED)
            ?.takeIf { it.action == Intent.ACTION_BATTERY_CHANGED }
            ?.let { power.batteryChanged(it, manager) }
        now = campusMinute()
        onStopOrDispose {
            context.unregisterReceiver(ticks)
            if (!activity.isChangingConfigurations) power.reset()
        }
    }
    val today = now.toLocalDate()
    val term = remember(data.terms, today) { data.terms.homeTermAt(today) }
    val events by produceState<List<StandbyEvent>?>(null, data.terms, data.exams, today) {
        value = withContext(Dispatchers.IO) { store.standbyEvents(data, today) }
    }
    // 每分钟只查询当前所在的时间段。跨过开始或结束时间后再筛选日程。
    val boundaries = remember(events) { events.orEmpty().flatMap { listOf(it.start, it.end) }.distinct().sorted() }
    val period = boundaries.binarySearch(now).let { if (it < 0) -it - 1 else it + 1 }
    val (_, dorm) = rememberElectricitySnapshot()
    val collected = remember(dorm.collectedAt) { parseCollectedDateTime(dorm.collectedAt) }
    val fresh = collected != null && collected <= now && collected >= now.minusHours(24)
    val signal = remember(dorm, fresh, today) { dorm.homeSignal(now) }
    val notes = remember(data, signal, dorm, today, events, period) {
        buildList {
            if (signal.fresh) {
                val balance = checkNotNull(dorm.latest).balance
                add(if (signal.depleted) "宿舍电量已耗尽" else String.format(Locale.CHINA, "宿舍剩余 %.1f 度", balance))
            }
            if (data.pendingTimetables.isNotEmpty() && events.orEmpty().any { it.end > now }) add("开学日期待设置")
            val schedule = data.exams.firstOrNull { it.id == term?.id } ?: data.examAgenda(now).schedule
            val pending = schedule?.exams.orEmpty().count { !it.scheduled }
            if (pending > 0) add("$pending 场考试时间待定")
            if (data.unreadChanges.isNotEmpty()) add("${data.unreadChanges.size} 条教务更新")
        }.joinToString("   ·   ")
    }
    val edges = WindowInsets.displayCutout.union(WindowInsets.waterfall).union(WindowInsets.captionBar)
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.White).windowInsetsPadding(edges)) {
        val wide = maxWidth > maxHeight * 1.08f
        val margin = minOf(maxWidth * 0.052f, maxHeight * 0.055f)
        val type = minOf(maxWidth / 22, maxHeight / 24).coerceIn(14.dp, 38.dp)
        Column(Modifier.fillMaxSize().padding(horizontal = margin, vertical = margin * 0.45f)) {
            StandbyHeader(today, term?.weekAt(today), power.battery, type, back)
            Rule(2.dp)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) content@{
                val loaded = events ?: return@content
                val clockHeight = minOf(maxWidth * 0.48f, maxHeight * 0.35f)
                val agendaHeight = if (wide) maxHeight - margin * 2 else maxHeight - clockHeight
                val count = when {
                    agendaHeight >= type * 16 -> 3
                    agendaHeight >= type * 12 -> 2
                    else -> 1
                }
                val agenda = remember(loaded, period, count) { loaded.standbyAgenda(now, count) }
                val month = remember(loaded, today) { standbyMonth(today, loaded) }
                val focus = agenda.firstOrNull()
                val empty = when {
                    data.pendingTimetables.isNotEmpty() -> "在首页设置开学日期"
                    data.terms.isEmpty() && data.exams.isEmpty() -> "在首页同步课表和考表"
                    data.terms.isEmpty() -> "在首页同步课表"
                    else -> "暂无后续安排"
                }
                if (wide) {
                    Row(Modifier.fillMaxSize().padding(vertical = margin), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(0.46f).fillMaxHeight().padding(end = margin),
                            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            if (focus == null) {
                                StandbyClock(now, Modifier.height(agendaHeight * 0.55f))
                                InkText(empty, type * 0.8f, FontWeight.Medium)
                            } else {
                                StandbyClock(now, Modifier.weight(0.38f))
                                MonthCalendar(month, Modifier.weight(0.62f))
                            }
                        }
                        Spacer(Modifier.fillMaxHeight().width(1.dp).background(Color.Black))
                        Box(Modifier.weight(0.54f).padding(start = margin), contentAlignment = Alignment.Center) {
                            if (focus == null) MonthCalendar(month, Modifier.fillMaxSize())
                            else StandbySchedule(agenda, data, now)
                        }
                    }
                } else {
                    val besideCourse = maxWidth >= 480.dp && agendaHeight >= 385.dp
                    Column(Modifier.fillMaxSize()) {
                        StandbyClock(now, Modifier.height(clockHeight))
                        Rule()
                        if (focus == null) {
                            MonthCalendar(month, Modifier.weight(1f).padding(vertical = type * 0.6f))
                            InkText(empty, type * 0.8f, FontWeight.Medium,
                                Modifier.fillMaxWidth().padding(vertical = type * 0.5f), center = true)
                        } else StandbySchedule(agenda, data, now, month.takeIf { besideCourse })
                    }
                }
            }
            if (notes.isNotEmpty()) {
                Rule()
                InkText(notes, type * 0.7f, FontWeight.Bold, Modifier.padding(top = type * 0.45f),
                    color = if (signal.low || signal.depleted) examInk else Color.Black)
            }
        }
    }
}

@Composable
private fun StandbyHeader(today: LocalDate, week: Int?, battery: StandbyBattery?, type: Dp, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(maxOf(48.dp, type * 2.4f)), verticalAlignment = Alignment.CenterVertically) {
        val date = if (type >= 21.dp && week == null) "${today.year}年${today.dayTitle}" else today.dayTitle
        val label = if (week == null) date else "$date   /   第 $week 周"
        InkText(label, type, FontWeight.Bold, Modifier.weight(1f).padding(end = type * 0.6f))
        if (battery != null) BatteryIndicator(battery, type)
        Box(Modifier.size(maxOf(48.dp, type * 2)).semantics { contentDescription = "退出待机" }
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = back),
            contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(maxOf(16.dp, type * 0.72f))) {
                drawLine(Color.Black, Offset.Zero, Offset(size.width, size.height), size.width * 0.12f)
                drawLine(Color.Black, Offset(size.width, 0f), Offset(0f, size.height), size.width * 0.12f)
            }
        }
    }
}

@Composable
private fun BatteryIndicator(battery: StandbyBattery, type: Dp) {
    val color = when {
        battery.source == StandbyPowerSource.Charging || battery.source == StandbyPowerSource.Full -> chargingInk
        battery.percent <= 15 -> examInk
        else -> Color.Black
    }
    val scale = type * 0.75f
    Column(Modifier.padding(end = type * 0.48f).width(type * 6.55f).testTag("待机电池"),
        horizontalAlignment = Alignment.End) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(scale * 1.56f, scale * 0.87f)) {
                val stroke = size.height * 0.11f
                drawRect(color, Offset(stroke / 2, stroke / 2),
                    Size(size.width - 3 * stroke, size.height - stroke), style = Stroke(stroke))
                drawRect(color, Offset(size.width - stroke, size.height * 0.3f), Size(stroke, size.height * 0.4f))
                drawRect(color, Offset(2 * stroke, 2 * stroke),
                    Size((size.width - 6 * stroke) * battery.percent / 100f, size.height - 4 * stroke))
            }
            InkText("${battery.percent}%", scale, FontWeight.Bold, Modifier.padding(start = scale * 0.24f), color = color)
            if (battery.status.isNotEmpty()) {
                InkText(battery.status, scale * 0.94f, FontWeight.Bold, Modifier.padding(start = scale * 0.4f), color = color)
            }
        }
        battery.detail?.let { InkText(it, type * 0.63f, FontWeight.Bold, color = color) }
    }
}

@Composable
private fun StandbyClock(now: LocalDateTime, modifier: Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth().testTag("待机时钟")
        .clearAndSetSemantics { contentDescription = now.format(studyClock) }, contentAlignment = Alignment.Center) {
        val scale = minOf(maxWidth * 0.405f, maxHeight * 0.86f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            ClockPair(now.hour, scale)
            Canvas(Modifier.size(scale * 0.25f, scale * 0.72f)) {
                val radius = size.width * 0.26f
                drawCircle(examInk, radius, Offset(center.x, size.height * 0.24f))
                drawCircle(examInk, radius, Offset(center.x, size.height * 0.76f))
            }
            ClockPair(now.minute, scale)
        }
    }
}

@Composable
private fun ClockPair(number: Int, scale: Dp) {
    val size = with(LocalDensity.current) { scale.toSp() }
    BasicText(number.toString().padStart(2, '0'), Modifier.width(scale * 1.1f), maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = size * 0.7f, maxFontSize = size),
        style = TextStyle(color = Color.Black, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            letterSpacing = (-0.045).em, fontFeatureSettings = "tnum"))
}

@Composable
private fun MonthCalendar(month: List<StandbyDay>, modifier: Modifier) {
    val today = month.first().date
    val offset = today.dayOfWeek.value - 1
    val weeks = (offset + month.size + 6) / 7
    val description = remember(month) {
        val exams = month.filter { it.hasExam }.joinToString("、") { it.date.format(studyDate) }
        val range = "${today.format(studyDate)}至${month.last().date.format(studyDate)}"
        if (exams.isEmpty()) range else "$range，考试日为$exams"
    }
    BoxWithConstraints(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }) {
        val cell = minOf(maxWidth / 7, maxHeight / (weeks + 1))
        Column(Modifier.fillMaxSize()) {
            for (row in 0..weeks) {
                Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    for (column in 0..6) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            if (row == 0) {
                                InkText(weekdays[column].last().toString(), cell * 0.48f, FontWeight.Bold, color = courseInk)
                            } else {
                                val index = (row - 1) * 7 + column - offset
                                month.getOrNull(index)?.let { CalendarDate(it, index == 0, cell) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDate(day: StandbyDay, today: Boolean, cell: Dp) {
    val date = day.date
    val label = if (date.dayOfMonth == 1 && !today) "${date.monthValue}/1" else date.dayOfMonth.toString()
    val background = when {
        today -> Modifier.background(if (day.hasExam) examInk else Color.Black, CircleShape)
        day.hasExam -> Modifier.background(examInk)
        else -> Modifier
    }
    Box(Modifier.size(cell * 0.91f).then(background), contentAlignment = Alignment.Center) {
        InkText(label, cell * 0.49f, if (today || day.hasExam) FontWeight.Bold else FontWeight.Medium,
            color = if (today || day.hasExam) Color.White else Color.Black)
        if (!today && day.hasClass && !day.hasExam) {
            Spacer(Modifier.align(Alignment.BottomCenter).size(cell * 0.55f, cell * 0.085f).background(courseInk))
        }
    }
}

@Composable
private fun StandbySchedule(
    agenda: List<StandbyEvent>, data: ToolkitData, now: LocalDateTime, month: List<StandbyDay>? = null,
) {
    val focus = agenda.first()
    val today = now.toLocalDate()
    val ongoing = focus.start <= now
    val status = when {
        focus.isExam -> if (ongoing) "考试中" else "下一场考试"
        focus.isVisit -> if (ongoing) "见习中" else "下一次见习"
        else -> if (ongoing) "上课中" else "下一节课"
    }
    val session = focus.course?.session
    val meeting = focus.course?.takeIf { focus.isVisit }?.let { data.visitPreparations[it.visitId]?.meeting }
    val location = focus.location.ifBlank { "地点待定" }
    val detail = if (!meeting.isNullOrBlank() && !ongoing) "集合 · $meeting" else session?.teacher.orEmpty()
    val time = focus.start.format(studyClock) + "–" +
        (if (focus.start.toLocalDate() != focus.end.toLocalDate()) "次日 " else "") + focus.end.format(studyClock)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val type = minOf(maxWidth / (if (month == null) 12 else 18), maxHeight / (9.5f + (agenda.size - 1) * 2.6f))
        val rowHeight = type * 2.6f
        val separateLocation = month != null || maxWidth >= type * 18
        val inset = if (month == null) 0.dp else type * 0.52f
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(vertical = inset),
                verticalArrangement = Arrangement.spacedBy(type * 0.42f, Alignment.CenterVertically)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    InkText(status, type * 0.76f, FontWeight.Bold,
                        Modifier.background(focus.ink).padding(horizontal = type * 0.4f, vertical = type * 0.12f), color = Color.White)
                    Spacer(Modifier.weight(1f))
                    InkText(focus.countdown(now), type * 0.82f, FontWeight.Bold,
                        color = if (!ongoing && focus.start <= now.plusMinutes(15)) examInk else focus.ink)
                }
                Row(Modifier.weight(1f, fill = month != null).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(type * 0.6f), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(type * 0.42f, Alignment.CenterVertically)) {
                        InkText(focus.name, type * 1.8f, FontWeight.Bold, Modifier.weight(1f, fill = false), lines = 2)
                        InkText("${focus.day(today)}  $time", type, FontWeight.Bold)
                        InkText(if (detail.isBlank()) location else "$location   ·   $detail",
                            type * 0.94f, FontWeight.SemiBold, lines = 2)
                    }
                    if (month != null) MonthCalendar(month, Modifier.weight(0.72f).fillMaxHeight())
                }
            }
            for (index in 1 until agenda.size) {
                val event = agenda[index]
                Rule()
                FollowingEvent(event, today, event.start <= now, type, separateLocation, Modifier.height(rowHeight))
            }
        }
    }
}

@Composable
private fun FollowingEvent(
    event: StandbyEvent, today: LocalDate, ongoing: Boolean, type: Dp, separateLocation: Boolean, modifier: Modifier,
) {
    val name = when {
        event.isExam -> "考试 · ${event.name}"
        event.isVisit -> "见习 · ${event.name}"
        else -> event.name
    }
    val titleInk = if (event.isExam) examInk else Color.Black
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(type * 0.46f)) {
        Column(Modifier.width(type * if (separateLocation) 3.6f else 3.1f)) {
            InkText(if (ongoing) "进行中" else event.day(today), type * 0.65f, FontWeight.Medium)
            InkText(event.start.format(studyClock), type * 0.98f, FontWeight.Bold, color = event.ink)
        }
        if (separateLocation) {
            InkText(name, type * 1.05f, FontWeight.Bold, Modifier.weight(1f), lines = 2, color = titleInk)
            InkText(event.location, type * 0.75f, FontWeight.SemiBold, Modifier.weight(1f), lines = 2)
        } else {
            Column(Modifier.weight(1f)) {
                InkText(name, type * 0.9f, FontWeight.Bold, color = titleInk)
                if (event.location.isNotBlank()) InkText(event.location, type * 0.68f, FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun Rule(thickness: Dp = 1.dp) {
    Spacer(Modifier.fillMaxWidth().height(thickness).background(Color.Black))
}

@Composable
private fun InkText(
    text: String, size: Dp, weight: FontWeight, modifier: Modifier = Modifier,
    lines: Int = 1, center: Boolean = false, color: Color = Color.Black,
) {
    val limit = with(LocalDensity.current) { size.toSp() }
    BasicText(text, modifier, maxLines = lines, overflow = TextOverflow.Ellipsis,
        style = TextStyle(color = color, fontWeight = weight,
            lineBreak = if (lines > 1) LineBreak.Heading else LineBreak.Simple,
            fontFeatureSettings = "tnum", textAlign = if (center) TextAlign.Center else TextAlign.Start),
        autoSize = TextAutoSize.StepBased(minFontSize = limit * 0.7f, maxFontSize = limit))
}
