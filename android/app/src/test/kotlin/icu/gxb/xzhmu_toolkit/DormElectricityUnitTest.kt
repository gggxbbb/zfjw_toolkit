package icu.gxb.xzhmu_toolkit

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
