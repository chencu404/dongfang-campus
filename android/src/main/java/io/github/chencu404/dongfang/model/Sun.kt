package io.github.chencu404.dongfang.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/** Where the sun is over the campus in Harbin. Computed from the clock alone, without network or location. */
internal object Sun {
    private const val LATITUDE = 45.75
    private const val LONGITUDE = 126.63

    /** Declination in radians and the equation of time in minutes (NOAA general solar position). */
    private fun orbit(date: LocalDate, hour: Double): Pair<Double, Double> {
        val g = 2 * PI / date.lengthOfYear() * (date.dayOfYear - 1 + (hour - 12) / 24)
        val tilt = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) +
            0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val drift = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) -
            0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        return tilt to drift
    }

    /** Degrees above the horizon, negative at night. [at] is Beijing time, which follows the 120° meridian. */
    fun height(at: LocalDateTime): Double {
        val hour = at.hour + at.minute / 60.0
        val (tilt, drift) = orbit(at.toLocalDate(), hour)
        val angle = Math.toRadians((hour * 60 + drift + 4 * LONGITUDE - 480) / 4 - 180)
        val place = Math.toRadians(LATITUDE)
        return Math.toDegrees(asin(sin(place) * sin(tilt) + cos(place) * cos(tilt) * cos(angle)))
    }

    /** Sunrise and sunset in Beijing time. Both exist every day at this latitude. */
    fun day(date: LocalDate): Pair<LocalTime, LocalTime> {
        val (tilt, drift) = orbit(date, 12.0)
        val place = Math.toRadians(LATITUDE)
        // 90.833° accounts for refraction and the radius of the disc.
        val half = Math.toDegrees(acos(cos(Math.toRadians(90.833)) / (cos(place) * cos(tilt)) - tan(place) * tan(tilt)))
        fun clock(angle: Double) = LocalTime.MIDNIGHT.plusMinutes(
            (720 - 4 * (LONGITUDE + angle) - drift + 480).roundToInt().toLong())
        return clock(half) to clock(-half)
    }
}
