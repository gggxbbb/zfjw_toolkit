package icu.gxb.xzhmu_toolkit

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.webkit.CookieManager

internal val syncIntervals = listOf(0, 6, 12, 24)
internal const val keepAliveCooldownMillis = 45 * 60_000L

internal data class SyncPreferences(
    val autoOnLaunch: Boolean = false,
    val intervalHours: Int = 12,
    val keepSessionAlive: Boolean = false,
    val wifiOnly: Boolean = false,
    val lastSilentAt: Long = 0,
)

internal enum class SyncIndicatorStatus { Idle, RefreshingSession, SyncingData, UpToDate, NeedsAuth, PartialOrFailed, Offline }
internal val SyncIndicatorStatus.hasNotice get() = this == SyncIndicatorStatus.NeedsAuth || this == SyncIndicatorStatus.PartialOrFailed
internal val SyncIndicatorStatus.refreshing get() = this == SyncIndicatorStatus.SyncingData || this == SyncIndicatorStatus.RefreshingSession
internal enum class SessionHealth { Unknown, NotSignedIn, Valid, Expired }

internal data class ModuleSyncState(
    val kind: CaptureKind,
    val status: SyncStep = SyncStep.Pending,
    val checkedAt: Long? = null,
    val summary: String = "",
)

internal data class BackgroundSyncState(
    val status: SyncIndicatorStatus = SyncIndicatorStatus.Idle,
    val sessions: CampusSessions = CampusSessions(),
    val modules: List<ModuleSyncState> = CaptureKind.entries.map { ModuleSyncState(it) },
    val lastSuccessAt: Long? = null,
    val sessionCheckedAt: Long? = null,
    val issues: List<String> = emptyList(),
    val networkHint: String? = null,
)

internal enum class StartupSyncDecision { NoCookie, Offline, NothingDue, DataSync, SessionKeepAlive }

internal data class SyncEnvironment(
    val hasPortalCookie: Boolean, val hasAcademicCookie: Boolean, val connected: Boolean, val wifi: Boolean,
) {
    val hasCookie get() = hasPortalCookie || hasAcademicCookie

    companion object {
        fun read(context: Context): SyncEnvironment {
            val cookies = CookieManager.getInstance()
            val hasPortalCookie = listOf(portalUrl, "https://$authHost/authserver/", "https://xzhmu.edu.cn/")
                .any { !cookies.getCookie(it).isNullOrBlank() }
            val network = checkNotNull(context.getSystemService(ConnectivityManager::class.java))
            val capabilities = network.activeNetwork?.let(network::getNetworkCapabilities)
            return SyncEnvironment(
                hasPortalCookie = hasPortalCookie,
                hasAcademicCookie = !cookies.getCookie("https://$academicHost/").isNullOrBlank(),
                connected = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
                wifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
            )
        }
    }
}

internal enum class ManualSyncDecision { Start, Busy, SignIn, Offline, WifiRequired, CheckFailed }

internal fun manualSyncDecision(
    preferences: SyncPreferences, environment: SyncEnvironment,
    foregroundCaptures: Int, backgroundRunning: Boolean,
): ManualSyncDecision = when {
    foregroundCaptures > 0 || backgroundRunning -> ManualSyncDecision.Busy
    !environment.hasCookie -> ManualSyncDecision.SignIn
    !environment.connected -> ManualSyncDecision.Offline
    preferences.wifiOnly && !environment.wifi -> ManualSyncDecision.WifiRequired
    else -> ManualSyncDecision.Start
}

internal class StartupSyncScheduler {
    private var checkedLaunch = false
    private var lastKeepAliveAttempt: Long? = null

    fun decide(preferences: SyncPreferences, environment: SyncEnvironment, now: Long, elapsed: Long): StartupSyncDecision {
        val firstLaunch = !checkedLaunch
        checkedLaunch = true
        if (!environment.hasCookie) return StartupSyncDecision.NoCookie
        val dataDue = firstLaunch && preferences.autoOnLaunch && (preferences.intervalHours == 0 ||
            preferences.lastSilentAt == 0L || now - preferences.lastSilentAt >= preferences.intervalHours * 3600L)
        val keepAliveDue = preferences.keepSessionAlive &&
            (lastKeepAliveAttempt?.let { elapsed - it >= keepAliveCooldownMillis } ?: true)
        if (!dataDue && !keepAliveDue) return StartupSyncDecision.NothingDue
        if (!environment.connected || preferences.wifiOnly && !environment.wifi) return StartupSyncDecision.Offline
        lastKeepAliveAttempt = elapsed
        return if (dataDue) StartupSyncDecision.DataSync else StartupSyncDecision.SessionKeepAlive
    }
}
