package icu.gxb.xzhmu_toolkit

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.github.zafarkhaja.semver.Version
import com.google.gson.GsonBuilder
import com.google.gson.JsonParseException
import com.google.gson.Strictness
import com.google.gson.annotations.SerializedName
import java.io.IOException
import java.io.Reader
import java.net.HttpURLConnection
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val githubRepository = "gggxbbb/zfjw_toolkit"
internal const val projectUrl = "https://github.com/$githubRepository"
private const val latestReleaseUrl = "https://api.github.com/repos/$githubRepository/releases/latest"
private const val noStableRelease = "GitHub 暂无稳定版发布"
private const val invalidRelease = "GitHub 返回的发布信息无法读取"
private const val upToDateMessage = "当前版本无需更新"
internal const val autoUpdateCheckIntervalMillis = 24 * 60 * 60 * 1000L
internal const val autoUpdateFailureRetryMillis = 2 * 60 * 60 * 1000L
private const val autoUpdateDebounceMillis = 2_000L
private val releaseJson = GsonBuilder().setStrictness(Strictness.STRICT).create()

internal sealed interface ReleaseUpdate {
    data class Message(val text: String) : ReleaseUpdate
    data class Available(val tag: String) : ReleaseUpdate {
        val version get() = tag.removePrefix("v")
        val url get() = "$projectUrl/releases/tag/$tag"
    }
}

internal data class ReleaseUpdateSnapshot(
    val autoCheckEnabled: Boolean,
    val available: ReleaseUpdate.Available?,
    val dismissedTag: String,
    val lastCheckedAt: Long,
) {
    val visibleUpdate: ReleaseUpdate.Available? get() = available?.takeIf { it.tag != dismissedTag }
}

internal class ReleaseUpdateScheduler {
    private var lastAttemptElapsed: Long? = null

    fun shouldCheck(
        enabled: Boolean,
        lastSuccessAt: Long,
        lastAttemptAt: Long,
        nowMillis: Long,
        elapsedMillis: Long,
        inFlight: Boolean,
    ): Boolean {
        if (!enabled || inFlight) return false
        val previous = lastAttemptElapsed
        if (previous != null && elapsedMillis - previous < autoUpdateDebounceMillis) return false
        if (lastSuccessAt > 0L && nowMillis - lastSuccessAt < autoUpdateCheckIntervalMillis) return false
        if (lastAttemptAt > lastSuccessAt && nowMillis - lastAttemptAt < autoUpdateFailureRetryMillis) return false
        lastAttemptElapsed = elapsedMillis
        return true
    }
}

internal class ReleaseUpdateStore(context: Context) {
    val storage: SharedPreferences = context.getSharedPreferences("release_update", Context.MODE_PRIVATE)
    val autoCheckEnabled get() = storage.getBoolean("auto_check_enabled", true)
    val lastCheckedAt get() = storage.getLong("last_checked_at", 0L)
    val lastAttemptAt get() = storage.getLong("last_attempt_at", 0L)
    val cachedTag get() = storage.getString("cached_tag", "").orEmpty()
    val dismissedTag get() = storage.getString("dismissed_tag", "").orEmpty()

    fun snapshot(installedVersion: String = BuildConfig.VERSION_NAME): ReleaseUpdateSnapshot {
        val available = cachedTag.takeIf { it.isNotBlank() && isReleaseNewer(installedVersion, it) }
            ?.let { ReleaseUpdate.Available(it) }
        return ReleaseUpdateSnapshot(autoCheckEnabled, available, dismissedTag, lastCheckedAt)
    }

    fun setAutoCheckEnabled(enabled: Boolean) {
        storage.edit().putBoolean("auto_check_enabled", enabled).apply()
    }

    fun recordAttempt(nowMillis: Long) {
        storage.edit().putLong("last_attempt_at", nowMillis).apply()
    }

    fun recordSuccess(result: ReleaseUpdate, nowMillis: Long) {
        val editor = storage.edit()
            .putLong("last_checked_at", nowMillis)
            .putLong("last_attempt_at", nowMillis)
        if (result is ReleaseUpdate.Available) editor.putString("cached_tag", result.tag)
        else editor.remove("cached_tag")
        editor.apply()
    }

    fun dismiss(tag: String) {
        storage.edit().putString("dismissed_tag", tag).apply()
    }

    fun clearAll() {
        storage.edit().clear().apply()
    }
}

@Composable
internal fun rememberReleaseUpdateSnapshot(): Pair<ReleaseUpdateStore, ReleaseUpdateSnapshot> {
    val context = LocalContext.current
    val store = remember(context) { ReleaseUpdateStore(context) }
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(store) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> revision++ }
        store.storage.registerOnSharedPreferenceChangeListener(listener)
        onDispose { store.storage.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val snapshot = remember(store, revision) { store.snapshot() }
    return store to snapshot
}

internal suspend fun performReleaseUpdateCheck(
    store: ReleaseUpdateStore,
    installedVersion: String = BuildConfig.VERSION_NAME,
    nowMillis: Long = System.currentTimeMillis(),
): ReleaseUpdate {
    store.recordAttempt(nowMillis)
    val result = checkReleaseUpdate(installedVersion)
    if (result is ReleaseUpdate.Available ||
        (result is ReleaseUpdate.Message && (result.text == upToDateMessage || result.text == noStableRelease))
    ) {
        store.recordSuccess(result, nowMillis)
    }
    return result
}

private class GitHubRelease(@SerializedName("tag_name") val tag: String?)

internal suspend fun checkReleaseUpdate(installedVersion: String): ReleaseUpdate = withContext(Dispatchers.IO) {
    val connection = URI(latestReleaseUrl).toURL().openConnection() as HttpsURLConnection
    try {
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        when (connection.responseCode) {
            HttpURLConnection.HTTP_OK -> connection.inputStream.bufferedReader(Charsets.UTF_8).use {
                compareReleaseVersion(installedVersion, it)
            }
            HttpURLConnection.HTTP_NOT_FOUND -> ReleaseUpdate.Message(noStableRelease)
            403, 429 -> ReleaseUpdate.Message("GitHub 暂时限制查询，请稍后重试")
            else -> ReleaseUpdate.Message("暂时无法检查更新，请稍后重试")
        }
    } catch (_: IOException) {
        ReleaseUpdate.Message("无法连接 GitHub，请检查网络后重试")
    } finally {
        connection.disconnect()
    }
}

internal fun isReleaseNewer(installedVersion: String, tag: String): Boolean {
    val available = tag.removePrefix("v").takeIf(String::isNotEmpty)?.let { Version.tryParse(it).orElse(null) }
        ?: return false
    val installed = Version.tryParse(installedVersion).orElse(null) ?: return false
    return !available.preReleaseVersion().isPresent && available.isHigherThan(installed)
}

internal fun compareReleaseVersion(installedVersion: String, response: Reader): ReleaseUpdate {
    val tag = try {
        releaseJson.fromJson(response, GitHubRelease::class.java)?.tag
    } catch (_: JsonParseException) {
        return ReleaseUpdate.Message(invalidRelease)
    } ?: return ReleaseUpdate.Message(invalidRelease)
    val available = tag.removePrefix("v").takeIf(String::isNotEmpty)?.let { Version.tryParse(it).orElse(null) }
        ?: return ReleaseUpdate.Message(invalidRelease)
    val installed = Version.tryParse(installedVersion).orElse(null)
        ?: return ReleaseUpdate.Message("当前应用版本格式无效")
    return when {
        available.preReleaseVersion().isPresent -> ReleaseUpdate.Message(noStableRelease)
        available.isHigherThan(installed) -> ReleaseUpdate.Available(tag)
        else -> ReleaseUpdate.Message(upToDateMessage)
    }
}
