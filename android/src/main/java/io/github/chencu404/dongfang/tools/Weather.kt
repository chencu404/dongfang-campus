package io.github.chencu404.dongfang.tools

import io.github.chencu404.dongfang.model.*
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
internal data class Weather(
    val at: Long, val temperature: Double, val code: Int, val high: Double, val low: Double,
    val rain: Int, val tomorrowHigh: Double, val tomorrowLow: Double, val tomorrowCode: Int
) {
    val text get() = describe(code)
    fun advice(first: LocalTime?): String {
        val parts = listOfNotNull(
            if (low <= -20) "气温很低，注意防寒防滑" else if (low <= 0) "注意保暖" else if (high >= 30) "注意防暑" else null,
            if (rain >= 50) (if (high <= 0) "可能下雪，出门留足时间" else "可能下雨，记得带伞") else null
        )
        if (parts.isEmpty()) return if (first == null) "" else "首节 $first，适宜出行"
        return parts.joinToString("，") + if (first != null) "。首节 $first" else ""
    }

    companion object {
        fun describe(code: Int) = when (code) {
            0 -> "晴"; 1 -> "晴间多云"; 2 -> "多云"; 3 -> "阴"; 45, 48 -> "雾"
            in 51..57 -> "毛毛雨"; in 61..67 -> "雨"; in 71..77 -> "雪"; in 80..82 -> "阵雨"
            85, 86 -> "阵雪"; in 95..99 -> "雷雨"; else -> "未知"
        }
    }
}

/**
 * Off by default. The request carries only the fixed, rounded campus area: no account, device location or cookie.
 * Data by Open-Meteo.com, CC BY 4.0, free for non-commercial use.
 */
internal class WeatherSource(
    private val load: () -> String?, private val save: (String?) -> Unit,
    private val base: HttpUrl = "https://api.open-meteo.com/v1/forecast".toHttpUrl(),
    client: OkHttpClient = OkHttpClient(), private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val http = client.newBuilder().cookieJar(CookieJar.NO_COOKIES).followRedirects(false)
        .callTimeout(12, TimeUnit.SECONDS).build()
    private val mutable = MutableStateFlow(load()?.let { runCatching { Json.decodeFromString<Weather>(it) }.getOrNull() })
    val state = mutable.asStateFlow()

    suspend fun refresh(force: Boolean = false): Boolean {
        val age = now() - (state.value?.at ?: 0)
        if (!force && age in 0 until 3_600_000L) return true
        return try {
            val value = runInterruptible(io) { fetch() }
            save(Json.encodeToString(value))
            mutable.value = value
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) { false }
    }

    fun clear() {
        save(null)
        mutable.value = null
    }

    private fun fetch(): Weather {
        val url = base.newBuilder().addQueryParameter("latitude", "45.9").addQueryParameter("longitude", "126.6")
            .addQueryParameter("current", "temperature_2m,weather_code")
            .addQueryParameter("daily", "temperature_2m_max,temperature_2m_min,weather_code,precipitation_probability_max")
            .addQueryParameter("timezone", "Asia/Shanghai").addQueryParameter("forecast_days", "2").build()
        http.newCall(Request.Builder().url(url).header("User-Agent", "okhttp").build()).execute().use { reply ->
            check(reply.isSuccessful)
            val source = checkNotNull(reply.body).source()
            check(!source.request(65_537))
            val root = Json.parseToJsonElement(source.readUtf8()).jsonObject
            val current = root.getValue("current").jsonObject
            val daily = root.getValue("daily").jsonObject
            fun day(name: String, i: Int) = daily.getValue(name).jsonArray[i].jsonPrimitive
            return Weather(now(), current.getValue("temperature_2m").jsonPrimitive.double,
                current.getValue("weather_code").jsonPrimitive.int, day("temperature_2m_max", 0).double,
                day("temperature_2m_min", 0).double, day("precipitation_probability_max", 0).intOrNull ?: 0,
                day("temperature_2m_max", 1).double, day("temperature_2m_min", 1).double, day("weather_code", 1).int)
        }
    }
}
