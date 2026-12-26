package icu.gxb.xzhmu_toolkit

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Switch
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect

internal fun Context.openNoticeSetting(intent: Intent, model: ToolkitModel) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        model.message("请在系统设置中查找徐医工具箱并检查权限")
    }
}

private fun Context.channelIntent(channel: String): Intent =
    if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName).putExtra(Settings.EXTRA_CHANNEL_ID, channel)
    else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())

@Composable
internal fun rememberNotificationPermission(channel: String, model: ToolkitModel, enable: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val notifications = remember(context) { AcademicNotifications(context) }
    val latestEnable by rememberUpdatedState(enable)
    val requestRuntimePermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    var requested by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && notifications.allowed(channel)) latestEnable()
        else model.message("请允许徐医工具箱发送通知后再开启")
    }
    return {
        notifications.createChannel(channel)
        when {
            notifications.allowed(channel) -> latestEnable()
            requestRuntimePermission && !notifications.permitted && !requested -> {
                requested = true
                request.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            !notifications.permitted -> context.openNoticeSetting(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()), model)
            else -> context.openNoticeSetting(context.channelIntent(channel), model)
        }
    }
}

@Composable
internal fun CourseNoticeSettings(model: ToolkitModel) {
    val context = LocalContext.current
    val alarms = model.courseAlarms
    val notifications = remember(context) { AcademicNotifications(context) }
    var active by remember { mutableStateOf(alarms.enabled) }
    var minutes by remember { mutableIntStateOf(alarms.minutes) }
    var allowed by remember { mutableStateOf(notifications.allowed(courseChannel)) }
    var precise by remember { mutableStateOf(alarms.precise) }
    var promoted by remember { mutableStateOf(notifications.promoted) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    fun read() {
        active = alarms.enabled
        minutes = alarms.minutes
        allowed = notifications.allowed(courseChannel)
        precise = alarms.precise
        promoted = notifications.promoted
    }
    LifecycleResumeEffect(alarms) {
        read()
        onPauseOrDispose {}
    }
    fun set(enabled: Boolean, lead: Int = minutes) {
        model.run({ model.configureCourseNotice(enabled, lead) }, onFailure = { read(); model.message(it) }) {
            read()
            choosing = false
        }
    }
    val grant = rememberNotificationPermission(courseChannel, model) { set(true) }
    fun label(lead: Int) = if (lead > 0) "提前 $lead 分钟" else "上课时"
    SettingsGroup("课程提醒") {
        SettingsRow("常驻课程通知", Icons.Rounded.Notifications,
            if (active && !allowed) "系统已关闭通知" else "显示上课地点、倒计时和下一节课",
            trailing = {
                Switch(active, { if (it) grant() else set(false) }, enabled = !model.busy,
                    modifier = Modifier.semantics { contentDescription = "常驻课程通知" })
            })
        if (active && !allowed) SettingsRow("允许发送课程通知", Icons.Rounded.NotificationsOff,
            divider = true, enabled = !model.busy, onClick = grant)
        if (active && allowed) {
            SettingsRow("开始显示", Icons.Rounded.Schedule, label(minutes), divider = true,
                enabled = !model.busy, onClick = { choosing = true })
            if (Build.VERSION.SDK_INT >= 36) {
                val intent = remember(context) {
                    Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        .takeIf { it.resolveActivity(context.packageManager) != null }
                }
                SettingsRow("实时更新", Icons.Rounded.NotificationsActive,
                    when {
                        promoted -> "系统允许突出显示"
                        intent != null -> "点按管理实时更新"
                        else -> "当前系统使用普通常驻通知"
                    }, divider = true, onClick = intent?.let { { context.openNoticeSetting(it, model) } })
            }
            if (Build.VERSION.SDK_INT >= 31 && !precise) {
                SettingsRow("允许准时切换", Icons.Rounded.Alarm, "未授予精确闹钟权限，系统可能延迟更新",
                    divider = true, onClick = {
                        context.openNoticeSetting(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            "package:${context.packageName}".toUri()), model)
                    })
            }
            if (model.data?.terms.isNullOrEmpty()) {
                SettingsRow("等待设置课表", Icons.Rounded.CalendarMonth, "设置开学日期后开始提醒", divider = true)
            }
        }
    }
    if (choosing) ToolkitPickerSheet("开始显示", courseLeadMinutes, ::label, { choosing = false }, current = minutes) {
        set(true, it)
    }
}
