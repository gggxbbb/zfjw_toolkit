package icu.gxb.xzhmu_toolkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StandbyDischargeTest {
    private val discharge = StandbyDischarge()
    private val interval = 5 * 60_000L

    @Test fun prefersMeasuredChargeAfterThirtyMinutes() {
        fun sample(i: Int) = discharge.record(i * interval, 90 - i / 2, 2_100_000 - i * 10_000)
        for (i in 0..5) assertNull(sample(i))
        assertEquals(1_020.0, checkNotNull(sample(6)).toDouble(), 1.0)
    }

    @Test fun waitsForTwoPercentagePointsEvenWithChargeMeasurements() {
        for (i in 0..6) assertNull(discharge.record(i * interval, 90 - i / 4, 2_100_000 - i * 10_000))
        val remaining = discharge.record(7 * interval, 88, 2_030_000)
        assertEquals(1_015.0, checkNotNull(remaining).toDouble(), 1.0)
    }

    @Test fun usesPercentagesAndStartsFreshAfterClearingOrMissingMoreThanTenMinutes() {
        fun sample(i: Int) = discharge.record(i * interval, 90 - i, null)
        for (i in 0..5) assertNull(sample(i))
        assertEquals(420L, sample(6))
        discharge.clear()
        for (i in 7..12) assertNull(sample(i))
        assertEquals(385L, sample(13))
        assertEquals(375L, sample(15))
        for (i in 18..23) assertNull(sample(i))
        assertEquals(330L, sample(24))
    }

    @Test fun tracksRecentDrainAndShowsMultiDayRuntime() {
        // 前两小时每小时用去 2%，之后六小时每小时用去 1%。
        for (i in 0 until 24) discharge.record(i * interval, 100 - i / 6, 2_400_000 - i * 4_000)
        fun slower(i: Int) = discharge.record((24 + i) * interval, 96 - i / 12, 2_304_000 - i * 2_000)
        for (i in 0 until 72) slower(i)
        val minutes = slower(72)
        assertEquals(90 * 60L, minutes)
        assertEquals("预计剩余3天18小时", StandbyBattery(90, StandbyPowerSource.Battery, minutes).detail)
    }

    @Test fun distinguishesExternalPowerWithAndWithoutCharging() {
        val charging = StandbyBattery(94, StandbyPowerSource.Charging, 59)
        assertEquals("充电中", charging.status)
        assertEquals("约59分钟充满", charging.detail)
        assertNull(charging.copy(minutes = null).detail)
        val plugged = StandbyBattery(94, StandbyPowerSource.Plugged)
        assertEquals("已接电", plugged.status)
        assertEquals("未充电", plugged.detail)
    }
}
