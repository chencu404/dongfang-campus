package io.github.chencu404.dongfang.model

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

val beijing: ZoneId = ZoneId.of("Asia/Shanghai")

fun LocalDate.monday(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

@Serializable
enum class CalendarSource { SCHOOL, ESTIMATE, MANUAL }

@Serializable
data class Term(
    val year: Int,
    val semester: Int,
    val firstDay: String,
    val source: CalendarSource,
    val duration: Int = 20
) {
    init {
        require(year in 2000..2099 && semester in 1..2 && duration in 1..30)
        require(monday.dayOfWeek == DayOfWeek.MONDAY)
        require(monday.year in year..year + 1)
    }

    val monday: LocalDate get() = LocalDate.parse(firstDay)
    val label: String get() = "$year–${year + 1} 学年 第${if (semester == 1) "一" else "二"}学期"
    fun sameAs(other: Term) = year == other.year && semester == other.semester

    // Floor division matters for the days immediately before the first Monday.
    fun week(date: LocalDate) = Math.floorDiv(ChronoUnit.DAYS.between(monday, date).toInt(), 7) + 1
    fun date(week: Int, day: Int) = monday.plusWeeks(week - 1L).plusDays(day - 1L)
    fun manual(date: LocalDate) = copy(firstDay = date.monday().toString(), source = CalendarSource.MANUAL)

    companion object {
        fun fromSchool(year: Int, semester: Int, start: LocalDate, end: LocalDate? = null): Term {
            val monday = start.monday()
            val duration = end?.let { (ChronoUnit.DAYS.between(monday, it) / 7 + 1).toInt() }
            return Term(year, semester, monday.toString(), CalendarSource.SCHOOL,
                duration?.takeIf { it in 1..30 } ?: 20)
        }

        fun defaultFor(year: Int, semester: Int): Term {
            // Confirmed on the school's student calendar. Never reuse this date for another term.
            if (year == 2026 && semester == 1) {
                return fromSchool(year, semester, LocalDate.of(2026, 8, 24), LocalDate.of(2027, 1, 3))
            }
            val guess = if (semester == 1) LocalDate.of(year, 9, 1) else LocalDate.of(year + 1, 3, 1)
            return Term(year, semester, guess.monday().toString(), CalendarSource.ESTIMATE)
        }
    }
}

object Periods {
    private val main = listOf(
        "08:00" to "08:45", "08:50" to "09:35", "09:50" to "10:35", "10:40" to "11:25",
        "13:10" to "13:55", "14:00" to "14:45", "15:00" to "15:45", "15:50" to "16:35",
        "17:30" to "18:15", "18:20" to "19:05"
    )
    /** A user-defined plan replaces both school variants. */
    @Volatile internal var custom: List<ClassTime>? = null
    internal fun school(n: Int) = main[n - 1]
    fun slot(n: Int, delayed: Boolean = false) = custom?.get(n - 1)?.let { it.begin to it.end } ?: when {
        delayed && n == 3 -> "10:00" to "10:45"
        delayed && n == 4 -> "10:50" to "11:35"
        else -> main[n - 1]
    }
}

@Serializable
data class Course(
    val name: String,
    val day: Int,
    val first: Int,
    val last: Int,
    val weeks: List<Int>,
    val room: String = "",
    val teacher: String = "",
    val delayed: Boolean = false
) {
    init {
        require(name.isNotBlank() && name.length <= 160 && teacher.length <= 512 && room.length <= 256)
        require(day in 1..7 && first in 1..10 && last in first..10)
        require(weeks.isNotEmpty() && weeks.all { it in 1..30 } && weeks == weeks.distinct().sorted())
    }

    val begin: LocalTime get() = LocalTime.parse(Periods.slot(first, delayed).first)
    val end: LocalTime get() = LocalTime.parse(Periods.slot(last, delayed).second)
    val sections: String get() = if (first == last) "第 $first 节" else "第 $first–$last 节"
    val time: String get() = "$begin – $end"
    val weekday: String get() = "星期${"一二三四五六日"[day - 1]}"
    val weekText: String get() = buildList {
        var start = weeks.first()
        var last = start
        for (next in weeks.drop(1) + 99) {
            if (next > last + 1) {
                add(if (last == start) "$start" else "$start–$last")
                start = next
            }
            last = next
        }
    }.joinToString("、") + " 周"

    fun overlaps(other: Course) = this != other && day == other.day &&
        begin < other.end && end > other.begin && weeks.any { it in other.weeks }
}

@Serializable
data class Timetable(val term: Term, val courses: List<Course>) {
    init { require(courses.size <= 1000) }
    val weeks: Int get() = maxOf(term.duration, courses.maxOfOrNull { it.weeks.last() } ?: 0)
    internal val names by lazy { courses.map { it.name }.distinct() }
    fun on(day: LocalDate): List<Course> {
        val week = term.week(day)
        return courses.filter { it.day == day.dayOfWeek.value && week in it.weeks }
            .sortedWith(compareBy({ it.begin }, { it.end }, { it.name }))
    }

    /** Weeks that can be opened. Exams may fall before the first or after the last teaching week. */
    fun span(examDays: List<LocalDate> = emptyList()): IntRange {
        val extra = examDays.map(term::week)
        return minOf(1, extra.minOrNull() ?: 1)..maxOf(weeks, extra.maxOrNull() ?: weeks)
    }

    fun weekLabel(week: Int) = when {
        week < 1 -> "开学前"
        week > weeks -> "教学周已结束"
        else -> "第 $week 周"
    }

    fun focus(today: LocalDate, examDays: List<LocalDate> = emptyList()): LocalDate {
        val busy = (courses.flatMap { c -> c.weeks.map { term.date(it, c.day) } } + examDays).groupBy(term::week)
        val current = term.week(today)
        if (busy.isEmpty() || current in busy) return today
        val week = busy.keys.filter { it > current }.minOrNull() ?: busy.keys.max()
        return busy.getValue(week).min()
    }

    fun preservingCalendar(previous: Timetable?): Timetable {
        val old = previous?.term ?: return this
        if (!term.sameAs(old)) return this
        return when {
            old.source == CalendarSource.MANUAL -> copy(term = term.manual(old.monday))
            old.source == CalendarSource.SCHOOL && term.source == CalendarSource.ESTIMATE -> copy(term = old)
            else -> this
        }
    }
}

fun example(today: LocalDate): Timetable {
    val start = today.monday().minusWeeks(5)
    val term = Term(start.year, if (start.monthValue >= 8) 1 else 2, start.toString(), CalendarSource.MANUAL, 18)
    val classes = listOf(
        Triple("高等数学", "主楼 A302", "林老师"),
        Triple("大学英语", "一教 C205", "陈老师"),
        Triple("数据结构", "二教 E401", "赵老师"),
        Triple("线性代数", "主楼 A506", "王老师"),
        Triple("计算机网络", "二教 F302", "李老师"),
        Triple("大学体育", "体育馆", "徐老师"),
        Triple("程序设计", "一教 B310", "张老师"),
        Triple("数字电路", "二教 F407", "周老师")
    )
    val plan = listOf(listOf(0, 1, 2), listOf(3, 4), listOf(1, 5, 6),
        listOf(2, 0, 7), listOf(4, 3), listOf(6), emptyList())
    val courses = plan.flatMapIndexed { day, rows ->
        val group = if (today.dayOfWeek.value == day + 1 && rows.size < 3) listOf(0, 1, 2) else rows
        group.mapIndexed { i, n ->
            val (name, room, teacher) = classes[n]
            Course(name, day + 1, i * 2 + 1, i * 2 + 2, (1..18).toList(), room, teacher,
                room.startsWith("一教") || room.startsWith("二教"))
        }
    }
    return Timetable(term, courses)
}
