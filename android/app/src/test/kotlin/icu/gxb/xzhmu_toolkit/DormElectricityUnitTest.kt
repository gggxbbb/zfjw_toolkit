package icu.gxb.xzhmu_toolkit

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class DormElectricityUnitTest {
    @Test
    fun parsesWeComHashFragmentAndStandardQueryLinks() {
        val wecom = "https://xqh5.17wanxiao.com/userwaterelec/index.html#/login?customerid=1000058&name=%E5%BC%A0%E4%B8%89&outid=202302010410&token=secret"
        assertEquals(DormAccount("1000058", "202302010410"), parseWanxiaoLink(wecom))

        val standard = "https://h5.17wanxiao.com/app?customercode=1000058&account=20230001"
        assertEquals(DormAccount("1000058", "20230001"), parseWanxiaoLink(standard))

        assertThrows(IllegalArgumentException::class.java) { parseWanxiaoLink("http://xqh5.17wanxiao.com/login?customerid=1&outid=2") }
        assertThrows(IllegalArgumentException::class.java) { parseWanxiaoLink("https://example.com/?customerid=1&outid=2") }
        assertThrows(IllegalStateException::class.java) { parseWanxiaoLink("https://xqh5.17wanxiao.com/index.html#/login?customerid=1") }
    }

    @Test
    fun followsAccountBindingWhenNoTargetConfigured() {
        val single = resolveOrRepairBinding(null) { method, _ ->
            assertEquals("getbindroom", method)
            JSONObject("""{"existflag":"1","roomverify":"rv-1","roomfullname":"西校区_9号宿舍楼_4层_412房间"}""")
        }
        assertEquals(DormBindingResult("rv-1", "西校区_9号宿舍楼_4层_412房间", rebound = false), single)

        val multi = resolveOrRepairBinding(null) { _, _ ->
            JSONObject("""{"existflag":"2","roomlist":[{"roomverify":"rv-a","roomfullname":"A室"},{"roomverify":"rv-b","roomfullname":"B室"}]}""")
        }
        assertEquals(DormBindingResult("rv-a", "A室", rebound = false), multi)

        assertThrows(IllegalStateException::class.java) {
            resolveOrRepairBinding(null) { _, _ -> JSONObject("""{"existflag":"0"}""") }
        }
    }

    @Test
    fun keepsTargetBindingWhenAlreadyMatchedAndRepairsWhenDrifted() {
        val target = DormRoomTarget("3", "西校区", "32", "9号宿舍楼", "154", "4层", "412", "412房间")
        val calls = mutableListOf<Pair<String, Map<String, String>>>()

        val matched = resolveOrRepairBinding(target) { method, fields ->
            calls += method to fields.toMap()
            JSONObject("""{"existflag":"1","roomverify":"rv-ok","roomfullname":"西校区_9号宿舍楼_4层_412房间"}""")
        }
        assertEquals(DormBindingResult("rv-ok", target.fullName, rebound = false), matched)
        assertEquals(listOf("getbindroom"), calls.map { it.first })

        // Single stale room -> unbindroom(roomverify) -> bindroom -> getbindroom verify
        calls.clear()
        var singleStep = 0
        val singleRepaired = resolveOrRepairBinding(target) { method, fields ->
            calls += method to fields.toMap()
            when (method) {
                "getbindroom" -> if (singleStep++ == 0) {
                    JSONObject("""{"existflag":"1","roomverify":"old-rv","roomfullname":"东校区_1号楼_1层_101"}""")
                } else {
                    JSONObject("""{"existflag":"1","roomverify":"new-rv","roomfullname":"西校区_9号宿舍楼_4层_412房间"}""")
                }
                else -> JSONObject("""{"result":"0"}""")
            }
        }
        assertEquals(DormBindingResult("new-rv", target.fullName, rebound = true), singleRepaired)
        assertEquals(listOf("getbindroom", "unbindroom", "bindroom", "getbindroom"), calls.map { it.first })
        assertEquals("old-rv", calls[1].second["roomverify"])
        assertEquals("412", calls[2].second["roomnum"])

        // Multi stale rooms -> unbindroom(roomverifylist) -> bindroom -> getbindroom verify
        calls.clear()
        var multiStep = 0
        val multiRepaired = resolveOrRepairBinding(target) { method, fields ->
            calls += method to fields.toMap()
            when (method) {
                "getbindroom" -> if (multiStep++ == 0) {
                    JSONObject("""{"existflag":"2","roomlist":[{"roomverify":"r1"},{"roomverify":"r2"}]}""")
                } else {
                    JSONObject("""{"existflag":"1","roomverify":"rv-fixed","roomfullname":"西校区_9号宿舍楼_4层_412房间"}""")
                }
                else -> JSONObject("""{"result":"0"}""")
            }
        }
        assertEquals(DormBindingResult("rv-fixed", target.fullName, rebound = true), multiRepaired)
        assertEquals("r1,r2", calls[1].second["roomverifylist"])
    }

    @Test
    fun forecastsDaysDailyUsageCostAndDualAlerts() {
        val day = 86_400_000L
        val history = listOf(
            ElectricityReading(10 * day, 20.0), // earlier before recharge
            ElectricityReading(11 * day, 50.0), // recharge
            ElectricityReading(13 * day, 40.0), // out of order duplicate check
            ElectricityReading(12 * day, 45.0),
            ElectricityReading(13 * day, 40.0),
        )
        assertEquals(5.0, electricityDailyUsage(history)!!, 0.0001)
        assertEquals(8.0, electricityDays(history)!!, 0.0001)
        assertEquals(21.92, electricityCost(40.0), 0.0001)
        assertEquals("¥21.92", formatElectricityCost(40.0))

        // Older than 14 days ignored
        val stale = listOf(ElectricityReading(1L, 50.0), ElectricityReading(16 * day, 30.0))
        assertNull(electricityDays(stale))
        assertNull(electricityDailyUsage(stale))

        // Zero balance returns 0 days immediately
        assertEquals(0.0, electricityDays(listOf(ElectricityReading(1L, 0.0)))!!, 0.0001)

        // Dual alerts + zero disables
        val both = evaluateElectricityAlert(8.0, 2.5, 10.0, 3.0)
        assertTrue(both.lowBalance && both.lowTime && both.hasAlert)
        val timeOnly = evaluateElectricityAlert(12.0, 2.5, 10.0, 3.0)
        assertFalse(timeOnly.lowBalance)
        assertTrue(timeOnly.lowTime && timeOnly.hasAlert)
        val disabled = evaluateElectricityAlert(2.0, 0.5, 0.0, 0.0)
        assertFalse(disabled.hasAlert)

        // Room target JSON round-trip
        val target = DormRoomTarget("3", "西校区", "32", "9号宿舍楼", "154", "4层", "412", "412房间")
        assertEquals(target, DormRoomTarget.fromJson(JSONObject(target.toJson().toString())))
    }

    @Test
    fun parsesPageHistoryAndMonthDetailAndMergesDuplicates() {
        val page = JSONObject(
            """
            {
              "result": "0",
              "roomverify": "3-32--154-412",
              "modlist": [
                {
                  "accode": 51101,
                  "odd": 382.49,
                  "todayuse": 5.11,
                  "collecdate": "2026-11-29 17:42:13",
                  "modstatus": "一般送电",
                  "weekuselist": [
                    {"date": "11-23", "weekday": "星期一", "use": 7.22, "formatweek": {"time": 1795363200000}},
                    {"date": "11-24", "weekday": "星期二", "use": 8.12, "formatweek": {"time": 1795449600000}},
                    {"date": "11-25", "weekday": "星期三", "use": 8.13, "formatweek": {"time": 1795536000000}},
                    {"date": "11-26", "weekday": "星期四", "use": 8.24, "formatweek": {"time": 1795622400000}},
                    {"date": "11-27", "weekday": "星期五", "use": 9.13, "formatweek": {"time": 1795708800000}},
                    {"date": "11-28", "weekday": "星期六", "use": 9.21, "formatweek": {"time": 1795795200000}},
                    {"date": "11-29", "weekday": "星期日", "use": 5.11, "formatweek": {"time": 1795881600000}}
                  ],
                  "monthuselist": [
                    {"monthuse": 6.5, "yearmonth": "2026.09"},
                    {"monthuse": 46.16, "yearmonth": "2026.10"},
                    {"monthuse": 42.36, "yearmonth": "2026.10"},
                    {"monthuse": 233.44, "yearmonth": "2026.11"}
                  ]
                }
              ]
            }
            """.trimIndent(),
        )
        val details = parseDormPageDetails(page)
        assertEquals("51101", details.meterType)
        assertEquals(382.49, details.balance, 0.0001)
        assertEquals(5.11, details.todayUse!!, 0.0001)
        assertEquals("2026-11-29 17:42:13", details.collectedAt)
        assertEquals("一般送电", details.meterStatus)
        assertEquals(7, details.weeklyUsage.size)
        assertEquals(listOf("2026-09", "2026-10", "2026-11"), details.monthlyUsage.map { it.yearMonth })
        assertEquals(88.52, details.monthlyUsage[1].use, 0.0001)

        val monthDetail = parseDormMonthDetail(
            JSONObject(
                """
                {
                  "result": "0",
                  "yearmonth": "2026-10",
                  "monthuse": "88.52",
                  "dayuselist": [
                    {"date": "2026-10-28", "dayuse": 8.0},
                    {"date": "2026-10-27", "dayuse": 2.21},
                    {"date": "2026-10-27", "dayuse": 6.23}
                  ]
                }
                """.trimIndent(),
            ),
        )
        assertEquals("2026-10", monthDetail.yearMonth)
        assertEquals(88.52, monthDetail.monthUse, 0.0001)
        assertEquals(2, monthDetail.days.size)
        assertEquals("2026-10-28", monthDetail.days[0].date)
        assertEquals("2026-10-27", monthDetail.days[1].date)
        assertEquals(8.44, monthDetail.days[1].use, 0.0001)
    }

    @Test
    fun prefersServerWeeklyUsageExcludingReferenceDayAndHandlesZeroDays() {
        fun millis(date: String) = LocalDate.parse(date).atStartOfDay(campusZone).toInstant().toEpochMilli()
        val refDate = LocalDate.of(2026, 11, 29)
        val weekly = listOf(
            DormDailyUsage("11-23", "星期一", 7.22, millis("2026-11-23")),
            DormDailyUsage("11-24", "星期二", 8.12, millis("2026-11-24")),
            DormDailyUsage("11-25", "星期三", 8.13, millis("2026-11-25")),
            DormDailyUsage("11-26", "星期四", 8.24, millis("2026-11-26")),
            DormDailyUsage("11-27", "星期五", 9.13, millis("2026-11-27")),
            DormDailyUsage("11-28", "星期六", 9.21, millis("2026-11-28")),
            DormDailyUsage("11-29", "星期日", 5.11, millis("2026-11-29")),
        )
        val singleReading = listOf(ElectricityReading(LocalDate.of(2026, 11, 29).atTime(17, 42).toInstant(ZoneOffset.ofHours(8)).toEpochMilli(), 382.49))
        val expectedDaily = (7.22 + 8.12 + 8.13 + 8.24 + 9.13 + 9.21) / 6.0
        assertEquals(expectedDaily, electricityDailyUsage(singleReading, weekly, refDate)!!, 0.0001)
        assertEquals(382.49 / expectedDaily, electricityDays(singleReading, weekly, refDate)!!, 0.0001)

        // Leading zero usage days are trimmed before averaging
        val withZeros = listOf(
            DormDailyUsage("11-25", "星期三", 0.0),
            DormDailyUsage("11-26", "星期四", 0.0),
            DormDailyUsage("11-27", "星期五", 6.0),
            DormDailyUsage("11-28", "星期六", 8.0),
            DormDailyUsage("11-29", "星期日", 1.0),
        )
        assertEquals(7.0, serverDailyUsage(withZeros, refDate)!!, 0.0001)

        // Falls back to reading history when server weekly usage has no completed positive days
        val day = 86_400_000L
        val readings = listOf(ElectricityReading(1 * day, 20.0), ElectricityReading(3 * day, 12.0))
        assertEquals(4.0, electricityDailyUsage(readings, listOf(DormDailyUsage("11-29", "星期日", 1.0)), refDate)!!, 0.0001)
    }

    @Test
    fun homeUsesMeterCollectionTimeForDepletionAndLowBalance() {
        val now = LocalDateTime.parse("2026-11-29T18:00:00")
        val sample = DormElectricitySnapshot(
            account = DormAccount("school", "student"), targetRoom = null, currentRoom = "101", meterType = "51101",
            readings = listOf(ElectricityReading(now.atZone(campusZone).toInstant().toEpochMilli(), 0.0)),
            thresholdKwh = 0.0, thresholdDays = 0.0, lastReboundAt = 0, lastError = "",
            collectedAt = "2026-11-28 18:00:00", todayUse = 3.0,
        )
        val atBoundary = sample.homeSignal(now)
        assertTrue(atBoundary.fresh && atBoundary.depleted)
        assertFalse(atBoundary.low)
        assertNull(atBoundary.todayUse)
        assertEquals(DormHomeSignal(), sample.homeSignal(now.plusSeconds(1)))
        for (date in listOf("", "2026-11-29", "2026-11-29 18:00:01")) {
            assertEquals(DormHomeSignal(), sample.copy(collectedAt = date).homeSignal(now))
        }
        val latest = sample.latest!!
        assertTrue(sample.copy(readings = listOf(latest.copy(balance = -0.5))).homeSignal(now).depleted)
        val low = sample.copy(readings = listOf(latest.copy(balance = 5.0)), thresholdKwh = 10.0).homeSignal(now)
        assertTrue(low.low && !low.depleted)
    }

    @Test
    fun comparesYesterdayWithTheMedianOfPreviousCompletedDays() {
        val now = LocalDateTime.parse("2027-01-02T10:00:00")
        val sample = DormElectricitySnapshot(
            account = DormAccount("school", "student"), targetRoom = null, currentRoom = "101", meterType = "51101",
            readings = listOf(ElectricityReading(now.atZone(campusZone).toInstant().toEpochMilli(), 50.0)),
            thresholdKwh = 10.0, thresholdDays = 3.0, lastReboundAt = 0, lastError = "",
            collectedAt = "2027-01-02 08:00:00",
        )
        val baseline = listOf(DormDailyUsage("12-31", "", 4.0), DormDailyUsage("12-30", "", 1.0), DormDailyUsage("12-28", "", 10.0))
        val partialToday = DormDailyUsage("01-02", "", 20.0)
        fun change(use: Double, days: List<DormDailyUsage> = baseline): DormUsageChange? {
            val usage = days + partialToday + DormDailyUsage("2027-01-01", "", use)
            return sample.copy(weeklyUsage = usage).homeSignal(now).usageChange
        }
        assertEquals(DormUsageChange(6.0, 4.0), change(6.0))
        assertEquals(DormUsageChange(2.0, 4.0), change(2.0))
        assertEquals(DormUsageChange(6.3, 4.2), change(6.3, baseline.map { it.copy(use = 4.2) }))
        assertNull(change(5.99))
        assertNull(change(2.0, baseline.map { it.copy(use = 1.0) }))
        assertNull(change(12.0, baseline.map { it.copy(use = 10.0) }))
        assertNull(change(8.0, baseline.map { it.copy(use = 0.0) }))
        assertNull(change(8.0, baseline.take(2) + DormDailyUsage("12-26", "", 4.0)))
        assertNull(sample.copy(weeklyUsage = baseline + partialToday).homeSignal(now).usageChange)
        val old = sample.copy(collectedAt = "2027-01-01 18:00:00", weeklyUsage = baseline + DormDailyUsage("01-01", "", 8.0))
        assertNull(old.homeSignal(now).usageChange)
    }

    @Test
    fun evaluatesIndependentDormAutoRefreshPolicy() {
        val scheduler = DormRefreshScheduler()
        assertEquals(DormAutoRefreshPolicy.EveryOpen, DormAutoRefreshPolicy.fromKey(null))
        assertEquals(DormAutoRefreshPolicy.EveryOpen, DormAutoRefreshPolicy.fromKey("unknown"))

        assertFalse(scheduler.shouldRefresh(configured = false, policy = DormAutoRefreshPolicy.EveryOpen, lastReadingTime = 0L, nowMillis = 10_000L, elapsedMillis = 5_000L, inFlight = false))
        assertFalse(scheduler.shouldRefresh(configured = true, policy = DormAutoRefreshPolicy.ManualOnly, lastReadingTime = 0L, nowMillis = 10_000L, elapsedMillis = 5_000L, inFlight = false))
        assertFalse(scheduler.shouldRefresh(configured = true, policy = DormAutoRefreshPolicy.EveryOpen, lastReadingTime = 0L, nowMillis = 10_000L, elapsedMillis = 5_000L, inFlight = true))

        // First open triggers
        assertTrue(scheduler.shouldRefresh(configured = true, policy = DormAutoRefreshPolicy.EveryOpen, lastReadingTime = 9_500L, nowMillis = 10_000L, elapsedMillis = 5_000L, inFlight = false))
        // Debounced within 2s
        assertFalse(scheduler.shouldRefresh(configured = true, policy = DormAutoRefreshPolicy.EveryOpen, lastReadingTime = 9_500L, nowMillis = 11_000L, elapsedMillis = 6_000L, inFlight = false))
        // Interval30m blocks when < 30m since last reading
        assertFalse(scheduler.shouldRefresh(configured = true, policy = DormAutoRefreshPolicy.Interval30m, lastReadingTime = 10_000L, nowMillis = 10_000L + 10 * 60_000L, elapsedMillis = 20_000L, inFlight = false))
        // Interval30m triggers once >= 30m elapsed
        assertTrue(scheduler.shouldRefresh(configured = true, policy = DormAutoRefreshPolicy.Interval30m, lastReadingTime = 10_000L, nowMillis = 10_000L + autoRefreshIntervalMillis, elapsedMillis = 30_000L, inFlight = false))
        // EveryOpen triggers immediately after debounce regardless of recent reading
        assertTrue(scheduler.shouldRefresh(configured = true, policy = DormAutoRefreshPolicy.EveryOpen, lastReadingTime = 39_000L, nowMillis = 40_000L, elapsedMillis = 33_000L, inFlight = false))
    }
}
