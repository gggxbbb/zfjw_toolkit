package icu.gxb.xzhmu_toolkit

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ElectricBolt
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

private const val wanxiaoEndpoint = "https://xqh5.17wanxiao.com/smartWaterAndElectricityService/SWAEServlet"
private const val defaultLowBalanceKwh = 10.0
private const val defaultLowDays = 3.0
private const val autoRefreshIntervalMillis = 30 * 60 * 1000L
internal const val electricityPricePerKwh = 0.548

internal data class DormAccount(val school: String, val account: String)

internal data class DormRoomOption(val id: String, val name: String)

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

internal data class DormQueryResult(val meter: DormMeter, val reading: ElectricityReading, val rebound: Boolean)

internal data class ElectricityReading(val time: Long, val balance: Double)

internal data class DormMeter(val account: String, val school: String, val room: String, val type: String)

internal data class ElectricityAlert(val lowBalance: Boolean, val lowTime: Boolean) {
    val hasAlert get() = lowBalance || lowTime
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
) {
    val configured get() = account != null
    val latest get() = readings.lastOrNull()
    val remainingDays get() = electricityDays(readings)
    val dailyUsage get() = electricityDailyUsage(readings)
    val alert get() = latest?.let { evaluateElectricityAlert(it.balance, remainingDays, thresholdKwh, thresholdDays) }
        ?: ElectricityAlert(false, false)
    val meterLabel get() = when (meterType) {
        "51101" -> "联网电"
        "51102" -> "IC卡电"
        else -> ""
    }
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
        val now = java.time.LocalDateTime.now(campusZone)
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
        val (type, balance) = electricityBalance(page)
        val roomName = binding.roomName.ifBlank { page.optString("roomfullname").trim() }
        check(roomName.isNotBlank()) { "未能识别宿舍名称" }
        return DormQueryResult(
            DormMeter(credentials.account, credentials.school, roomName, type),
            ElectricityReading(System.currentTimeMillis(), balance),
            binding.rebound,
        )
    }
}

internal class ElectricityHistory(context: Context) {
    val storage: SharedPreferences = context.getSharedPreferences("dorm_electricity", Context.MODE_PRIVATE)
    val room get() = storage.getString("room", "").orEmpty()
    val meterType get() = storage.getString("meter_type", "").orEmpty()
    val threshold get() = storage.getString("threshold", defaultLowBalanceKwh.toString())!!.toDoubleOrNull() ?: defaultLowBalanceKwh
    val minDays get() = storage.getString("min_days", defaultLowDays.toString())!!.toDoubleOrNull() ?: defaultLowDays
    val lastReboundAt get() = storage.getLong("last_rebound_at", 0L)
    val lastError get() = storage.getString("last_error", "").orEmpty()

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

    fun snapshot() = DormElectricitySnapshot(
        account, targetRoom, room, meterType, readings(), threshold, minDays, lastReboundAt, lastError,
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

    fun record(meter: DormMeter, reading: ElectricityReading, rebound: Boolean = false) = synchronized(writeLock) {
        require(meter.room.isNotBlank() && meter.account.isNotBlank() && meter.school.isNotBlank())
        require(meter.type in setOf("51101", "51102"))
        require(reading.balance.isFinite() && reading.time > 0)
        val identity = JSONArray(listOf(meter.school, meter.account, meter.room, meter.type)).toString()
        val previous = if (storage.getString("meter", null) == identity) readings() else emptyList()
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
        if (rebound) editor.putLong("last_rebound_at", reading.time)
        editor.apply()
    }

    fun clearAll() = synchronized(writeLock) {
        storage.edit().clear().apply()
    }

    private companion object { val writeLock = Any() }
}

internal fun electricityBalance(page: JSONObject): Pair<String, Double> {
    val list = page.getJSONArray("modlist")
    val meters = List(list.length(), list::getJSONObject)
    val meter = sequenceOf("51101", "51102").firstNotNullOfOrNull { type ->
        meters.firstOrNull { it.optString("accode") == type }
    } ?: error("未找到电表")
    val balance = meter.optString("odd").toDoubleOrNull()?.takeIf(Double::isFinite)
        ?: error("电表暂未提供有效读数")
    return meter.optString("accode") to balance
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

internal fun electricityDailyUsage(history: List<ElectricityReading>): Double? =
    recentUsageSample(history)?.let { it.used / it.days }

internal fun electricityDays(history: List<ElectricityReading>): Double? {
    val latest = history.maxByOrNull { it.time } ?: return null
    if (latest.balance <= 0) return 0.0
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
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(history) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> revision++ }
        history.storage.registerOnSharedPreferenceChangeListener(listener)
        onDispose { history.storage.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val snapshot = remember(history, revision) { history.snapshot() }
    return history to snapshot
}

internal suspend fun refreshDormElectricity(history: ElectricityHistory): Result<DormQueryResult> = try {
    val account = requireNotNull(history.account) { "请先在设置中接入宿舍电表链接" }
    val target = history.targetRoom
    val result = withContext(Dispatchers.IO) { WanxiaoClient(account).query(target) }
    history.record(result.meter, result.reading, result.rebound)
    Result.success(result)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    val message = error.localizedMessage ?: "电量查询失败"
    history.setError(message)
    Result.failure(error)
}

@Composable
internal fun DormElectricityCard(onOpenSettings: () -> Unit) {
    val (history, snapshot) = rememberElectricitySnapshot()
    if (!snapshot.configured) return
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun triggerRefresh() {
        if (loading) return
        loading = true
        scope.launch {
            try {
                refreshDormElectricity(history)
            } finally {
                loading = false
            }
        }
    }
    LaunchedEffect(snapshot.account, snapshot.targetRoom) {
        val latestTime = snapshot.latest?.time ?: 0L
        if (!loading && System.currentTimeMillis() - latestTime >= autoRefreshIntervalMillis) {
            triggerRefresh()
        }
    }
    val date = remember { DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA).withZone(campusZone) }
    val latest = snapshot.latest
    val alert = snapshot.alert
    ToolkitCard(modifier = Modifier.testTag("宿舍电量卡片")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.ElectricBolt, null, Modifier.size(20.dp),
                tint = if (alert.hasAlert) Meaning.Warning.colors().accent else MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text("宿舍电量", style = MaterialTheme.typography.titleMedium)
                val roomLabel = snapshot.currentRoom.ifBlank { snapshot.targetRoom?.fullName.orEmpty() }
                if (roomLabel.isNotBlank()) Text(roomLabel, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (snapshot.meterLabel.isNotBlank()) StatusPill(snapshot.meterLabel, Meaning.Neutral)
            IconButton(onClick = ::triggerRefresh, enabled = !loading) {
                if (loading) CircularProgressIndicator(Modifier.size(18.dp).semantics { contentDescription = "正在刷新宿舍电量" },
                    strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Refresh, "刷新宿舍电量")
            }
            IconButton(onClick = onOpenSettings) { Icon(Icons.Rounded.Settings, "宿舍电量设置") }
        }
        if (latest != null) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnimatedNumericText("${display(latest.balance, 2)} 度", MaterialTheme.typography.headlineMedium)
                Text("≈ ${formatElectricityCost(latest.balance)}",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp))
            }
            val days = snapshot.remainingDays
            val daily = snapshot.dailyUsage
            val forecast = when {
                days != null && daily != null -> String.format(
                    Locale.CHINA, "预计可用 %.1f 天 · 日均 %.2f 度（≈ %s/天）", days, daily, formatElectricityCost(daily),
                )
                days != null -> String.format(Locale.CHINA, "预计可用 %.1f 天", days)
                else -> "预测需至少 1 天有效耗电记录"
            }
            Text("$forecast · 更新于 ${date.format(Instant.ofEpochMilli(latest.time))}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (alert.hasAlert || snapshot.lastReboundAt == latest.time) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (alert.lowBalance) StatusPill("电量低于 ${display(snapshot.thresholdKwh, 1)} 度", Meaning.Danger, Icons.Rounded.WarningAmber)
                    if (alert.lowTime) StatusPill("预计不足 ${display(snapshot.thresholdDays, 1)} 天", Meaning.Warning, Icons.Rounded.NotificationsActive)
                    if (snapshot.lastReboundAt == latest.time) StatusPill("已自动恢复目标宿舍绑定", Meaning.Info)
                }
            }
        } else if (!loading && snapshot.lastError.isBlank()) {
            Text("点击右上角刷新按钮获取当前宿舍电量", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (snapshot.lastError.isNotBlank()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(snapshot.lastError, Modifier.weight(1f), color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = ::triggerRefresh, enabled = !loading) { Text("重试") }
            }
        }
    }
}

@Composable
internal fun DormElectricitySettingsScreen(back: () -> Unit) {
    val (history, snapshot) = rememberElectricitySnapshot()
    var link by rememberSaveable { mutableStateOf("") }
    var kwhInput by rememberSaveable(snapshot.thresholdKwh) { mutableStateOf(display(snapshot.thresholdKwh, 1)) }
    var daysInput by rememberSaveable(snapshot.thresholdDays) { mutableStateOf(display(snapshot.thresholdDays, 1)) }
    var thresholdError by rememberSaveable { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var pickRoom by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    val date = remember { DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA).withZone(campusZone) }

    fun queryNow(customAccount: DormAccount? = null, customTarget: DormRoomTarget? = snapshot.targetRoom, keepTarget: Boolean = true) {
        loading = true
        actionError = ""
        scope.launch {
            try {
                if (customAccount != null) history.saveAccount(customAccount)
                if (!keepTarget) history.setTargetRoom(customTarget)
                val result = refreshDormElectricity(history)
                result.onSuccess {
                    link = ""
                    snackbar.showSnackbar(if (it.rebound) "已恢复绑定并刷新电量" else "宿舍电量已刷新")
                }.onFailure {
                    actionError = it.localizedMessage ?: "电量查询失败"
                }
            } finally {
                loading = false
            }
        }
    }

    ToolkitScreen("宿舍电量", back) { padding ->
        Content(padding, modifier = Modifier.testTag("宿舍电量设置内容")) {
            item {
                ToolkitCard {
                    IconLine(Icons.Rounded.Link, "企业微信账号接入")
                    val account = snapshot.account
                    if (account != null) {
                        DetailValue("学校编号", account.school)
                        DetailValue("学号", account.account)
                    } else {
                        Text("在企业微信打开宿舍水电页面并复制链接粘贴到下方，应用仅保留学校编号与学号，其余凭证不会上传或保存。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    InputField("粘贴 17wanxiao 水电链接", link, { link = it; actionError = "" })
                    if (actionError.isNotBlank()) Text(actionError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(enabled = !loading && link.isNotBlank(), onClick = {
                            val parsed = runCatching { parseWanxiaoLink(link) }
                            parsed.onSuccess { queryNow(customAccount = it, customTarget = snapshot.targetRoom, keepTarget = true) }
                                .onFailure { actionError = it.localizedMessage ?: "无法识别链接" }
                        }) { Text(if (loading) "正在验证…" else "提取并查询") }
                        if (account != null) FilledTonalButton(enabled = !loading, onClick = { queryNow() }) {
                            Text("立即刷新")
                        }
                    }
                }
            }
            if (snapshot.configured) {
                item {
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
                item {
                    ToolkitCard {
                        IconLine(Icons.Rounded.NotificationsActive, "低电量预警")
                        InputField("低电量提醒阈值（度，0 为关闭）", kwhInput, { kwhInput = it; thresholdError = null }, KeyboardType.Decimal)
                        InputField("可用时间提醒阈值（天，0 为关闭）", daysInput, { daysInput = it; thresholdError = null }, KeyboardType.Decimal)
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
                item {
                    ToolkitCard {
                        Heading("近期读数与预测")
                        val latest = snapshot.latest
                        if (latest == null) {
                            Text("暂无读数记录", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            DetailValue("当前余额", "${display(latest.balance, 2)} 度（≈ ${formatElectricityCost(latest.balance)}）")
                            DetailValue("预计可用", snapshot.remainingDays?.let { String.format(Locale.CHINA, "%.1f 天", it) } ?: "需至少 1 天耗电记录")
                            snapshot.dailyUsage?.let {
                                DetailValue("近 7–14 天日均", String.format(Locale.CHINA, "%.2f 度/天（≈ %s/天）", it, formatElectricityCost(it)))
                            }
                            Text("按 ${display(electricityPricePerKwh, 3)} 元/度估算", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            for (reading in snapshot.readings.asReversed().take(10)) {
                                DetailValue(date.format(Instant.ofEpochMilli(reading.time)), "${display(reading.balance, 2)} 度")
                            }
                        }
                        TextButton(enabled = !loading, onClick = { confirmClear = true }) {
                            Text("清除宿舍电量配置", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    val activeAccount = snapshot.account
    if (pickRoom && activeAccount != null) {
        DormRoomPickerSheet(activeAccount, snapshot.targetRoom, { pickRoom = false }) { chosen ->
            pickRoom = false
            queryNow(customTarget = chosen, keepTarget = false)
        }
    }
    if (confirmClear) {
        Confirm("清除宿舍电量配置", "将清除已保存的学号、目标宿舍与历史读数记录。", "确认清除", { confirmClear = false }) {
            history.clearAll()
            confirmClear = false
            link = ""
            actionError = ""
            scope.launch { snackbar.showSnackbar("宿舍电量配置已清除") }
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
    ToolkitBottomSheet(stepTitle, dismiss, scrollable = false, footer = if (step > 0) ({
        TextButton(onClick = { step -= 1 }, enabled = !loading) { Text("返回上一级") }
    }) else null) {
        val breadcrumb = listOfNotNull(zone?.name, building?.name, floor?.name).take(step).joinToString(" › ")
        if (breadcrumb.isNotBlank()) Text(breadcrumb, style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        InputField("搜索名称", query, { query = it })
        when {
            loading -> Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(Modifier.semantics { contentDescription = "正在加载宿舍列表" })
            }
            error != null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(checkNotNull(error), color = MaterialTheme.colorScheme.error)
                FilledTonalButton(onClick = { retryTick++ }) { Text("重试") }
            }
            else -> {
                val visible = options.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    if (visible.isEmpty()) item { Text("没有匹配的选项", Modifier.padding(12.dp)) }
                    items(visible.size, key = { visible[it].id }) { index ->
                        val item = visible[index]
                        val selected = when (step) {
                            0 -> item.id == zone?.id
                            1 -> item.id == building?.id
                            2 -> item.id == floor?.id
                            else -> item.id == initial?.roomId
                        }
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
                            shape = MaterialTheme.shapes.small,
                            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                        ) {
                            ListItem(
                                headlineContent = { Text(item.name) },
                                trailingContent = if (selected) ({ Icon(Icons.Rounded.Check, "已选中") }) else null,
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            )
                        }
                    }
                }
            }
        }
    }
}
