package io.github.chencu404.dongfang

import io.github.chencu404.dongfang.model.*
import org.junit.Assert.*
import org.junit.Test

class ChangesTest {
    private val term = Term.defaultFor(2026, 1)
    private fun course(name: String, day: Int = 1, first: Int = 1, weeks: IntRange = 1..16, room: String = "主楼 101",
                       teacher: String = "甲") = Course(name, day, first, first + 1, weeks.toList(), room, teacher)
    private fun table(vararg courses: Course) = Timetable(term, courses.toList())
    private fun diff(old: Timetable, new: Timetable) = new.changesFrom(old)

    @Test fun orderAndSplitWeeksAreNotChanges() {
        val a = course("代数")
        val b = course("物理", day = 2)
        assertTrue(diff(table(a, b), table(b, a)).isEmpty())
        assertTrue(diff(table(a), table(course("代数", weeks = 1..8), course("代数", weeks = 9..16))).isEmpty())
    }

    @Test fun distinguishesRemovalAdditionTimeRoomAndTeacher() {
        val old = table(course("代数"), course("物理", day = 2), course("英语", day = 3), course("体育", day = 4),
            course("化学", day = 5))
        val new = table(course("物理", day = 2, room = "主楼 202"), course("英语", day = 4, first = 3),
            course("体育", day = 4, teacher = "乙"), course("化学", day = 5), course("历史", day = 5, first = 5))
        val result = diff(old, new).associate { it.name to it.tags }
        assertEquals(mapOf("代数" to listOf("移除"), "物理" to listOf("换教室"), "英语" to listOf("改时间"),
            "体育" to listOf("换教师"), "历史" to listOf("新增")), result)
        assertEquals("代数", diff(old, new).first().name)
    }

    @Test fun reportsOnlyAffectedWeeks() {
        val old = table(course("代数"))
        val room = diff(old, table(course("代数", weeks = 1..8), course("代数", weeks = 9..16, room = "二教 E401"))).single()
        assertEquals(listOf("换教室"), room.tags)
        assertEquals("9–16 周", room.after!!.weekText)
        assertEquals("主楼 101", room.before!!.room)

        val rest = course("代数").copy(weeks = (1..16) - 3)
        val moved = diff(old, table(rest, course("代数", day = 2, weeks = 3..3))).single()
        assertEquals(listOf("改时间"), moved.tags)
        assertEquals(listOf(3), moved.before!!.weeks)
        assertEquals(2, moved.after!!.day)

        val cancelled = diff(old, table(course("代数", weeks = 1..12))).single()
        assertEquals(listOf("移除"), cancelled.tags)
        assertEquals("13–16 周", cancelled.before!!.weekText)
    }

    @Test fun onlyLargeReductionsAreSuspicious() {
        val eight = Array(8) { course("课程$it", day = it % 5 + 1, first = it / 5 * 2 + 1) }
        val old = table(*eight)
        assertFalse(table(*eight.copyOf(7).requireNoNulls()).shrunkFrom(old))
        assertTrue(table(*eight.copyOf(6).requireNoNulls()).shrunkFrom(old))
        assertTrue(Timetable(term, eight.map { it.copy(weeks = (1..8).toList()) }).shrunkFrom(old))
        assertFalse(table(*eight, course("新增", day = 5, first = 7)).shrunkFrom(old))
        // Renamed courses keep the same load and are reported as ordinary changes.
        assertFalse(Timetable(term, eight.map { it.copy(name = it.name + "A") }).shrunkFrom(old))
        assertFalse(old.shrunkFrom(Timetable(term, emptyList())))
    }

    @Test fun historyIsBoundedAndHidesCourseNames() {
        val one = listOf(Change(before = course("代数")))
        var logs = emptyList<ChangeLog>()
        repeat(15) { logs = logs.plusLog(it.toLong(), one) }
        assertEquals(10, logs.size)
        assertEquals(14L, logs.first().at)
        assertEquals(logs, logs.plusLog(20, emptyList()))
        assertEquals(1, logs.plusLog(20, List(400) { one.single() }).size)
        assertFalse(logs.toString().contains("代数"))
    }
}
