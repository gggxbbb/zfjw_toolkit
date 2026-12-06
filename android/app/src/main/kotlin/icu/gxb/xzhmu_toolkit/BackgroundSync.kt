package icu.gxb.xzhmu_toolkit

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
internal enum class SessionHealth { Unknown, NotSignedIn, Valid, Expired }

internal data class ModuleSyncState(
    val kind: CaptureKind,
    val status: SyncStep = SyncStep.Pending,
    val checkedAt: Long? = null,
    val summary: String = "",
)

internal data class BackgroundSyncState(
    val status: SyncIndicatorStatus = SyncIndicatorStatus.Idle,
    val session: SessionHealth = SessionHealth.Unknown,
    val modules: List<ModuleSyncState> = CaptureKind.entries.map { ModuleSyncState(it) },
    val lastSuccessAt: Long? = null,
    val sessionCheckedAt: Long? = null,
    val issues: List<String> = emptyList(),
)

internal enum class StartupSyncDecision { NoCookie, Offline, NothingDue, DataSync, SessionKeepAlive }

internal data class SyncEnvironment(val hasCookie: Boolean, val connected: Boolean, val wifi: Boolean) {
    companion object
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
