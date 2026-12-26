package icu.gxb.xzhmu_toolkit

import org.junit.Assert.assertEquals
import org.junit.Test

class StartupSyncSchedulerTest {
    private val available = SyncEnvironment(hasPortalCookie = true, hasAcademicCookie = true, connected = true, wifi = true)
    private val signedOut = available.copy(hasPortalCookie = false, hasAcademicCookie = false)
    private val enabled = SyncPreferences(autoOnLaunch = true, keepSessionAlive = true, wifiOnly = true)
    private val now = 1_795_934_503L

    @Test
    fun manualRefreshRespectsSessionAndConnectivityRegardlessOfAutomaticSchedule() {
        fun decision(
            settings: SyncPreferences = SyncPreferences(), network: SyncEnvironment = available,
            foreground: Int = 0, running: Boolean = false,
        ) = manualSyncDecision(settings, network, foreground, running)

        assertEquals(ManualSyncDecision.Start, decision())
        assertEquals(ManualSyncDecision.Start, decision(enabled.copy(lastSilentAt = now)))
        assertEquals(ManualSyncDecision.Start, decision(network = available.copy(wifi = false)))
        assertEquals(ManualSyncDecision.SignIn, decision(network = signedOut))
        assertEquals(ManualSyncDecision.Start, decision(network = available.copy(hasAcademicCookie = false)))
        assertEquals(ManualSyncDecision.Start, decision(network = available.copy(hasPortalCookie = false)))
        assertEquals(ManualSyncDecision.Offline, decision(network = available.copy(connected = false)))
        assertEquals(ManualSyncDecision.WifiRequired, decision(enabled, available.copy(wifi = false)))
        assertEquals(ManualSyncDecision.Busy, decision(foreground = 1))
        assertEquals(ManualSyncDecision.Busy, decision(running = true))
    }

    @Test
    fun skipsMissingCookiesAndUnsuitableNetworks() {
        assertEquals(StartupSyncDecision.NoCookie,
            StartupSyncScheduler().decide(enabled, signedOut, now, 0))
        assertEquals(StartupSyncDecision.DataSync,
            StartupSyncScheduler().decide(enabled, available.copy(hasAcademicCookie = false), now, 0))
        assertEquals(StartupSyncDecision.Offline,
            StartupSyncScheduler().decide(enabled, available.copy(connected = false), now, 0))
        assertEquals(StartupSyncDecision.Offline,
            StartupSyncScheduler().decide(enabled, available.copy(wifi = false), now, 0))
        assertEquals(StartupSyncDecision.DataSync,
            StartupSyncScheduler().decide(enabled.copy(wifiOnly = false), available.copy(wifi = false), now, 0))
    }

    @Test
    fun runsDataSyncOnceAtLaunchAndSharesSessionCooldown() {
        val scheduler = StartupSyncScheduler()
        val everyLaunch = enabled.copy(intervalHours = 0, lastSilentAt = now)
        assertEquals(StartupSyncDecision.DataSync, scheduler.decide(everyLaunch, available, now, 0))
        assertEquals(StartupSyncDecision.NothingDue, scheduler.decide(everyLaunch, available, now, keepAliveCooldownMillis - 1))
        assertEquals(StartupSyncDecision.SessionKeepAlive, scheduler.decide(everyLaunch, available, now, keepAliveCooldownMillis))
        assertEquals(StartupSyncDecision.NothingDue, scheduler.decide(everyLaunch, available, now, keepAliveCooldownMillis + 1))
    }

    @Test
    fun respectsEachDataIntervalAndKeepsSessionCheckIndependent() {
        for (hours in syncIntervals.filter { it > 0 }) {
            val due = enabled.copy(intervalHours = hours, lastSilentAt = now - hours * 3600L)
            assertEquals(StartupSyncDecision.SessionKeepAlive,
                StartupSyncScheduler().decide(due.copy(lastSilentAt = due.lastSilentAt + 1), available, now, 0))
            assertEquals(StartupSyncDecision.DataSync, StartupSyncScheduler().decide(due, available, now, 0))
        }
        assertEquals(StartupSyncDecision.SessionKeepAlive,
            StartupSyncScheduler().decide(enabled.copy(autoOnLaunch = false), available, now, 0))
        assertEquals(StartupSyncDecision.NothingDue,
            StartupSyncScheduler().decide(SyncPreferences(), available, now, 0))
    }
}
