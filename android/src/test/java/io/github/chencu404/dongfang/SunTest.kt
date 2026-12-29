package io.github.chencu404.dongfang

import io.github.chencu404.dongfang.model.Sun
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SunTest {
    private fun near(expected: String, actual: LocalTime) =
        assertTrue("$expected vs $actual", Duration.between(LocalTime.parse(expected), actual).abs().toMinutes() <= 3)

    @Test fun followsTheSeasonsInHarbin() {
        Sun.day(LocalDate.of(2026, 6, 21)).let { (rise, set) -> near("03:43", rise); near("19:27", set) }
        Sun.day(LocalDate.of(2026, 12, 21)).let { (rise, set) -> near("07:12", rise); near("15:52", set) }
    }

    @Test fun heightIsZeroAtTheHorizonAndHighestAtNoon() {
        val date = LocalDate.of(2026, 12, 30)
        val (rise, set) = Sun.day(date)
        assertEquals(-0.8, Sun.height(date.atTime(rise)), 0.4)
        assertEquals(-0.8, Sun.height(date.atTime(set)), 0.4)
        val top = (0 until 1440).maxBy { Sun.height(date.atStartOfDay().plusMinutes(it.toLong())) }
        // Solar noon in Harbin comes about half an hour before twelve o'clock Beijing time.
        near("11:36", LocalTime.MIDNIGHT.plusMinutes(top.toLong()))
        assertEquals(21.1, Sun.height(date.atStartOfDay().plusMinutes(top.toLong())), 0.6)
        assertTrue(Sun.height(date.atTime(0, 0)) < -40)
    }
}
