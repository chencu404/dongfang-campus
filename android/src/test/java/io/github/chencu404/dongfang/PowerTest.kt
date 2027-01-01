package io.github.chencu404.dongfang

import io.github.chencu404.dongfang.data.Store
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.tools.PowerSource
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class PowerTest {
    private val server = MockWebServer()
    private var clock = 1_798_000_000_000L
    private val store = object : Store<Power> {
        var value: Power? = null
        override fun read() = value
        override fun write(value: Power) { this.value = value }
        override fun clear() { value = null }
    }
    private val room = Dorm(42, "示例公寓", "9-305")
    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun source() = PowerSource(store, server.url("/api/"), now = { clock })
    private fun reply(body: String) = server.enqueue(MockResponse().setHeader("Set-Cookie", "JSESSIONID=secret").setBody(body))
    private fun meter(left: String) = """{"status":"正常","currAmt":{"history":{"monthAmt":"95.2"},"monthAmt":6.4,"totalAmt":2386.7,
        "freeAmt":0,"surplusMny":"24.34","surplusBuyAmt":31.8,"surplusFreeAmt":null,"lastSurplusAmt":$left}}"""

    @Test fun nothingIsSentBeforeARoomIsChosen() = runBlocking {
        val power = source()
        assertTrue(power.refresh(force = true, details = true))
        assertEquals(0, server.requestCount)
        assertNull(store.value)
    }

    @Test fun meterIsReadOnceAnHourWithNothingButTheRoomNumber() = runBlocking {
        val power = source()
        power.choose(room)
        reply(meter("46.8"))
        assertTrue(power.refresh())
        val value = power.state.value
        assertEquals(46.8, value.meter!!.left!!, 0.0)
        assertEquals(24.34, value.meter!!.money!!, 0.0)
        assertEquals(95.2, value.meter!!.lastMonth!!, 0.0)
        assertNull(value.meter!!.gifted)
        assertEquals("正常", value.meter!!.state)
        assertEquals(value, store.value)
        assertFalse(value.failed)
        clock += 3_599_999
        power.refresh()
        assertEquals(1, server.requestCount)
        clock += 1
        reply(meter("45"))
        power.refresh()
        assertEquals(45.0, source().also { it.open() }.state.value.meter!!.left!!, 0.0)
        server.takeRequest()
        val request = server.takeRequest()
        assertEquals("/api/dormInf.htm?rId=42", request.path)
        assertNull(request.getHeader("Cookie"))
        assertEquals("okhttp", request.getHeader("User-Agent"))
    }

    @Test fun failuresKeepTheLastReadingAndWait() = runBlocking {
        val power = source()
        power.choose(room)
        reply(meter("46.8"))
        power.refresh()
        for (broken in listOf(MockResponse().setResponseCode(500), MockResponse().setBody("<html>"), MockResponse().setBody("{}"),
            MockResponse().setBody("""{"status":"","currAmt":{"lastSurplusAmt":"NaN"}}"""),
            MockResponse().setResponseCode(302).setHeader("Location", "https://example.invalid/"),
            MockResponse().setBody("x".repeat(1_100_000)), MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))) {
            clock += 3_600_000
            server.enqueue(broken)
            assertFalse(power.refresh())
            assertTrue(power.state.value.failed)
            assertEquals(46.8, power.state.value.meter!!.left!!, 0.0)
            val asked = server.requestCount
            clock += 60_000
            power.refresh()
            assertEquals(asked, server.requestCount)
        }
        reply("null")
        assertFalse(power.refresh(force = true))
        assertTrue(power.state.value.gone)
        reply(meter("40"))
        assertTrue(power.refresh(force = true))
        assertFalse(power.state.value.gone || power.state.value.failed)
    }

    @Test fun monthsAndPaymentsAcceptEveryKnownDateFormat() = runBlocking {
        val power = source()
        power.choose(room)
        reply(meter("46.8"))
        reply("""{"data":[{"balanceMonth":"2026-12","monthAmt":95.2,"monthGiftAmt":"15"},{"balanceMonth":202611,"monthAmt":"80"},
            {"balanceMonth":"2026年9月","monthAmt":7},{"balanceMonth":"2026-10-01 00:00:00","monthAmt":5},{"balanceMonth":"20260801","monthAmt":4},
            {"balanceMonth":"2026-13","monthAmt":1},{"balanceMonth":"x","monthAmt":1},{"monthAmt":1}],"status":{"statusCode":100}}""")
        reply("""{"data":[{"payTime":1766664840000,"money":50,"payMode":"线上"},{"payTime":"2026-11-01T08:30:59","money":"20.5"},{"payTime":null,"money":1}]}""")
        assertTrue(power.refresh(details = true))
        assertEquals(listOf("2026-08", "2026-09", "2026-10", "2026-11", "2026-12"), power.state.value.months.map { it.month })
        assertEquals(15.0, power.state.value.months.last().gift!!, 0.0)
        assertEquals(listOf("2026-11-01 08:30", "2025-12-25 20:14"), power.state.value.payments.map { it.time })
        assertTrue(power.refresh(details = true))
        assertEquals(3, server.requestCount)
        // An empty answer is a valid one.
        reply(meter("46")); reply("""{"data":[],"status":{"statusCode":100}}"""); reply("""{"data":[]}""")
        assertTrue(power.refresh(force = true, details = true))
        assertTrue(power.state.value.months.isEmpty())
    }

    @Test fun anotherRoomStartsAfreshAndClearingRemovesEverything() = runBlocking {
        val power = source()
        power.choose(room)
        power.alarm(20)
        reply(meter("46.8"))
        power.refresh()
        power.choose(room)
        assertNotNull(power.state.value.meter)
        power.choose(room.copy(id = 43, name = "9-306"))
        assertEquals(Power(room.copy(id = 43, name = "9-306"), alarm = 20), power.state.value)
        power.clear()
        assertNull(store.value)
        assertEquals(Power(), power.state.value)
    }

    @Test fun directoryIsOrderedByBuilding() = runBlocking {
        reply("""{"data":{"campusName":"示例","regions":[{"regionName":"住宿区","buildings":[
            {"buildingName":"七公寓A","rooms":[{"roomName":"7-201","rId":5}]},{"buildingName":"三公寓","rooms":[]},
            {"buildingName":"二公寓","rooms":[{"roomName":"2-1001","rId":7},{"roomName":"2-305","rId":"8"}]},
            {"buildingName":"一公寓","rooms":[{"roomName":"1-6110","rId":9},{"roomName":"坏"}]}]}]},"status":{"statusCode":100}}""")
        val all = source().directory()!!
        assertEquals(listOf("一公寓", "二公寓", "七公寓A"), all.keys.toList())
        assertEquals(listOf(1, 3), all.getValue("二公寓").map { it.floor })
        assertEquals(6, all.getValue("一公寓").single().floor)
        assertEquals(2, Dorm(1, "七公寓B", "7B201").floor)
        reply("""{"data":null}""")
        assertNull(source().directory())
    }

    private fun history(vararg left: Double, total: (Int) -> Double? = { null }) = left.foldIndexed(Power(room)) { i, power, value ->
        power.with(Meter(clock + i * Power.DAY, left = value, total = total(i)))
    }

    @Test fun estimateNeedsThreeDaysAndSurvivesTopUps() {
        assertNull(history(50.0, 47.0, 44.0).daily)
        assertEquals("连续记录 3 天后可以估算能用多久", history(50.0).outlook)
        assertEquals(3.0, history(50.0, 47.0, 44.0, 41.0).daily!!, .001)
        assertEquals(13, history(50.0, 47.0, 44.0, 41.0).daysLeft)
        // 30 kWh were bought on the third day. Only the running total still knows the use of that day.
        assertEquals(2.0, history(50.0, 47.0, 77.0, 74.0).daily!!, .001)
        assertEquals(3.0, history(50.0, 47.0, 74.0, 71.0) { 100 + it * 3.0 }.daily!!, .001)
        // Nobody at home, and a total that lags behind.
        assertNull(history(50.0, 50.0, 50.0, 50.0).daily)
        assertEquals("", history(50.0, 50.0, 50.0, 50.0).outlook)
        assertEquals(3.0, history(50.0, 47.0, 44.0, 41.0) { 100.0 }.daily!!, .001)
        assertEquals(0, history(9.0, 6.0, 3.0, 1.0).daysLeft)
        // Only the last reading of a day and a limited number of days are kept.
        assertEquals(1, Power(room).with(Meter(clock, left = 5.0)).with(Meter(clock + 1000, left = 4.0)).readings.size)
        assertEquals(40, history(*DoubleArray(60) { 100.0 - it }).readings.size)
    }

    @Test fun warningIsGivenOnlyForRecentLowReadings() {
        val low = Power(room).with(Meter(clock, left = 9.999))
        assertEquals("宿舍电量只剩 10 度，记得充值", low.warning(clock))
        assertNotNull(low.warning(clock - 60_000))
        assertNull(low.warning(clock + 2 * Power.DAY + 1))
        assertNull(low.copy(alarm = 0).warning(clock))
        assertNull(low.copy(alarm = 5).warning(clock))
        assertNull(Power(room).warning(clock))
        assertEquals(listOf("0", "0", "46.8", "100", "-1.25"), listOf(0.0, 0.001, 46.8, 100.0, -1.25).map(::amount))
    }

    @Test fun storedStateAndExampleCanBeRead() {
        val sample = examplePower(LocalDate.of(2027, 1, 2), clock)
        assertEquals(sample, Json.decodeFromString(Power.serializer(), Json.encodeToString(Power.serializer(), sample)))
        assertNotNull(sample.daysLeft)
        assertEquals("2026-12", sample.months.last().month)
    }
}
