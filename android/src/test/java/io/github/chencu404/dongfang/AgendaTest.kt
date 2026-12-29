package io.github.chencu404.dongfang

import io.github.chencu404.dongfang.model.*
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class AgendaTest {
    // Teaching weeks run from 2026-08-24 to 2027-01-03. Classes here stop after week 16.
    private val term = Term.defaultFor(2026, 1)
    private val monday = term.date(16, 1)
    private val algebra = Course("代数", 1, 1, 2, (1..16).toList(), "主楼 101")
    private val physics = Course("物理", 1, 5, 6, (1..16).toList(), "主楼 102")
    private val table = Timetable(term, listOf(algebra, physics))
    private fun exam(name: String, time: String) = Exam(name, time, "主楼 201", "08")

    @Test fun mergesSameDayExamsAndLeavesUndatedOnesOut() {
        val exams = listOf(
            exam("英语", "$monday 15:50-17:30"), exam("电路", "$monday 10:00-11:00"),
            exam("体育", "另行通知"), exam("化学", "${monday.plusDays(1)} 08:00-09:00")
        ).sittings()
        assertEquals(3, exams.size)
        assertEquals(listOf("代数", "电路", "物理", "英语"), table.agenda(monday, exams).map { it.title })
        assertEquals(listOf("化学"), table.agenda(monday.plusDays(1), exams).map { it.title })
        assertFalse(exams.toString().contains("英语"))
    }

    @Test fun datedExamWithoutTimeLeadsTheDayAndIsNeverMarkedFinished() {
        val items = table.agenda(monday, listOf(exam("英语", "$monday 时间待定")).sittings())
        assertEquals("英语", items.first().title)
        assertNull(items.first().begin)
        assertTrue(items.none { it.clashes(items.first()) })
        assertEquals("代数", items.highlight(monday, monday.atTime(7, 0))?.plan?.title)
        val evening = items.highlight(monday, monday.atTime(20, 0))!!
        assertEquals("英语", evening.plan.title)
        assertFalse(evening.active)
        assertNull(evening.minutes)
    }

    @Test fun detectsClashesFromActualTimesIncludingMissingEnd() {
        val lesson = Lesson(algebra) // 08:00 - 09:35
        fun sitting(time: String) = listOf(exam("英语", "$monday $time")).sittings().single()
        for (time in listOf("08:30-10:30", "07:30-08:10", "08:00", "09:00")) {
            assertTrue(time, sitting(time).clashes(lesson))
            assertTrue(time, lesson.clashes(sitting(time)))
        }
        for (time in listOf("09:35-10:30", "07:00-08:00", "07:30", "09:35")) {
            assertFalse(time, sitting(time).clashes(lesson))
            assertFalse(time, lesson.clashes(sitting(time)))
        }
        assertFalse(lesson.clashes(Lesson(algebra)))
    }

    @Test fun highlightPrefersRunningExamThenNextEntry() {
        val items = table.agenda(monday, listOf(exam("英语", "$monday 08:30-10:30")).sittings())
        fun at(hour: Int, minute: Int) = items.highlight(monday, monday.atTime(hour, minute))
        assertEquals("代数" to 30L, at(7, 30)!!.let { it.plan.title to it.minutes })
        assertEquals("代数" to true, at(8, 10)!!.let { it.plan.title to it.active })
        assertEquals("英语" to 90L, at(9, 0)!!.let { it.plan.title to it.minutes })
        assertEquals("物理" to false, at(10, 30)!!.let { it.plan.title to it.active })
        assertNull(at(20, 0))
        assertEquals("英语", items.highlight(monday, monday.minusDays(1).atTime(12, 0))?.plan?.title)
        assertEquals("代数", table.agenda(monday, emptyList())
            .highlight(monday, monday.minusDays(1).atTime(12, 0))?.plan?.title)
        assertNull(emptyList<Plan>().highlight(monday, monday.atTime(8, 0)))
    }

    @Test fun examWeeksOutsideTeachingWeeksCanBeOpened() {
        val before = LocalDate.of(2026, 8, 20)
        val after = LocalDate.of(2027, 1, 12)
        assertEquals(1..19, table.span())
        assertEquals(0..21, table.span(listOf(before, after)))
        assertEquals("开学前", table.weekLabel(0))
        assertEquals("第 19 周", table.weekLabel(19))
        assertEquals("教学周已结束", table.weekLabel(21))
        val late = listOf(exam("英语", "$after 08:30-10:30")).sittings()
        assertEquals(LocalTime.of(8, 30), table.agenda(after, late).single().begin)
    }

    @Test fun focusStaysOnExamWeekAfterClassesEnd() {
        val today = term.date(18, 2)
        val sameWeek = term.date(18, 5)
        val later = term.date(20, 3)
        assertEquals(term.date(16, 1), table.focus(today))
        assertEquals(today, table.focus(today, listOf(sameWeek)))
        assertEquals(later, table.focus(today, listOf(later)))
        val empty = Timetable(term, emptyList())
        assertEquals(today, empty.focus(today))
        assertEquals(later, empty.focus(today, listOf(later)))
    }

    @Test fun coursesOfOneTimetableGetDifferentColours() {
        val today = LocalDate.of(2026, 10, 20)
        val table = example(today)
        val colours = tints(table.names)
        assertEquals(8, colours.size)
        assertTrue(colours.values.groupingBy { it }.eachCount().values.all { it <= 2 })
        assertEquals(TINTS, colours.values.toSet().size)
        // Neither a personal course nor its removal repaints the others.
        val mine = tints(table.names, listOf("吉他", "健身"))
        assertEquals(colours, mine - listOf("吉他", "健身"))
        val style = Personal(styles = mapOf(table.courses.first().name to Style(color = 4)))
        val day = table.term.date(1, table.courses.first().day)
        assertEquals(4, table.lessons(day, style).first { it.course.name == table.courses.first().name }.color)
        assertEquals(colours[table.courses.first().name], table.lessons(day).first { it.course.name == table.courses.first().name }.color)
    }
}
