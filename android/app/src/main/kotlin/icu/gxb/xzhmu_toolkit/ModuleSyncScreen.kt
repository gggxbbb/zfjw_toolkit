package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect

@Composable
internal fun ModuleSyncScreen(data: ToolkitData, model: ToolkitModel, open: (Destination) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val schedule = remember(context) { ModuleSchedule(context) }
    val revision = preferenceRevision(schedule.preferences)
    val enabled = remember(revision) { CaptureKind.entries.filter { schedule.interval(it) > 0 } }
    val notify = remember(revision) { schedule.notifyChanges }
    var permitted by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<CaptureKind?>(null) }
    LifecycleResumeEffect(context) {
        permitted = AcademicNotifications(context).allowed(updateChannel)
        onPauseOrDispose {}
    }
    fun notifications(active: Boolean) {
        model.run({ schedule.setNotifications(active) }) {
            permitted = AcademicNotifications(context).allowed(updateChannel)
        }
    }
    val grant = rememberNotificationPermission(updateChannel, model) { notifications(true) }
    ToolkitScreen("按模块定时同步", back) { padding ->
        Content(padding, modifier = Modifier.testTag("定时同步内容")) {
            item {
                SettingsGroup("同步频率") {
                    for ((index, kind) in CaptureKind.entries.withIndex()) {
                        val interval = schedule.interval(kind)
                        val report = schedule.report(kind)
                        val description = buildList {
                            add(moduleIntervalLabel(interval))
                            if (report != null && interval > 0) add("${instantLabel(schedule.reportedAt(kind))} · $report")
                        }.joinToString("\n")
                        SettingsRow(kind.label, kind.icon, description, divider = index > 0, enabled = !model.busy,
                            onClick = { editing = kind },
                            trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) })
                    }
                }
            }
            item {
                SettingsGroup("定时同步提醒") {
                    SettingsRow("数据变动时通知", Icons.Rounded.Notifications,
                        "仅显示变化数量，数字徐医需要登录时提醒",
                        trailing = {
                            Switch(notify, { if (it) grant() else notifications(false) }, enabled = !model.busy,
                                modifier = Modifier.semantics { contentDescription = "数据变动时通知" })
                        })
                    if (notify && !permitted) SettingsRow("允许发送提醒", Icons.Rounded.NotificationsOff,
                        divider = true, enabled = !model.busy, onClick = grant)
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (data.syncPreferences.wifiOnly) StatusPill("仅在 Wi-Fi 下同步", Meaning.Info)
                    SecondaryText("关闭应用后由 Android 安排执行，省电模式和网络状况可能延迟同步。")
                    if (enabled.any(schedule::loginNeeded)) {
                        Button({ open(Destination.SyncLogin) }, Modifier.fillMaxWidth()) { Text("登录数字徐医") }
                    }
                    OutlinedButton({ open(Destination.SyncProgress) }, Modifier.fillMaxWidth()) { Text("查看同步进度") }
                }
            }
        }
    }
    editing?.let { kind ->
        ToolkitPickerSheet("${kind.label}同步频率", moduleIntervals, ::moduleIntervalLabel, { editing = null },
            current = schedule.interval(kind)) { minutes ->
            if (minutes == schedule.interval(kind)) editing = null
            else model.run({ schedule.configure(kind, minutes) }) { editing = null }
        }
    }
}
