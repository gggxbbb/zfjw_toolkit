package icu.gxb.xzhmu_toolkit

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
private val releaseJson = GsonBuilder().setStrictness(Strictness.STRICT).create()

internal sealed interface ReleaseUpdate {
    data class Message(val text: String) : ReleaseUpdate
    data class Available(val tag: String) : ReleaseUpdate {
        val version get() = tag.removePrefix("v")
        val url get() = "$projectUrl/releases/tag/$tag"
    }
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
        else -> ReleaseUpdate.Message("当前版本无需更新")
    }
}
