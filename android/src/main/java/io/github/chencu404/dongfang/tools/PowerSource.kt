package io.github.chencu404.dongfang.tools

import io.github.chencu404.dongfang.data.Store
import io.github.chencu404.dongfang.model.*
import java.time.Instant
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** The page for people, where a top-up is paid. */
const val POWER_PAGE = "http://dfxydk.hrbydzn.cn/home"

/**
 * Reads the meter of one dormitory room from the supplier's site, which needs no account and offers no HTTPS.
 * A request therefore holds nothing but the number of the room. It has its own client, so that no cookie or session of
 * the school system can end up in it, and no redirect is followed. Nothing is sent before a room was chosen.
 */
internal class PowerSource(
    private val store: Store<Power>, private val base: HttpUrl = "http://dfxydk.hrbydzn.cn/api/".toHttpUrl(),
    client: OkHttpClient = OkHttpClient(), private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val http = client.newBuilder().cookieJar(CookieJar.NO_COOKIES).followRedirects(false)
        .callTimeout(12, TimeUnit.SECONDS).build()
    /** Held only while something is stored, so that leaving the account never waits for the network. */
    private val lock = Mutex()
    private val asking = Mutex()
    private var opened = false
    private val mutable = MutableStateFlow(Power())
    val state = mutable.asStateFlow()

    private suspend fun edit(change: (Power) -> Power?) = withContext(io) {
        lock.withLock {
            load()
            val next = change(mutable.value) ?: return@withLock
            store.write(next)
            mutable.value = next
        }
    }

    private fun load() {
        if (opened) return
        // A file that can no longer be read only costs the choice of the room.
        mutable.value = runCatching { store.read() }.getOrNull() ?: Power()
        opened = true
    }

    suspend fun open() = withContext(io) { lock.withLock { load() } }

    suspend fun choose(room: Dorm) = edit { if (it.room == room) null else Power(room, alarm = it.alarm) }
    suspend fun alarm(value: Int) = edit { it.copy(alarm = value) }
    suspend fun clear() = withContext(io) {
        lock.withLock {
            store.clear()
            opened = true
            mutable.value = Power()
        }
    }

    /**
     * Asks at most once an hour unless [force] is set, and for months and payments only with [details], twice a day.
     * Returns false when something could not be read. The earlier values then stay.
     */
    suspend fun refresh(force: Boolean = false, details: Boolean = false): Boolean = asking.withLock {
        try {
            open()
            val old = state.value
            val room = old.room ?: return true
            fun due(since: Long, pause: Long) = force || now() - since !in 0 until pause
            if (due(old.meter?.at ?: 0, HOUR) && due(old.tried, RETRY)) {
                val meter = try {
                    val answer = get("dormInf.htm", room)
                    if (answer is JsonNull) null else meter(answer, now())
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    edit { if (it.room == room) it.copy(tried = now()) else null }
                    return false
                }
                edit { if (it.room != room) null else if (meter == null) it.copy(tried = now(), gone = true) else it.with(meter) }
                if (meter == null) return false
            }
            if (details && due(old.detailed, 12 * HOUR)) {
                val months = months(get("history.htm", room, paged = true))
                val payments = payments(get("payList.htm", room, paged = true))
                edit { if (it.room == room) it.copy(months = months, payments = payments, detailed = now()) else null }
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { false }
    }

    /** Every building with its rooms, or null when the site cannot be reached. Not stored. */
    suspend fun directory(): Map<String, List<Dorm>>? = try {
        directory(get("campus.htm", null))
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) { null }

    private suspend fun get(path: String, room: Dorm?, paged: Boolean = false): JsonElement = runInterruptible(io) {
        val url = base.newBuilder().addPathSegment(path)
        if (room != null) url.addQueryParameter("rId", room.id.toString())
        if (paged) url.addQueryParameter("paging.pageCurrent", "1").addQueryParameter("paging.pageSize", "$PAGE")
        http.newCall(Request.Builder().url(url.build()).header("User-Agent", "okhttp").build()).execute().use { reply ->
            check(reply.isSuccessful)
            val source = checkNotNull(reply.body).source()
            check(!source.request(LIMIT + 1))
            Json.parseToJsonElement(source.readUtf8())
        }
    }

    companion object {
        private const val HOUR = 3_600_000L
        private const val RETRY = 5 * 60_000L
        private const val LIMIT = 1_048_576L
        private const val PAGE = 60
        private val minutes = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

        private fun JsonObject.text(name: String) = (get(name) as? JsonPrimitive)?.contentOrNull?.trim()
        /** Anything that cannot be an amount counts as not given. */
        private fun JsonObject.number(name: String) = text(name)?.toDoubleOrNull()?.takeIf { it.isFinite() && it in -1e7..1e7 }
        private fun rows(raw: JsonElement) = (raw.jsonObject["data"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

        fun meter(raw: JsonElement, at: Long): Meter {
            val root = raw.jsonObject.let { if (it["currAmt"] is JsonObject) it else it.getValue("data").jsonObject }
            val now = root.getValue("currAmt").jsonObject
            val meter = Meter(at, root.text("status").orEmpty().take(20), now.number("lastSurplusAmt"), now.number("surplusMny"),
                now.number("surplusBuyAmt"), now.number("surplusFreeAmt"), now.number("monthAmt"),
                (now["history"] as? JsonObject)?.number("monthAmt"), now.number("totalAmt"))
            check(meter.left != null || meter.money != null)
            return meter
        }

        fun months(raw: JsonElement): List<MonthUse> = rows(raw).mapNotNull { row ->
            val month = row.text("balanceMonth")?.let(::month) ?: return@mapNotNull null
            MonthUse(month.toString(), row.number("monthAmt") ?: return@mapNotNull null, row.number("monthGiftAmt"))
        }.distinctBy { it.month }.sortedBy { it.month }

        /** Seen as 2026-12, 202612 or a whole date. A longer number is a moment in milliseconds. */
        private fun month(text: String): YearMonth? = runCatching {
            if (text.length >= 12 && text.all(Char::isDigit)) YearMonth.from(Instant.ofEpochMilli(text.toLong()).atZone(beijing))
            else Regex("""(20\d\d)\D?(\d{1,2})(?:\D.*|\d\d)?""").matchEntire(text)!!.destructured.let { (y, m) -> YearMonth.of(y.toInt(), m.toInt()) }
        }.getOrNull()

        fun payments(raw: JsonElement): List<TopUp> = rows(raw).mapNotNull { row ->
            val text = row.text("payTime") ?: return@mapNotNull null
            val time = if (text.length >= 12 && text.all(Char::isDigit)) minutes.format(Instant.ofEpochMilli(text.toLong()).atZone(beijing))
                else text.replace('T', ' ').take(16)
            TopUp(time, row.number("money") ?: return@mapNotNull null, row.text("payMode").orEmpty().take(20))
        }.sortedByDescending { it.time }

        fun directory(raw: JsonElement): Map<String, List<Dorm>> {
            val regions = raw.jsonObject.getValue("data").jsonObject.getValue("regions").jsonArray.map { it.jsonObject }
            val result = regions.flatMap { region -> (region["buildings"] as? JsonArray).orEmpty().map { it.jsonObject } }.associate { building ->
                val name = building.text("buildingName").orEmpty().also { check(it.isNotEmpty()) }
                name to (building["rooms"] as? JsonArray).orEmpty().map { it.jsonObject }.mapNotNull { room ->
                    Dorm(room.text("rId")?.toLongOrNull() ?: return@mapNotNull null, name, room.text("roomName") ?: return@mapNotNull null)
                }
            }.filterValues { it.isNotEmpty() }
            check(result.isNotEmpty())
            return result.toList().sortedWith(compareBy({ "一二三四五六七八九十".indexOf(it.first.first()) }, { it.first })).toMap()
        }
    }
}
