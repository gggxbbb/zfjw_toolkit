package icu.gxb.xzhmu_toolkit

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ElectricBolt
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import kotlin.math.abs

private const val wanxiaoEndpoint = "https://xqh5.17wanxiao.com/smartWaterAndElectricityService/SWAEServlet"
private const val defaultLowBalanceKwh = 10.0
private const val defaultLowDays = 3.0
internal const val autoRefreshIntervalMillis = 30 * 60 * 1000L
private const val dormForegroundDebounceMillis = 2_000L
internal const val electricityPricePerKwh = 0.548

internal data class DormAccount(val school: String, val account: String)

internal data class DormRoomOption(val id: String, val name: String)

internal data class DormDailyUsage(
    val date: String,
    val weekday: String,
    val use: Double,
    val epochMillis: Long = 0L,
) {
    fun toJson() = jsonObject("date" to date, "weekday" to weekday, "use" to use, "epochMillis" to epochMillis)

    companion object {
        fun fromJson(json: JSONObject?): DormDailyUsage? {
            if (json == null) return null
            val date = json.text("date")
            val use = json.optDouble("use", Double.NaN).takeIf { it.isFinite() && it >= 0.0 } ?: return null
            if (date.isBlank()) return null
            return DormDailyUsage(date, json.text("weekday"), use, json.optLong("epochMillis", 0L))
        }
    }
}

internal data class DormMonthlyUsage(val yearMonth: String, val use: Double) {
    fun toJson() = jsonObject("yearMonth" to yearMonth, "use" to use)

    companion object {
        fun fromJson(json: JSONObject?): DormMonthlyUsage? {
            if (json == null) return null
            val yearMonth = json.text("yearMonth")
            val use = json.optDouble("use", Double.NaN).takeIf { it.isFinite() && it >= 0.0 } ?: return null
            if (yearMonth.isBlank()) return null
            return DormMonthlyUsage(yearMonth, use)
        }
    }
}

internal data class DormMonthDetail(
    val yearMonth: String,
    val monthUse: Double,
    val days: List<DormDailyUsage>,
)

internal data class DormPageDetails(
    val meterType: String,
    val balance: Double,
    val todayUse: Double?,
    val collectedAt: String,
    val meterStatus: String,
    val weeklyUsage: List<DormDailyUsage>,
    val monthlyUsage: List<DormMonthlyUsage>,
)

internal enum class DormAutoRefreshPolicy(
    val key: String,
    val label: String,
    val description: String,
) {
    EveryOpen("every_open", "每次打开自动刷新", "每次启动或回到应用时自动查询最新电量"),
    Interval30m("interval_30m", "每 30 分钟自动刷新", "距离上次查询满 30 分钟后再自动刷新"),
    ManualOnly("manual", "仅手动刷新", "不自动联网，仅点击刷新按钮时查询");

    companion object {
        fun fromKey(raw: String?): DormAutoRefreshPolicy =
            entries.firstOrNull { it.key == raw } ?: EveryOpen
    }
}

internal class DormRefreshScheduler {
    private var lastAttemptElapsed: Long? = null

    /**
     * Decides whether a foreground resume should trigger a dorm electricity refresh
     * under the user's independent dorm refresh policy, ignoring academic sync settings.
     */
    fun shouldRefresh(
        configured: Boolean,
        policy: DormAutoRefreshPolicy,
        lastReadingTime: Long,
        nowMillis: Long,
        elapsedMillis: Long,
        inFlight: Boolean,
    ): Boolean {
        if (!configured || inFlight || policy == DormAutoRefreshPolicy.ManualOnly) return false
        val previous = lastAttemptElapsed
        if (previous != null && elapsedMillis - previous < dormForegroundDebounceMillis) return false
        if (policy == DormAutoRefreshPolicy.Interval30m && lastReadingTime > 0L &&
            nowMillis - lastReadingTime < autoRefreshIntervalMillis
        ) {
            return false
        }
        lastAttemptElapsed = elapsedMillis
        return true
    }
}

internal data class DormRoomTarget(
    val zoneId: String,
    val zoneName: String,
    val buildId: String,
    val buildName: String,
    val floorId: String,
    val floorName: String,
    val roomId: String,
    val roomName: String,
    val fullName: String = listOf(zoneName, buildName, floorName, roomName).filter(String::isNotBlank).joinToString("_"),
) {
    fun toJson() = jsonObject(
        "zoneId" to zoneId, "zoneName" to zoneName,
        "buildId" to buildId, "buildName" to buildName,
        "floorId" to floorId, "floorName" to floorName,
        "roomId" to roomId, "roomName" to roomName,
        "fullName" to fullName,
    )

    companion object {
        fun fromJson(json: JSONObject?) = json?.let {
            val zoneId = it.text("zoneId")
            val buildId = it.text("buildId")
            val floorId = it.text("floorId")
            val roomId = it.text("roomId")
            if (zoneId.isBlank() || buildId.isBlank() || floorId.isBlank() || roomId.isBlank()) null
            else DormRoomTarget(
                zoneId, it.text("zoneName"), buildId, it.text("buildName"),
                floorId, it.text("floorName"), roomId, it.text("roomName"),
                it.text("fullName").ifBlank {
                    listOf(it.text("zoneName"), it.text("buildName"), it.text("floorName"), it.text("roomName"))
                        .filter(String::isNotBlank).joinToString("_")
                },
            )
        }
    }
}

internal data class DormBindingResult(val verify: String, val roomName: String, val rebound: Boolean)

internal data class DormQueryResult(
    val meter: DormMeter,
    val reading: ElectricityReading,
    val rebound: Boolean,
    val details: DormPageDetails? = null,
    val roomVerify: String = "",
)

internal data class ElectricityReading(val time: Long, val balance: Double)

internal data class DormMeter(val account: String, val school: String, val room: String, val type: String)

internal data class ElectricityAlert(val lowBalance: Boolean, val lowTime: Boolean) {
    val hasAlert get() = lowBalance || lowTime
}

internal data class DormUsageChange(val yesterday: Double, val median: Double) {
    val increased get() = yesterday > median
}

internal data class DormHomeSignal(
    val fresh: Boolean = false,
    val depleted: Boolean = false,
    val alert: ElectricityAlert = ElectricityAlert(false, false),
    val usageChange: DormUsageChange? = null,
    val todayUse: Double? = null,
) {
    val low get() = alert.hasAlert
}

internal data class DormElectricitySnapshot(
    val account: DormAccount?,
    val targetRoom: DormRoomTarget?,
    val currentRoom: String,
    val meterType: String,
    val readings: List<ElectricityReading>,
    val thresholdKwh: Double,
    val thresholdDays: Double,
    val lastReboundAt: Long,
    val lastError: String,
    val todayUse: Double? = null,
    val collectedAt: String = "",
    val meterStatus: String = "",
    val roomVerify: String = "",
    val weeklyUsage: List<DormDailyUsage> = emptyList(),
    val monthlyUsage: List<DormMonthlyUsage> = emptyList(),
    val autoRefreshPolicy: DormAutoRefreshPolicy = DormAutoRefreshPolicy.EveryOpen,
) {
    val configured get() = account != null
    val latest get() = readings.lastOrNull()
    val referenceDate: LocalDate?
        get() = parseCollectedDate(collectedAt)
            ?: latest?.let { Instant.ofEpochMilli(it.time).atZone(campusZone).toLocalDate() }
    val remainingDays get() = electricityDays(readings, weeklyUsage, referenceDate)
    val dailyUsage get() = electricityDailyUsage(readings, weeklyUsage, referenceDate)
    val alert get() = latest?.let { evaluateElectricityAlert(it.balance, remainingDays, thresholdKwh, thresholdDays) }
        ?: ElectricityAlert(false, false)
    val meterLabel get() = when (meterType) {
        "51101" -> "联网电"
        "51102" -> "IC卡电"
        else -> ""
    }
}

internal fun DormElectricitySnapshot.homeSignal(now: LocalDateTime): DormHomeSignal {
    val balance = latest?.balance ?: return DormHomeSignal()
    val collected = parseCollectedDateTime(collectedAt) ?: return DormHomeSignal()
    if (!configured || collected < now.minusHours(24) || collected > now) return DormHomeSignal()
    val collectedToday = collected.toLocalDate() == now.toLocalDate()
    return DormHomeSignal(
        fresh = true,
        depleted = balance <= 0.0,
        alert = alert,
        usageChange = if (collectedToday) yesterdayUsageChange(weeklyUsage, now.toLocalDate()) else null,
        todayUse = todayUse.takeIf { collectedToday },
    )
}

private fun yesterdayUsageChange(weeklyUsage: List<DormDailyUsage>, today: LocalDate): DormUsageChange? {
    fun usageOn(date: LocalDate) = weeklyUsage.firstOrNull { isReferenceDay(it, date) }?.use
    val yesterday = today.minusDays(1)
    val used = usageOn(yesterday) ?: return null
    val previous = (1L..5L).mapNotNull { usageOn(yesterday.minusDays(it)) }.sorted()
    if (previous.size < 3) return null
    val middleSum = previous[(previous.size - 1) / 2].toBigDecimal() + previous[previous.size / 2].toBigDecimal()
    val median = middleSum.divide(2.toBigDecimal())
    val difference = (used.toBigDecimal() - median).abs()
    if (median.signum() == 0 || difference < 2.toBigDecimal() || difference + difference < median) return null
    return DormUsageChange(used, median.toDouble())
}

/**
 * Extracts minimal school and student account credentials from a 17wanxiao WeCom jump link,
 * checking both standard query parameters and hash-fragment query parameters.
 */
internal fun parseWanxiaoLink(raw: String): DormAccount {
    val trimmed = raw.trim()
    val uri = runCatching { URI(trimmed) }.getOrElse {
        throw IllegalArgumentException("请输入企业微信中的 17wanxiao HTTPS 链接")
    }
    val host = uri.host.orEmpty().lowercase(Locale.ROOT)
    require(uri.scheme.equals("https", ignoreCase = true) && (host == "17wanxiao.com" || host.endsWith(".17wanxiao.com"))) {
        "请输入企业微信中的 17wanxiao HTTPS 链接"
    }
    val candidates = linkedMapOf<String, String>()
    fun collect(rawQuery: String?) {
        if (rawQuery.isNullOrBlank()) return
        for (pair in rawQuery.split('&')) {
            if (pair.isBlank()) continue
            val eq = pair.indexOf('=')
            val key = (if (eq >= 0) pair.substring(0, eq) else pair)
                .let { URLDecoder.decode(it, "UTF-8") }.trim().lowercase(Locale.ROOT)
            val value = (if (eq >= 0) pair.substring(eq + 1) else "")
                .let { URLDecoder.decode(it, "UTF-8") }.trim()
            if (key.isNotEmpty() && value.isNotEmpty()) candidates.putIfAbsent(key, value)
        }
    }
    collect(uri.rawQuery)
    val fragment = uri.rawFragment.orEmpty()
    val queryStart = fragment.indexOf('?')
    if (queryStart >= 0) collect(fragment.substring(queryStart + 1))
    val school = candidates["customerid"] ?: candidates["customercode"] ?: error("链接缺少学校编号（customerid）")
    val account = candidates["outid"] ?: candidates["account"] ?: error("链接缺少学号（outid）")
    return DormAccount(school, account)
}

/**
 * Resolves the active room verification token or silently restores the configured target room
 * when the 17wanxiao backend drifts back to a stale binding.
 */
internal fun resolveOrRepairBinding(
    target: DormRoomTarget?,
    execute: (method: String, fields: Array<out Pair<String, String>>) -> JSONObject,
): DormBindingResult {
    val binding = execute("getbindroom", emptyArray())
    val flag = binding.optString("existflag").trim()
    if (target == null) {
        return when (flag) {
            "1" -> {
                val verify = binding.optString("roomverify").trim()
                val room = binding.optString("roomfullname").trim()
                check(verify.isNotBlank()) { "绑定记录缺少房间标识" }
                DormBindingResult(verify, room, rebound = false)
            }
            "2" -> {
                val first = binding.optJSONArray("roomlist")?.objects()?.firstOrNull()
                    ?: error("账号绑定的房间列表为空")
                val verify = first.optString("roomverify").trim()
                val room = first.optString("roomfullname").trim()
                check(verify.isNotBlank()) { "绑定记录缺少房间标识" }
                DormBindingResult(verify, room, rebound = false)
            }
            "0" -> error("当前账号尚未绑定宿舍，请在下方选择目标宿舍")
            else -> error("未知的宿舍绑定状态：$flag")
        }
    }
    val expected = target.fullName.trim()
    if (flag == "1" && binding.optString("roomfullname").trim() == expected) {
        val verify = binding.optString("roomverify").trim()
        check(verify.isNotBlank()) { "绑定记录缺少房间标识" }
        return DormBindingResult(verify, expected, rebound = false)
    }
    when (flag) {
        "1" -> {
            val verify = binding.optString("roomverify").trim()
            check(verify.isNotBlank()) { "无法自动解绑：当前绑定缺少房间标识" }
            execute("unbindroom", arrayOf("roomverify" to verify))
        }
        "2" -> {
            val verifies = binding.optJSONArray("roomlist")?.objects().orEmpty()
                .map { it.optString("roomverify").trim() }
                .filter(String::isNotBlank)
            check(verifies.isNotEmpty()) { "无法自动解绑：多房间列表缺少房间标识" }
            execute("unbindroom", arrayOf("roomverifylist" to verifies.joinToString(",")))
        }
        "0" -> Unit
        else -> error("无法自动恢复绑定：未知状态 $flag")
    }
    execute(
        "bindroom",
        arrayOf(
            "zoneid" to target.zoneId,
            "buildid" to target.buildId,
            "floorid" to target.floorId,
            "roomnum" to target.roomId,
        ),
    )
    val verified = execute("getbindroom", emptyArray())
    val verifiedFlag = verified.optString("existflag").trim()
    val verifiedRoom = verified.optString("roomfullname").trim()
    val verifiedToken = verified.optString("roomverify").trim()
    check(verifiedFlag == "1" && verifiedRoom == expected && verifiedToken.isNotBlank()) {
        "自动恢复绑定后校验失败：当前绑定为 ${verifiedRoom.ifBlank { "空" }}"
    }
    return DormBindingResult(verifiedToken, verifiedRoom, rebound = true)
}

internal class WanxiaoClient(private val credentials: DormAccount) {
    fun command(method: String, vararg fields: Pair<String, String>): JSONObject {
        val now = LocalDateTime.now(campusZone)
        val payload = JSONObject().put("cmd", method).put("account", credentials.account)
            .put("timestamp", now.format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss")) + now.nano / 1_000_000)
        fields.forEach { (key, value) -> payload.put(key, value) }
        val form = mapOf("param" to payload.toString(), "customercode" to credentials.school, "method" to method)
            .entries.joinToString("&") { (key, value) -> "$key=${URLEncoder.encode(value, "UTF-8")}" }
        val connection = URL(wanxiaoEndpoint).openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 20_000
            connection.readTimeout = 20_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
            connection.outputStream.use { it.write(form.toByteArray()) }
            check(connection.responseCode == 200) { "电量服务返回 HTTP ${connection.responseCode}" }
            val bytes = connection.inputStream.use { it.readBytes() }
            val response = try {
                Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            } catch (_: CharacterCodingException) {
                bytes.toString(charset("GB18030"))
            }
            val envelope = JSONObject(response)
            check(envelope.optString("result_") == "true") { "电量服务拒绝请求" }
            val body = JSONObject(envelope.get("body").toString())
            check(body.optString("result") == "0") {
                body.optString("message").takeIf(String::isNotBlank) ?: "电量服务未能完成查询"
            }
            return body
        } finally {
            connection.disconnect()
        }
    }

    private fun login() {
        command("login", "outid" to credentials.account)
    }

    private fun options(method: String, vararg fields: Pair<String, String>): List<DormRoomOption> {
        login()
        val array = command(method, *fields).optJSONArray("data") ?: JSONArray()
        return array.objects().mapNotNull { item ->
            val id = item.optString("id").trim()
            val name = item.optString("name").trim()
            if (id.isNotBlank() && name.isNotBlank()) DormRoomOption(id, name) else null
        }
    }

    fun zones(): List<DormRoomOption> = options("getzonelist")
    fun buildings(zoneId: String): List<DormRoomOption> = options("getbuildlist", "zoneid" to zoneId)
    fun floors(buildId: String): List<DormRoomOption> = options("getfloorlist", "buildid" to buildId)
    fun rooms(floorId: String): List<DormRoomOption> = options("getroomnumlist", "floorid" to floorId)

    fun query(target: DormRoomTarget?): DormQueryResult {
        login()
        val binding = resolveOrRepairBinding(target) { method, fields -> command(method, *fields) }
        val page = command("getstuindexpage", "roomverify" to binding.verify)
        check(page.optString("roomverify").trim() == binding.verify) { "读数所属房间无法确认" }
        val details = parseDormPageDetails(page)
        val roomName = binding.roomName.ifBlank { page.optString("roomfullname").trim() }
        check(roomName.isNotBlank()) { "未能识别宿舍名称" }
        return DormQueryResult(
            DormMeter(credentials.account, credentials.school, roomName, details.meterType),
            ElectricityReading(System.currentTimeMillis(), details.balance),
            binding.rebound,
            details = details,
            roomVerify = binding.verify,
        )
    }

    fun monthDetail(target: DormRoomTarget?, cachedRoomVerify: String, yearMonth: String): DormMonthDetail {
        login()
        val verify = cachedRoomVerify.ifBlank {
            resolveOrRepairBinding(target) { method, fields -> command(method, *fields) }.verify
        }
        val normalizedMonth = yearMonth.trim().replace('.', '-')
        val body = command(
            "getusedetail",
            "roomverify" to verify,
            "businesstype" to "0",
            "yearmonth" to normalizedMonth,
        )
        return parseDormMonthDetail(body)
    }
}

internal class ElectricityHistory(context: Context) {
    val storage = context.getSharedPreferences("dorm_electricity", Context.MODE_PRIVATE)
    val room get() = storage.getString("room", "").orEmpty()
    val meterType get() = storage.getString("meter_type", "").orEmpty()
    val threshold get() = storage.getString("threshold", defaultLowBalanceKwh.toString())!!.toDoubleOrNull() ?: defaultLowBalanceKwh
    val minDays get() = storage.getString("min_days", defaultLowDays.toString())!!.toDoubleOrNull() ?: defaultLowDays
    val lastReboundAt get() = storage.getLong("last_rebound_at", 0L)
    val lastError get() = storage.getString("last_error", "").orEmpty()
    val todayUse get() = storage.getString("today_use", null)?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
    val collectedAt get() = storage.getString("collected_at", "").orEmpty()
    val meterStatus get() = storage.getString("meter_status", "").orEmpty()
    val roomVerify get() = storage.getString("room_verify", "").orEmpty()
    val autoRefreshPolicy get() = DormAutoRefreshPolicy.fromKey(storage.getString("auto_refresh_policy", null))

    val account: DormAccount?
        get() {
            val school = storage.getString("school", null)?.takeIf(String::isNotBlank) ?: return null
            val outId = storage.getString("account", null)?.takeIf(String::isNotBlank) ?: return null
            return DormAccount(school, outId)
        }

    val targetRoom: DormRoomTarget?
        get() = storage.getString("target_room_json", null)?.let {
            runCatching { DormRoomTarget.fromJson(JSONObject(it)) }.getOrNull()
        }

    val isConfigured get() = account != null

    fun weeklyUsage(): List<DormDailyUsage> {
        val array = runCatching { JSONArray(storage.getString("weekly_usage", "[]")) }.getOrDefault(JSONArray())
        return array.objects().mapNotNull(DormDailyUsage::fromJson)
    }

    fun monthlyUsage(): List<DormMonthlyUsage> {
        val array = runCatching { JSONArray(storage.getString("monthly_usage", "[]")) }.getOrDefault(JSONArray())
        return array.objects().mapNotNull(DormMonthlyUsage::fromJson)
    }

    fun snapshot() = DormElectricitySnapshot(
        account, targetRoom, room, meterType, readings(), threshold, minDays, lastReboundAt, lastError,
        todayUse, collectedAt, meterStatus, roomVerify, weeklyUsage(), monthlyUsage(), autoRefreshPolicy,
    )

    fun saveAccount(value: DormAccount) {
        require(value.school.isNotBlank() && value.account.isNotBlank())
        storage.edit().putString("school", value.school).putString("account", value.account).apply()
    }

    fun setTargetRoom(value: DormRoomTarget?) {
        val editor = storage.edit()
        if (value == null) editor.remove("target_room_json").remove("target")
        else editor.putString("target_room_json", value.toJson().toString()).putString("target", value.fullName)
        editor.apply()
    }

    fun setThreshold(value: Double) {
        require(value.isFinite() && value >= 0)
        storage.edit().putString("threshold", value.toString()).apply()
    }

    fun setMinDays(value: Double) {
        require(value.isFinite() && value >= 0)
        storage.edit().putString("min_days", value.toString()).apply()
    }

    fun setAutoRefreshPolicy(policy: DormAutoRefreshPolicy) {
        storage.edit().putString("auto_refresh_policy", policy.key).apply()
    }

    fun setError(message: String) {
        storage.edit().putString("last_error", message).apply()
    }

    fun readings(): List<ElectricityReading> {
        val entries = JSONArray(storage.getString("readings", "[]"))
        return List(entries.length()) {
            val entry = entries.getJSONArray(it)
            ElectricityReading(entry.getLong(0), entry.getDouble(1))
        }
    }

    fun record(
        meter: DormMeter,
        reading: ElectricityReading,
        rebound: Boolean = false,
        details: DormPageDetails? = null,
        roomVerify: String = "",
    ) = synchronized(writeLock) {
        require(meter.room.isNotBlank() && meter.account.isNotBlank() && meter.school.isNotBlank())
        require(meter.type in setOf("51101", "51102"))
        require(reading.balance.isFinite() && reading.time > 0)
        val identity = JSONArray(listOf(meter.school, meter.account, meter.room, meter.type)).toString()
        val sameMeter = storage.getString("meter", null) == identity
        val previous = if (sameMeter) readings() else emptyList()
        val entries = JSONArray()
        (previous + reading).associateBy { it.time }.values.sortedBy { it.time }.takeLast(120).forEach {
            entries.put(JSONArray(listOf(it.time, it.balance)))
        }
        val editor = storage.edit()
            .putString("meter", identity)
            .putString("room", meter.room)
            .putString("meter_type", meter.type)
            .putString("readings", entries.toString())
            .remove("last_error")
        if (!sameMeter && details == null) {
            editor.remove("today_use").remove("collected_at").remove("meter_status")
                .remove("weekly_usage").remove("monthly_usage").remove("room_verify")
        }
        if (details != null) {
            if (details.todayUse != null) editor.putString("today_use", details.todayUse.toString())
            else editor.remove("today_use")
            editor.putString("collected_at", details.collectedAt)
            editor.putString("meter_status", details.meterStatus)
            val weeklyJson = JSONArray()
            details.weeklyUsage.forEach { weeklyJson.put(it.toJson()) }
            editor.putString("weekly_usage", weeklyJson.toString())
            val monthlyJson = JSONArray()
            details.monthlyUsage.forEach { monthlyJson.put(it.toJson()) }
            editor.putString("monthly_usage", monthlyJson.toString())
        }
        if (roomVerify.isNotBlank()) editor.putString("room_verify", roomVerify)
        if (rebound) editor.putLong("last_rebound_at", reading.time)
        editor.apply()
    }

    fun clearAll() = synchronized(writeLock) {
        storage.edit().clear().apply()
    }

    private companion object { val writeLock = Any() }
}

private fun selectElectricityMeter(page: JSONObject): JSONObject {
    val list = page.getJSONArray("modlist")
    val meters = List(list.length(), list::getJSONObject)
    return sequenceOf("51101", "51102").firstNotNullOfOrNull { type ->
        meters.firstOrNull { it.optString("accode") == type }
    } ?: error("未找到电表")
}

internal fun electricityBalance(page: JSONObject): Pair<String, Double> {
    val meter = selectElectricityMeter(page)
    val balance = meter.optString("odd").toDoubleOrNull()?.takeIf(Double::isFinite)
        ?: error("电表暂未提供有效读数")
    return meter.optString("accode") to balance
}

private fun mergeDailyUsageEntries(entries: List<DormDailyUsage>, sortDescending: Boolean): List<DormDailyUsage> {
    val merged = linkedMapOf<String, DormDailyUsage>()
    for (entry in entries) {
        val key = entry.date
        val existing = merged[key]
        if (existing == null) {
            merged[key] = entry
        } else {
            merged[key] = existing.copy(
                weekday = existing.weekday.ifBlank { entry.weekday },
                use = existing.use + entry.use,
                epochMillis = if (existing.epochMillis > 0L) existing.epochMillis else entry.epochMillis,
            )
        }
    }
    val list = merged.values.toList()
    return when {
        sortDescending -> list.sortedByDescending { it.date }
        list.all { it.epochMillis > 0L } -> list.sortedBy { it.epochMillis }
        else -> list
    }
}

internal fun parseDormPageDetails(page: JSONObject): DormPageDetails {
    val meter = selectElectricityMeter(page)
    val type = meter.optString("accode").trim()
    val balance = meter.optString("odd").toDoubleOrNull()?.takeIf(Double::isFinite)
        ?: error("电表暂未提供有效读数")
    val todayUse = meter.optString("todayuse").toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
    val collectedAt = meter.optString("collecdate").trim().ifBlank { page.optString("collecdate").trim() }
    val meterStatus = meter.optString("modstatus").trim()

    val rawWeekly = meter.optJSONArray("weekuselist")?.objects().orEmpty().mapNotNull { item ->
        val date = item.optString("date").trim().ifBlank { item.optString("daydate").trim() }
        val use = (item.optString("use").toDoubleOrNull() ?: item.optString("dayuse").toDoubleOrNull())
            ?.takeIf { it.isFinite() && it >= 0.0 }
        if (date.isBlank() || use == null) null
        else DormDailyUsage(
            date = date,
            weekday = item.optString("weekday").trim(),
            use = use,
            epochMillis = item.optJSONObject("formatweek")?.optLong("time", 0L) ?: 0L,
        )
    }
    val weeklyUsage = mergeDailyUsageEntries(rawWeekly, sortDescending = false)

    val monthTotals = linkedMapOf<String, Double>()
    for (item in meter.optJSONArray("monthuselist")?.objects().orEmpty()) {
        val ym = item.optString("yearmonth").trim().replace('.', '-')
        val use = item.optString("monthuse").toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
        if (ym.isNotBlank() && use != null) {
            monthTotals[ym] = (monthTotals[ym] ?: 0.0) + use
        }
    }
    val monthlyUsage = monthTotals.entries.sortedBy { it.key }.map { DormMonthlyUsage(it.key, it.value) }
    return DormPageDetails(type, balance, todayUse, collectedAt, meterStatus, weeklyUsage, monthlyUsage)
}

internal fun parseDormMonthDetail(body: JSONObject): DormMonthDetail {
    val yearMonth = body.optString("yearmonth").trim().replace('.', '-')
    val rawDays = body.optJSONArray("dayuselist")?.objects().orEmpty().mapNotNull { item ->
        val date = item.optString("date").trim().ifBlank { item.optString("daydate").trim() }
        val use = (item.optString("dayuse").toDoubleOrNull() ?: item.optString("use").toDoubleOrNull())
            ?.takeIf { it.isFinite() && it >= 0.0 }
        if (date.isBlank() || use == null) null
        else DormDailyUsage(date = date, weekday = item.optString("weekday").trim(), use = use)
    }
    val days = mergeDailyUsageEntries(rawDays, sortDescending = true)
    val monthUse = body.optString("monthuse").toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
        ?: days.sumOf { it.use }
    return DormMonthDetail(yearMonth, monthUse, days)
}

private val collectedDateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
private val collectedShortFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA)

internal fun parseCollectedDateTime(collectedAt: String): LocalDateTime? {
    val trimmed = collectedAt.trim()
    if (trimmed.isBlank()) return null
    return runCatching { LocalDateTime.parse(trimmed, collectedDateTimeFormatter) }.getOrNull()
}

internal fun parseCollectedDate(collectedAt: String): LocalDate? =
    parseCollectedDateTime(collectedAt)?.toLocalDate()
        ?: collectedAt.trim().takeIf { it.length >= 10 }?.substring(0, 10)?.let {
            runCatching { LocalDate.parse(it) }.getOrNull()
        }

internal fun serverDailyUsage(weeklyUsage: List<DormDailyUsage>, referenceDate: LocalDate? = null): Double? {
    if (weeklyUsage.isEmpty()) return null
    val completed = weeklyUsage.filterNot { isReferenceDay(it, referenceDate) }.dropWhile { it.use <= 0.0 }
    if (completed.isEmpty()) return null
    val avg = completed.sumOf { it.use } / completed.size
    return avg.takeIf { it.isFinite() && it > 0.0 }
}

private data class UsageSample(val days: Double, val used: Double, val latestBalance: Double)

private fun recentUsageSample(history: List<ElectricityReading>): UsageSample? {
    val ordered = history.associateBy { it.time }.values.sortedBy { it.time }
    val latest = ordered.lastOrNull() ?: return null
    val day = 86_400_000L
    var first = latest
    for (reading in ordered.asReversed().drop(1)) {
        if (latest.time - reading.time > 14 * day || reading.balance < first.balance) break
        first = reading
    }
    val elapsed = latest.time - first.time
    val used = first.balance - latest.balance
    return if (elapsed >= day && used > 0) UsageSample(elapsed.toDouble() / day, used, latest.balance) else null
}

internal fun electricityDailyUsage(
    history: List<ElectricityReading>,
    weeklyUsage: List<DormDailyUsage> = emptyList(),
    referenceDate: LocalDate? = null,
): Double? = serverDailyUsage(weeklyUsage, referenceDate)
    ?: recentUsageSample(history)?.let { it.used / it.days }

internal fun electricityDays(
    history: List<ElectricityReading>,
    weeklyUsage: List<DormDailyUsage> = emptyList(),
    referenceDate: LocalDate? = null,
): Double? {
    val latest = history.maxByOrNull { it.time } ?: return null
    if (latest.balance <= 0) return 0.0
    val serverDaily = serverDailyUsage(weeklyUsage, referenceDate)
    if (serverDaily != null) return latest.balance / serverDaily
    val sample = recentUsageSample(history) ?: return null
    return sample.latestBalance / sample.used * sample.days
}

internal fun electricityCost(kwh: Double): Double = kwh * electricityPricePerKwh

internal fun formatElectricityCost(kwh: Double): String {
    val cost = electricityCost(kwh)
    return if (cost < 0) String.format(Locale.CHINA, "-¥%.2f", -cost)
    else String.format(Locale.CHINA, "¥%.2f", cost)
}

internal fun evaluateElectricityAlert(
    balance: Double,
    remainingDays: Double?,
    minBalanceKwh: Double,
    minRemainingDays: Double,
): ElectricityAlert = ElectricityAlert(
    lowBalance = minBalanceKwh > 0 && balance < minBalanceKwh,
    lowTime = minRemainingDays > 0 && remainingDays != null && remainingDays < minRemainingDays,
)

@Composable
internal fun rememberElectricitySnapshot(): Pair<ElectricityHistory, DormElectricitySnapshot> {
    val context = LocalContext.current
    val history = remember(context) { ElectricityHistory(context) }
    val revision = preferenceRevision(history.storage)
    val snapshot = remember(history, revision) { history.snapshot() }
    return history to snapshot
}

internal suspend fun refreshDormElectricity(history: ElectricityHistory): Result<DormQueryResult> = try {
    val account = requireNotNull(history.account) { "请先在设置中接入宿舍电表链接" }
    val target = history.targetRoom
    val result = withContext(Dispatchers.IO) { WanxiaoClient(account).query(target) }
    if (history.account == account) {
        history.record(result.meter, result.reading, result.rebound, result.details, result.roomVerify)
    }
    Result.success(result)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    val message = error.localizedMessage ?: "电量查询失败"
    if (history.account != null) history.setError(message)
    Result.failure(error)
}

private fun formatDormCardTime(snapshot: DormElectricitySnapshot, date: DateTimeFormatter): String {
    val collected = parseCollectedDateTime(snapshot.collectedAt)
    if (collected != null) return "采集于 ${collected.format(collectedShortFormatter)}"
    val latest = snapshot.latest
    return if (latest != null) "查询于 ${date.format(Instant.ofEpochMilli(latest.time))}" else ""
}

private fun buildDormSummaryLine(snapshot: DormElectricitySnapshot, today: Double?): String {
    val daily = snapshot.dailyUsage
    val days = snapshot.remainingDays
    return when {
        today != null && daily != null -> String.format(
            Locale.CHINA, "今日 %.2f 度 · 日均 %.2f 度（≈ %s/天）", today, daily, formatElectricityCost(daily),
        )
        today != null -> String.format(
            Locale.CHINA, "今日已用 %.2f 度（≈ %s）", today, formatElectricityCost(today),
        )
        days != null && daily != null -> String.format(
            Locale.CHINA, "预计可用 %.1f 天 · 日均 %.2f 度（≈ %s/天）", days, daily, formatElectricityCost(daily),
        )
        days != null -> String.format(Locale.CHINA, "预计可用 %.1f 天", days)
        else -> "预测需至少 1 天有效耗电记录"
    }
}

@Composable
internal fun DormElectricityCard(
    snapshot: DormElectricitySnapshot,
    signal: DormHomeSignal,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    focused: Boolean = false,
    onOpenSettings: () -> Unit,
) {
    if (!snapshot.configured) return
    val date = remember { DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA).withZone(campusZone) }
    val latest = snapshot.latest
    val alert = if (signal.depleted) ElectricityAlert(false, false) else signal.alert
    val tone = when {
        signal.depleted || alert.lowBalance -> HomeCardTone.AlertDanger
        alert.lowTime || signal.usageChange?.increased == true -> HomeCardTone.AlertWarning
        focused -> HomeCardTone.Focus
        else -> HomeCardTone.Standard
    }
    val accent = when {
        signal.depleted || alert.lowBalance -> Meaning.Danger.colors().accent
        signal.low || signal.usageChange?.increased == true -> Meaning.Warning.colors().accent
        else -> MaterialTheme.colorScheme.primary
    }
    val content = LocalContentColor.current
    fun pillMeaning(preferred: Meaning): Meaning = when {
        tone == HomeCardTone.AlertDanger && preferred == Meaning.Danger -> Meaning.Neutral
        tone == HomeCardTone.AlertWarning && preferred == Meaning.Warning -> Meaning.Neutral
        else -> preferred
    }
    HomeCardSurface(
        tone = tone,
        onClick = onOpenSettings,
        modifier = Modifier.testTag("宿舍电量卡片").semantics { contentDescription = "宿舍电量设置" },
    ) {
        HomeSummaryCardHeader(
            icon = Icons.Rounded.ElectricBolt,
            label = "宿舍电量",
            accent = accent,
            loading = refreshing,
            onTintedSurface = tone.isTinted,
            badge = {
                val days = if (signal.fresh) snapshot.remainingDays else null
                when {
                    !signal.fresh && latest != null -> StatusPill("最近读数", Meaning.Neutral, onTintedSurface = tone.isTinted)
                    signal.depleted -> StatusPill("电量已耗尽", pillMeaning(Meaning.Danger), onTintedSurface = tone.isTinted)
                    alert.lowBalance -> StatusPill("余量告急", pillMeaning(Meaning.Danger), onTintedSurface = tone.isTinted)
                    alert.lowTime -> StatusPill("即将耗尽", pillMeaning(Meaning.Warning), onTintedSurface = tone.isTinted)
                    signal.usageChange?.increased == true -> StatusPill("用电增加", pillMeaning(Meaning.Warning), onTintedSurface = tone.isTinted)
                    days != null -> StatusPill(String.format(Locale.CHINA, "约 %.0f 天", days), Meaning.Info, onTintedSurface = tone.isTinted)
                    snapshot.meterLabel.isNotBlank() -> StatusPill(snapshot.meterLabel, Meaning.Neutral, onTintedSurface = tone.isTinted)
                }
            },
        )
        if (latest != null) {
            val activeContent = LocalContentColor.current
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnimatedNumericText(
                        "${display(latest.balance, 2)} 度",
                        MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                        "≈ ${formatElectricityCost(latest.balance)}",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = if (tone.isTinted) activeContent.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                IconButton(onClick = onRefresh, enabled = !refreshing) {
                    Icon(Icons.Rounded.Refresh, "刷新宿舍电量", Modifier.size(20.dp))
                }
            }
            if (snapshot.weeklyUsage.isNotEmpty()) {
                CompactWeeklyUsageChart(
                    days = snapshot.weeklyUsage.takeLast(7),
                    referenceDate = snapshot.referenceDate,
                    dailyUsage = snapshot.dailyUsage,
                    increasedUsage = signal.usageChange?.increased == true,
                    onTintedSurface = tone.isTinted,
                )
            }
            if (signal.fresh) {
                val change = signal.usageChange
                when {
                    signal.depleted -> if (snapshot.meterStatus.isNotBlank()) {
                        IconLine(Icons.Rounded.ElectricBolt, "电表显示「${snapshot.meterStatus}」")
                    }
                    change != null -> {
                        val direction = if (change.increased) "多" else "少"
                        val difference = display(abs(change.yesterday - change.median))
                        IconLine(Icons.Rounded.ElectricBolt, "昨日用电 ${display(change.yesterday)} 度，比此前几日的中位数${direction} ${difference} 度")
                    }
                    else -> IconLine(Icons.Rounded.ElectricBolt, buildDormSummaryLine(snapshot, signal.todayUse))
                }
            }
            val roomLabel = snapshot.currentRoom.ifBlank { snapshot.targetRoom?.fullName.orEmpty() }
            val timeLabel = formatDormCardTime(snapshot, date)
            if (roomLabel.isNotBlank() || timeLabel.isNotBlank()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (roomLabel.isNotBlank()) IconLine(Icons.Rounded.MeetingRoom, roomLabel)
                    if (timeLabel.isNotBlank()) IconLine(Icons.Rounded.AccessTime, timeLabel)
                }
            }
            val bindingRestored = signal.fresh && snapshot.lastReboundAt == latest.time
            if (alert.hasAlert || bindingRestored) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (alert.lowBalance) StatusPill(
                        "电量低于 ${display(snapshot.thresholdKwh, 1)} 度",
                        pillMeaning(Meaning.Danger),
                        Icons.Rounded.WarningAmber,
                        onTintedSurface = tone.isTinted,
                    )
                    if (alert.lowTime) StatusPill(
                        "预计不足 ${display(snapshot.thresholdDays, 1)} 天",
                        pillMeaning(Meaning.Warning),
                        Icons.Rounded.NotificationsActive,
                        onTintedSurface = tone.isTinted,
                    )
                    if (bindingRestored) StatusPill("已自动恢复目标宿舍绑定", Meaning.Info, onTintedSurface = tone.isTinted)
                }
            }
        } else {
            val activeContent = LocalContentColor.current
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (refreshing) "正在获取宿舍电量…" else "点击右侧刷新按钮获取当前宿舍电量",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (tone.isTinted) activeContent.copy(alpha = 0.82f) else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton(onClick = onRefresh, enabled = !refreshing) {
                    Icon(Icons.Rounded.Refresh, "刷新宿舍电量", Modifier.size(20.dp))
                }
            }
        }
        if (snapshot.lastError.isNotBlank()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(snapshot.lastError, Modifier.weight(1f), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onRefresh, enabled = !refreshing) { Text("重试") }
            }
        }
    }
}

@Composable
private fun CompactWeeklyUsageChart(
    days: List<DormDailyUsage>,
    referenceDate: LocalDate?,
    dailyUsage: Double?,
    increasedUsage: Boolean,
    onTintedSurface: Boolean,
) {
    val maxUse = (days.maxOfOrNull { it.use } ?: 0.0).coerceAtLeast(1.0)
    val content = LocalContentColor.current
    val scheme = MaterialTheme.colorScheme
    val baseAccent = if (onTintedSurface) content else scheme.primary
    val mutedText = if (onTintedSurface) content.copy(alpha = 0.72f) else scheme.onSurfaceVariant
    val yesterdayDate = referenceDate?.minusDays(1)
    val collectedToday = referenceDate == LocalDate.now(campusZone)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (onTintedSurface) content.copy(alpha = 0.09f) else scheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("近 7 日用电", style = MaterialTheme.typography.labelSmall, color = mutedText)
                dailyUsage?.let {
                    Text(
                        String.format(Locale.CHINA, "日均 %.2f 度", it),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = mutedText,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().height(38.dp).semantics { contentDescription = "近 7 日用电迷你趋势" },
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                for (day in days) {
                    val isToday = isReferenceDay(day, referenceDate)
                    val isYesterday = yesterdayDate != null && isReferenceDay(day, yesterdayDate)
                    val fraction = (day.use / maxUse).toFloat().coerceIn(0.14f, 1f)
                    val barColor = when {
                        isToday -> baseAccent
                        isYesterday && increasedUsage && !onTintedSurface -> Meaning.Warning.colors().accent
                        isYesterday && increasedUsage -> content.copy(alpha = 0.72f)
                        else -> baseAccent.copy(alpha = 0.34f)
                    }
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier.fillMaxWidth(0.68f).fillMaxHeight(fraction).heightIn(min = 4.dp)
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(barColor),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (day in days) {
                    val isToday = isReferenceDay(day, referenceDate)
                    val wk = shortWeekday(day.weekday)
                    val shortLabel = when {
                        isToday && collectedToday -> "今"
                        wk.startsWith("周") && wk.length >= 2 -> wk.substring(1, 2)
                        else -> formatShortChartDate(day.date)
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(
                            shortLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                            color = if (isToday) baseAccent else mutedText,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DormElectricitySettingsScreen(
    refreshing: Boolean,
    onRefresh: (((Result<DormQueryResult>) -> Unit)?) -> Unit,
    back: () -> Unit,
) {
    val (history, snapshot) = rememberElectricitySnapshot()
    var link by rememberSaveable { mutableStateOf("") }
    var linkError by rememberSaveable { mutableStateOf<String?>(null) }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    val collectedToday = snapshot.referenceDate == LocalDate.now(campusZone)
    var kwhInput by rememberSaveable(snapshot.thresholdKwh) { mutableStateOf(display(snapshot.thresholdKwh, 1)) }
    var daysInput by rememberSaveable(snapshot.thresholdDays) { mutableStateOf(display(snapshot.thresholdDays, 1)) }
    var thresholdError by rememberSaveable { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf("") }
    var localBusy by remember { mutableStateOf(false) }
    var pickRoom by rememberSaveable { mutableStateOf(false) }
    var pickPolicy by rememberSaveable { mutableStateOf(false) }
    var selectedMonth by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val loading = refreshing || localBusy
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    val date = remember { DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA).withZone(campusZone) }

    fun queryNow(customAccount: DormAccount? = null, customTarget: DormRoomTarget? = snapshot.targetRoom, keepTarget: Boolean = true) {
        actionError = ""
        if (customAccount == null && keepTarget) {
            onRefresh { result ->
                result.onSuccess {
                    link = ""
                    scope.launch { snackbar.showSnackbar(if (it.rebound) "已恢复绑定并刷新电量" else "宿舍电量已刷新") }
                }.onFailure {
                    actionError = it.localizedMessage ?: "电量查询失败"
                }
            }
            return
        }
        localBusy = true
        scope.launch {
            try {
                if (customAccount != null) history.saveAccount(customAccount)
                if (!keepTarget) history.setTargetRoom(customTarget)
                val result = refreshDormElectricity(history)
                result.onSuccess {
                    link = ""
                    listState.scrollToItem(0)
                    scope.launch { snackbar.showSnackbar(if (it.rebound) "已恢复绑定并刷新电量" else "宿舍电量已刷新") }
                }.onFailure {
                    actionError = it.localizedMessage ?: "电量查询失败"
                    listState.scrollToItem(0)
                }
            } finally {
                localBusy = false
            }
        }
    }

    ToolkitScreen("宿舍电量", back, loading = loading) { padding ->
        Content(padding, modifier = Modifier.testTag("宿舍电量设置内容"), state = listState) {
            if (snapshot.configured) {
                item("overview") {
                    ToolkitCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("电量概览与预测", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                            IconButton(onClick = { queryNow() }, enabled = !loading) {
                                if (loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                                else Icon(Icons.Rounded.Refresh, "立即刷新")
                            }
                        }
                        if (actionError.isNotBlank()) Text(actionError, color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                        val latest = snapshot.latest
                        if (latest == null) {
                            Text("暂无读数记录", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            DetailValue("当前余额", "${display(latest.balance, 2)} 度（≈ ${formatElectricityCost(latest.balance)}）")
                            snapshot.todayUse?.let {
                                DetailValue(if (collectedToday) "今日已用" else "采集日已用",
                                    "${display(it, 2)} 度（≈ ${formatElectricityCost(it)}）")
                            }
                            DetailValue("预计可用", snapshot.remainingDays?.let { String.format(Locale.CHINA, "%.1f 天", it) } ?: "需至少 1 天耗电记录")
                            snapshot.dailyUsage?.let {
                                DetailValue("近 7 日日均", String.format(Locale.CHINA, "%.2f 度/天（≈ %s/天）", it, formatElectricityCost(it)))
                            }
                            if (snapshot.meterStatus.isNotBlank()) DetailValue("电表状态", snapshot.meterStatus)
                            if (snapshot.collectedAt.isNotBlank()) DetailValue("电表采集", snapshot.collectedAt)
                            Text("按 ${display(electricityPricePerKwh, 3)} 元/度估算", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (snapshot.weeklyUsage.isNotEmpty()) {
                    item {
                        ToolkitCard {
                            Heading("近 7 日用电")
                            WeeklyUsageBarChart(snapshot.weeklyUsage, snapshot.referenceDate, collectedToday)
                        }
                    }
                }
                if (snapshot.monthlyUsage.isNotEmpty()) {
                    item {
                        ToolkitCard {
                            Heading("月度用电统计")
                            Text("点击月份查看当月逐日用电明细", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val months = snapshot.monthlyUsage.asReversed()
                            months.forEachIndexed { index, month ->
                                Surface(
                                    onClick = { selectedMonth = month.yearMonth },
                                    shape = MaterialTheme.shapes.small,
                                    color = Color.Transparent,
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(formatYearMonthLabel(month.yearMonth), Modifier.weight(1f),
                                            style = MaterialTheme.typography.bodyMedium)
                                        Text("${display(month.use, 2)} 度 · ≈ ${formatElectricityCost(month.use)}",
                                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                                        Icon(
                                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            null,
                                            Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (index < months.lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                }
                            }
                        }
                    }
                } else if (snapshot.readings.isNotEmpty()) {
                    item {
                        ToolkitCard {
                            Heading("近期查询记录")
                            for (reading in snapshot.readings.asReversed().take(8)) {
                                DetailValue(date.format(Instant.ofEpochMilli(reading.time)), "${display(reading.balance, 2)} 度")
                            }
                        }
                    }
                }
                item("settings-title") { Heading("配置与预警") }
                item("policy") {
                    ToolkitCard {
                        IconLine(Icons.Rounded.Schedule, "自动刷新策略")
                        DetailValue("当前策略", snapshot.autoRefreshPolicy.label)
                        Text(snapshot.autoRefreshPolicy.description, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FilledTonalButton(enabled = !loading, onClick = { pickPolicy = true }) { Text("切换刷新策略") }
                    }
                }
                item("room") {
                    ToolkitCard {
                        IconLine(Icons.Rounded.MeetingRoom, "目标宿舍与自动重绑")
                        val target = snapshot.targetRoom
                        DetailValue("绑定策略", if (target == null) "跟随账号当前绑定" else "指定目标宿舍（偏移时自动重绑）")
                        val shownRoom = target?.fullName ?: snapshot.currentRoom.ifBlank { "待查询" }
                        DetailValue("当前宿舍", shownRoom)
                        Text("若平台定期将默认宿舍退回旧房间，选定目标宿舍后每次查询都会核对并自动恢复绑定。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilledTonalButton(enabled = !loading, onClick = { pickRoom = true }) { Text("选择目标宿舍") }
                            if (target != null) OutlinedButton(enabled = !loading, onClick = {
                                queryNow(customTarget = null, keepTarget = false)
                            }) { Text("恢复跟随账号") }
                        }
                    }
                }
                item("warnings") {
                    ToolkitCard {
                        IconLine(Icons.Rounded.NotificationsActive, "低电量预警")
                        InputField("低电量提醒阈值（度，0 为关闭）", kwhInput, { kwhInput = it; thresholdError = null },
                            keyboard = KeyboardType.Decimal)
                        InputField("可用时间提醒阈值（天，0 为关闭）", daysInput, { daysInput = it; thresholdError = null },
                            keyboard = KeyboardType.Decimal)
                        thresholdError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        Button(enabled = !loading, onClick = {
                            val kwh = kwhInput.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
                            val days = daysInput.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
                            if (kwh == null || days == null) {
                                thresholdError = "请输入非负数字（填 0 表示关闭该提醒）"
                            } else {
                                history.setThreshold(kwh)
                                history.setMinDays(days)
                                scope.launch { snackbar.showSnackbar("预警阈值已保存") }
                            }
                        }) { Text("保存预警设置") }
                    }
                }
            }
            item("account") {
                ToolkitCard {
                    IconLine(Icons.Rounded.Link, "企业微信账号接入")
                    val account = snapshot.account
                    if (account != null) {
                        DetailValue("学校编号", account.school)
                        DetailValue("学号", account.account)
                    } else {
                        Text("应用仅保留学校编号与学号，其余凭证不会上传或保存。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InputField("粘贴 17wanxiao 水电链接", link, { link = it; linkError = null },
                            keyboard = KeyboardType.Uri, modifier = Modifier.weight(1f))
                        IconButton(enabled = !loading, onClick = {
                            val text = clipboard.getText()?.text.orEmpty().trim()
                            if (text.isBlank()) {
                                scope.launch { snackbar.showSnackbar("剪贴板中没有可用链接") }
                            } else {
                                link = text
                                linkError = runCatching { parseWanxiaoLink(text) }.exceptionOrNull()?.localizedMessage
                            }
                        }) { Icon(Icons.Rounded.ContentPaste, "从剪贴板粘贴") }
                    }
                    linkError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = !loading && link.isNotBlank() && linkError == null, onClick = {
                            runCatching { parseWanxiaoLink(link) }.onSuccess { queryNow(customAccount = it) }
                                .onFailure { linkError = it.localizedMessage ?: "无法识别链接" }
                        }) { Text(if (loading) "正在验证…" else "提取并查询") }
                        TextButton(onClick = { showHelp = !showHelp }, modifier = Modifier.semantics {
                            stateDescription = if (showHelp) "已展开" else "已收起"
                        }) {
                            Text("如何获取链接？")
                            Icon(if (showHelp) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                        }
                    }
                    if (showHelp) {
                        Text("1. 在企业微信中打开宿舍水电查询页面。\n2. 打开右上角菜单，选择「复制链接」。\n3. 返回本页，点击粘贴图标，再点击「提取并查询」。",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (snapshot.configured) {
                item("clear") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        TextButton(enabled = !loading, onClick = { confirmClear = true }) {
                            Text("清除宿舍电量配置", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    val activeAccount = snapshot.account
    if (pickPolicy) {
        ToolkitPickerSheet(
            "自动刷新策略",
            DormAutoRefreshPolicy.entries,
            DormAutoRefreshPolicy::label,
            { pickPolicy = false },
            current = snapshot.autoRefreshPolicy,
        ) { chosen ->
            history.setAutoRefreshPolicy(chosen)
            pickPolicy = false
            scope.launch { snackbar.showSnackbar("已切换为：${chosen.label}") }
        }
    }
    if (pickRoom && activeAccount != null) {
        DormRoomPickerSheet(activeAccount, snapshot.targetRoom, { pickRoom = false }) { chosen ->
            pickRoom = false
            queryNow(customTarget = chosen, keepTarget = false)
        }
    }
    val monthToInspect = selectedMonth
    if (monthToInspect != null && activeAccount != null) {
        DormMonthDetailSheet(
            account = activeAccount,
            target = snapshot.targetRoom,
            cachedRoomVerify = snapshot.roomVerify,
            yearMonth = monthToInspect,
            dismiss = { selectedMonth = null },
        )
    }
    if (confirmClear) {
        Confirm("清除宿舍电量配置", "将清除已保存的学号、目标宿舍与历史读数记录。", "确认清除", { confirmClear = false }) {
            history.clearAll()
            confirmClear = false
            link = ""
            linkError = null
            actionError = ""
            scope.launch { snackbar.showSnackbar("宿舍电量配置已清除") }
        }
    }
}

private fun formatYearMonthLabel(yearMonth: String): String {
    val parts = yearMonth.replace('.', '-').split('-')
    val year = parts.getOrNull(0)?.toIntOrNull()
    val month = parts.getOrNull(1)?.toIntOrNull()
    return if (year != null && month != null) "${year}年${month}月" else yearMonth
}

private fun shortWeekday(raw: String): String = when {
    raw.startsWith("星期") && raw.length >= 3 -> "周${raw.substring(2)}"
    else -> raw
}

private fun isReferenceDay(entry: DormDailyUsage, referenceDate: LocalDate?): Boolean {
    if (referenceDate == null) return false
    if (entry.epochMillis > 0L) {
        return Instant.ofEpochMilli(entry.epochMillis).atZone(campusZone).toLocalDate() == referenceDate
    }
    val mmDd = String.format(Locale.ROOT, "%02d-%02d", referenceDate.monthValue, referenceDate.dayOfMonth)
    return entry.date == mmDd || entry.date == referenceDate.toString()
}

private fun formatShortChartDate(raw: String): String {
    val trimmed = raw.trim()
    val parts = trimmed.split('-', '/')
    return if (parts.size >= 2) {
        val month = parts[parts.size - 2].toIntOrNull()
        val day = parts[parts.size - 1].toIntOrNull()
        if (month != null && day != null) "$month/$day" else trimmed
    } else trimmed
}

@Composable
private fun WeeklyUsageBarChart(days: List<DormDailyUsage>, referenceDate: LocalDate?, collectedToday: Boolean) {
    val maxUse = (days.maxOfOrNull { it.use } ?: 0.0).coerceAtLeast(1.0)
    val summaryDesc = remember(days) {
        days.joinToString("，") { "${it.date} ${display(it.use, 2)} 度" }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(156.dp)
                .semantics { contentDescription = "近 7 日用电趋势：$summaryDesc" },
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            for (day in days) {
                val isCollectionDay = isReferenceDay(day, referenceDate)
                val fraction = (day.use / maxUse).toFloat().coerceIn(0.06f, 1f)
                val barColor = if (isCollectionDay) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        display(day.use, 1),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.64f)
                                .fillMaxHeight(fraction)
                                .heightIn(min = 4.dp)
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(barColor),
                        )
                    }
                    Text(
                        formatShortChartDate(day.date),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Text(
                        if (isCollectionDay && collectedToday) "今日" else shortWeekday(day.weekday).ifBlank { " " },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isCollectionDay) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        for (day in days.asReversed()) {
            val note = if (isReferenceDay(day, referenceDate)) "截至采集" else shortWeekday(day.weekday)
            val label = if (note.isBlank()) day.date else "${day.date} · $note"
            DetailValue(label, "${display(day.use, 2)} 度（≈ ${formatElectricityCost(day.use)}）")
        }
    }
}

@Composable
private fun DormMonthDetailSheet(
    account: DormAccount,
    target: DormRoomTarget?,
    cachedRoomVerify: String,
    yearMonth: String,
    dismiss: () -> Unit,
) {
    val client = remember(account) { WanxiaoClient(account) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<DormMonthDetail?>(null) }
    var retryTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(account, yearMonth, retryTick) {
        loading = true
        error = null
        try {
            detail = withContext(Dispatchers.IO) { client.monthDetail(target, cachedRoomVerify, yearMonth) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            error = e.localizedMessage ?: "月度用电明细加载失败"
        } finally {
            loading = false
        }
    }

    ToolkitBottomSheet("${formatYearMonthLabel(yearMonth)}用电明细", dismiss, scrollable = false) {
        when {
            loading -> Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(Modifier.semantics { contentDescription = "正在加载月度用电明细" })
            }
            error != null -> SheetNoticeBox(Meaning.Danger) {
                Text(checkNotNull(error))
                FilledTonalButton(onClick = { retryTick++ }) { Text("重试") }
            }
            detail != null -> {
                val loaded = checkNotNull(detail)
                SheetCard {
                    SheetInfoRow(
                        "本月合计",
                        "${display(loaded.monthUse, 2)} 度（≈ ${formatElectricityCost(loaded.monthUse)}）",
                    )
                }
                val maxDayUse = (loaded.days.maxOfOrNull { it.use } ?: 0.0).coerceAtLeast(1.0)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (loaded.days.isEmpty()) {
                        item { Text("该月暂无逐日用电记录", Modifier.padding(vertical = 12.dp)) }
                    } else {
                        items(loaded.days.size, key = { loaded.days[it].date }) { index ->
                            val item = loaded.days[index]
                            SheetCard {
                                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    DetailValue(item.date, "${display(item.use, 2)} 度 · ≈ ${formatElectricityCost(item.use)}")
                                    AnimatedProgress((item.use / maxDayUse).toFloat(), "${item.date} 用电量")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DormRoomPickerSheet(
    account: DormAccount,
    initial: DormRoomTarget?,
    dismiss: () -> Unit,
    onSelected: (DormRoomTarget) -> Unit,
) {
    val client = remember(account) { WanxiaoClient(account) }
    var step by remember { mutableIntStateOf(0) }
    var zone by remember { mutableStateOf(initial?.let { DormRoomOption(it.zoneId, it.zoneName) }) }
    var building by remember { mutableStateOf(initial?.let { DormRoomOption(it.buildId, it.buildName) }) }
    var floor by remember { mutableStateOf(initial?.let { DormRoomOption(it.floorId, it.floorName) }) }
    var options by remember { mutableStateOf<List<DormRoomOption>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(step, zone?.id, building?.id, floor?.id, retryTick) {
        loading = true
        error = null
        query = ""
        try {
            options = withContext(Dispatchers.IO) {
                when (step) {
                    0 -> client.zones()
                    1 -> client.buildings(checkNotNull(zone).id)
                    2 -> client.floors(checkNotNull(building).id)
                    else -> client.rooms(checkNotNull(floor).id)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            error = e.localizedMessage ?: "房间列表加载失败"
        } finally {
            loading = false
        }
    }

    val stepTitle = when (step) {
        0 -> "选择校区 / 区域"
        1 -> "选择宿舍楼"
        2 -> "选择楼层"
        else -> "选择房间"
    }
    val breadcrumb = listOfNotNull(zone?.name, building?.name, floor?.name).take(step).joinToString(" › ")
    ToolkitBottomSheet(
        stepTitle,
        dismiss,
        scrollable = false,
        subtitle = breadcrumb.takeIf(String::isNotBlank),
        footer = if (step > 0) ({
            TextButton(onClick = { step -= 1 }, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Text("返回上一级") }
        }) else null,
    ) {
        InputField("搜索名称", query, { query = it }, leadingIcon = Icons.Rounded.Search, imeAction = ImeAction.Search)
        when {
            loading -> Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(Modifier.semantics { contentDescription = "正在加载宿舍列表" })
            }
            error != null -> SheetNoticeBox(Meaning.Danger) {
                Text(checkNotNull(error))
                FilledTonalButton(onClick = { retryTick++ }) { Text("重试") }
            }
            else -> {
                val visible = options.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
                val scheme = MaterialTheme.colorScheme
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    if (visible.isEmpty()) item { Text("没有匹配的选项", Modifier.padding(12.dp), color = scheme.onSurfaceVariant) }
                    else item {
                        SheetCard {
                            visible.forEachIndexed { index, item ->
                                val selected = when (step) {
                                    0 -> item.id == zone?.id
                                    1 -> item.id == building?.id
                                    2 -> item.id == floor?.id
                                    else -> item.id == initial?.roomId
                                }
                                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp),
                                    color = scheme.outlineVariant.copy(alpha = 0.4f))
                                Surface(
                                    onClick = {
                                        when (step) {
                                            0 -> { zone = item; building = null; floor = null; step = 1 }
                                            1 -> { building = item; floor = null; step = 2 }
                                            2 -> { floor = item; step = 3 }
                                            else -> onSelected(
                                                DormRoomTarget(
                                                    checkNotNull(zone).id, checkNotNull(zone).name,
                                                    checkNotNull(building).id, checkNotNull(building).name,
                                                    checkNotNull(floor).id, checkNotNull(floor).name,
                                                    item.id, item.name,
                                                ),
                                            )
                                        }
                                    },
                                    color = if (selected) scheme.secondaryContainer.copy(alpha = 0.65f) else Color.Transparent,
                                    contentColor = if (selected) scheme.onSecondaryContainer else scheme.onSurface,
                                ) {
                                    ListItem(
                                        headlineContent = { Text(item.name) },
                                        trailingContent = if (selected) ({
                                            Icon(Icons.Rounded.Check, "已选中", tint = scheme.onSecondaryContainer)
                                        }) else null,
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
