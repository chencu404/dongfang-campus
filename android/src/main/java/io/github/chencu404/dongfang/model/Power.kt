package io.github.chencu404.dongfang.model

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.Serializable

/** One room of a dormitory. The number [id] is how the supplier's site names it. */
@Serializable
internal data class Dorm(val id: Long, val building: String, val name: String) {
    val title get() = "$building $name"
    /** Rooms are called 1-1001, 7-201 or 7B201: the block, then the floor and the number on it. */
    val floor: Int get() = Regex("""\d+$""").find(name)?.value?.first()?.digitToInt() ?: 0
}

/** What the meter said at one moment, in kilowatt-hours and yuan. The site may leave any of it out. */
@Serializable
internal data class Meter(
    val at: Long, val state: String = "", val left: Double? = null, val money: Double? = null,
    val bought: Double? = null, val gifted: Double? = null,
    val month: Double? = null, val lastMonth: Double? = null, val total: Double? = null
)

@Serializable internal data class MonthUse(val month: String, val amount: Double, val gift: Double? = null) {
    val time: YearMonth get() = YearMonth.parse(month)
}
@Serializable internal data class TopUp(val time: String, val money: Double, val way: String = "")
/** The last reading of a day. The site itself only knows months. */
@Serializable internal data class Reading(val day: String, val at: Long, val left: Double, val total: Double? = null)

/** Everything kept about the one room the student chose. */
@Serializable
internal data class Power(
    val room: Dorm? = null, val meter: Meter? = null,
    /** The last attempt, and whether the site no longer knew the room. */
    val tried: Long = 0, val gone: Boolean = false,
    val months: List<MonthUse> = emptyList(), val payments: List<TopUp> = emptyList(), val detailed: Long = 0,
    val readings: List<Reading> = emptyList(),
    /** Mention it once this much or less is left. 0 switches that off. */
    val alarm: Int = 10
) {
    val low: Boolean get() = alarm > 0 && (meter?.left ?: Double.MAX_VALUE) <= alarm

    /** The last attempt brought nothing, so an earlier reading is shown. */
    val failed: Boolean get() = tried > (meter?.at ?: 0)

    fun with(new: Meter): Power {
        val base = copy(meter = new, tried = new.at, gone = false)
        val left = new.left ?: return base
        val day = Instant.ofEpochMilli(new.at).atZone(beijing).toLocalDate().toString()
        return base.copy(readings = (readings.filterNot { it.day == day } + Reading(day, new.at, left, new.total)).takeLast(40))
    }

    /** Average use per day over at most two weeks, or null before three days have been recorded. */
    val daily: Double? get() {
        val last = readings.lastOrNull() ?: return null
        val recent = readings.filter { last.at - it.at in 0..14 * DAY }
        val days = (last.at - recent.first().at).toDouble() / DAY
        if (days < 2.5) return null
        // A top-up hides part of the use from the remaining amount, and the running total may be updated late.
        val drops = recent.zipWithNext().sumOf { (a, b) -> (a.left - b.left).coerceAtLeast(0.0) }
        val totals = recent.mapNotNull { it.total }
        val grown = if (totals.size == recent.size && totals.zipWithNext().all { (a, b) -> b >= a }) totals.last() - totals.first() else 0.0
        return (maxOf(drops, grown) / days).takeIf { it >= .05 }
    }

    val daysLeft: Int? get() {
        val left = meter?.left ?: return null
        return (left.coerceAtLeast(0.0) / (daily ?: return null)).toInt().takeIf { it <= 365 }
    }

    /** How long it will last, or why that is not known yet. */
    val outlook: String get() = when (val days = daysLeft) {
        null -> if (daily == null && readings.size < 4) "连续记录 3 天后可以估算能用多久" else ""
        0 -> "按最近用量，可能不够用一天"
        else -> "按最近用量，大约还能用 $days 天"
    }

    /** A line for the briefing. Old numbers would only mislead. */
    fun warning(now: Long): String? {
        val meter = meter ?: return null
        if (!low || now - meter.at > 2 * DAY) return null
        return "宿舍电量只剩 ${amount(meter.left!!)} 度，记得充值"
    }

    companion object { const val DAY = 86_400_000L }
}

/** At most two digits after the point, and none that say nothing. */
internal fun amount(value: Double): String =
    java.math.BigDecimal.valueOf(value).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().let { if (it == "0.00") "0" else it }

internal fun examplePower(today: LocalDate, now: Long): Power {
    val use = listOf(62.4, 58.1, 71.6, 84.3, 90.2, 66.8, 12.5, 9.7, 55.3, 73.9, 88.6, 95.2)
    val month = YearMonth.from(today)
    return Power(Dorm(0, "示例公寓", "101"), Meter(now, "正常", 46.8, 24.34, 31.8, 15.0, 6.4, 95.2, 2386.7),
        months = use.mapIndexed { i, value -> MonthUse(month.minusMonths((use.size - i).toLong()).toString(), value, 15.0) },
        payments = listOf(TopUp("${today.minusDays(9)} 20:14", 50.0, "线上支付"), TopUp("${today.minusDays(41)} 12:30", 50.0, "线上支付")),
        readings = (7L downTo 0L).map { Reading(today.minusDays(it).toString(), now - it * Power.DAY, 46.8 + it * 3.1, 2386.7 - it * 3.1) })
}
