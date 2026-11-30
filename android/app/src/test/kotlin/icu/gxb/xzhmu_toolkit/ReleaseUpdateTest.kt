package icu.gxb.xzhmu_toolkit

import com.github.zafarkhaja.semver.Version
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseUpdateTest {
    @Test
    fun configuredAppVersionUsesSemVer() {
        assertTrue(Version.tryParse(BuildConfig.VERSION_NAME).isPresent)
    }

    @Test
    fun checksNewerStableTagsAndThrottlesPeriodicChecks() {
        assertTrue(isReleaseNewer("2.1.0", "v2.2.0"))
        assertFalse(isReleaseNewer("2.1.0", "v2.1.0"))
        assertFalse(isReleaseNewer("2.1.0", "v2.0.9"))
        assertFalse(isReleaseNewer("2.1.0", "v2.2.0-rc.1"))
        assertFalse(isReleaseNewer("2.1.0", "invalid"))

        val scheduler = ReleaseUpdateScheduler()
        assertFalse(scheduler.shouldCheck(enabled = false, lastSuccessAt = 0L, lastAttemptAt = 0L,
            nowMillis = 10_000L, elapsedMillis = 10_000L, inFlight = false))
        assertTrue(scheduler.shouldCheck(enabled = true, lastSuccessAt = 0L, lastAttemptAt = 0L,
            nowMillis = 10_000L, elapsedMillis = 10_000L, inFlight = false))
        assertFalse(scheduler.shouldCheck(enabled = true, lastSuccessAt = 0L, lastAttemptAt = 0L,
            nowMillis = 10_500L, elapsedMillis = 10_500L, inFlight = false))
        assertFalse(scheduler.shouldCheck(enabled = true, lastSuccessAt = 10_000L, lastAttemptAt = 10_000L,
            nowMillis = 10_000L + autoUpdateCheckIntervalMillis - 1L, elapsedMillis = 20_000L, inFlight = false))
        assertTrue(scheduler.shouldCheck(enabled = true, lastSuccessAt = 10_000L, lastAttemptAt = 10_000L,
            nowMillis = 10_000L + autoUpdateCheckIntervalMillis, elapsedMillis = 30_000L, inFlight = false))
        val failureAttempt = 10_000L + autoUpdateCheckIntervalMillis + 5_000L
        assertFalse(scheduler.shouldCheck(enabled = true, lastSuccessAt = 10_000L, lastAttemptAt = failureAttempt,
            nowMillis = failureAttempt + autoUpdateFailureRetryMillis - 1L, elapsedMillis = 40_000L, inFlight = false))
        assertTrue(scheduler.shouldCheck(enabled = true, lastSuccessAt = 10_000L, lastAttemptAt = failureAttempt,
            nowMillis = failureAttempt + autoUpdateFailureRetryMillis, elapsedMillis = 50_000L, inFlight = false))
    }

    @Test
    fun comparesNumbersAndBuildsTheOfficialReleaseLinkFromTheTag() {
        val result = compareReleaseVersion("2.9.0", """
            {"tag_name":"v2.10.0", "html_url":"https://example.com/releases"}
        """.reader()) as ReleaseUpdate.Available

        assertEquals("2.10.0", result.version)
        assertEquals("https://github.com/gggxbbb/zfjw_toolkit/releases/tag/v2.10.0", result.url)
    }

    @Test
    fun offersStableReleasesToPrereleaseInstallationsAndIgnoresBuildMetadata() {
        assertEquals(ReleaseUpdate.Available("2.1.0"), compareReleaseVersion("2.1.0-rc.2", release("2.1.0")))
        assertEquals(ReleaseUpdate.Message("当前版本无需更新"), compareReleaseVersion("2.1.0+local.1", release("v2.1.0+ci.2")))
        assertEquals(ReleaseUpdate.Message("当前版本无需更新"), compareReleaseVersion("2.10.0", release("v2.9.0")))
    }

    @Test
    fun skipsPrereleasesAndReportsUnusableReleaseResponses() {
        assertEquals(ReleaseUpdate.Message("GitHub 暂无稳定版发布"), compareReleaseVersion("2.1.0", release("v3.0.0-beta.1")))
        val unreadable = ReleaseUpdate.Message("GitHub 返回的发布信息无法读取")
        assertEquals(unreadable, compareReleaseVersion("2.1.0", release("v3.0.0/elsewhere")))
        assertEquals(unreadable, compareReleaseVersion("2.1.0", release("v03.0.0")))
        assertEquals(unreadable, compareReleaseVersion("2.1.0", "{\"tag_name\":".reader()))
    }

    private fun release(tag: String) = """{"tag_name":"$tag"}""".reader()
}
