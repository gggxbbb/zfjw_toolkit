package icu.gxb.xzhmu_toolkit

import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import kotlin.math.roundToInt

internal enum class StandbyPowerSource { Battery, Charging, Full, Plugged }

internal data class StandbyBattery(
    val percent: Int,
    val source: StandbyPowerSource,
    val minutes: Long? = null,
) {
    val status get() = when (source) {
        StandbyPowerSource.Full -> "已充满"
        StandbyPowerSource.Charging -> "充电中"
        StandbyPowerSource.Plugged -> "已接电"
        StandbyPowerSource.Battery -> ""
    }

    val detail get() = when (source) {
        StandbyPowerSource.Charging -> minutes?.let { "约${duration(it)}充满" }
        StandbyPowerSource.Battery -> minutes?.let { "预计剩余${duration(it)}" } ?: "正在估算续航"
        StandbyPowerSource.Plugged -> "未充电"
        StandbyPowerSource.Full -> null
    }

    private fun duration(value: Long): String {
        val hours = value / 60
        val minutes = value % 60
        return when {
            hours >= 24 -> "${hours / 24}天" + if (hours % 24 > 0) "${hours % 24}小时" else ""
            hours >= 1 -> "${hours}小时" + if (minutes > 0) "${minutes}分" else ""
            else -> "${minutes.coerceAtLeast(1)}分钟"
        }
    }
}

// 随待机页面保留采样，转动设备时继续计时，退出页面后释放。
internal class StandbyBatteryModel : ViewModel() {
    private val drain = StandbyDischarge()
    private var sampledAt: Long? = null
    var battery by mutableStateOf<StandbyBattery?>(null)
        private set

    fun reset() {
        drain.clear()
        sampledAt = null
        battery = null
    }

    fun batteryChanged(intent: Intent, manager: BatteryManager) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (!intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true) || scale <= 0 || level !in 0..scale) {
            reset()
            return
        }
        val percent = (100.0 * level / scale).roundToInt()
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val source = when {
            !plugged -> StandbyPowerSource.Battery
            status == BatteryManager.BATTERY_STATUS_FULL -> StandbyPowerSource.Full
            status == BatteryManager.BATTERY_STATUS_CHARGING -> StandbyPowerSource.Charging
            else -> StandbyPowerSource.Plugged
        }
        val previous = battery
        if (previous?.source == source && previous.percent == percent) return
        if (previous?.source != source) reset()
        battery = StandbyBattery(percent, source, battery?.minutes)
        sample(manager, force = source == StandbyPowerSource.Charging)
    }

    // 复用系统的整分钟广播。充电和放电分开计时，电量计仅在电池供电时读取。
    fun sample(manager: BatteryManager, force: Boolean = false) {
        val current = battery ?: return
        val now = SystemClock.elapsedRealtime()
        val last = sampledAt
        if (!force && last != null && now - last < 5 * 60_000L) return
        val estimate = when (current.source) {
            StandbyPowerSource.Battery -> {
                val charge = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
                drain.record(now, current.percent, charge.takeIf { it > 0 })
            }
            StandbyPowerSource.Charging -> if (Build.VERSION.SDK_INT >= 28) {
                manager.computeChargeTimeRemaining().takeIf { it > 0 }?.let { (it + 59_999L) / 60_000L }
            } else null
            else -> return
        }
        sampledAt = now
        battery = current.copy(minutes = estimate)
    }
}
