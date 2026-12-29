package io.github.chencu404.dongfang

import io.github.chencu404.dongfang.data.*
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.ui.weeksText
import java.time.LocalDate
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

internal class MemoryStores : PersonalStores {
    val saved = mutableMapOf<String, Personal>()
    var broken = false
    override fun open(owner: String) = object : Store<Personal> {
        override fun read() = if (broken) error("read") else saved[owner]
        override fun write(value: Personal) { if (broken) error("write"); saved[owner] = value }
        override fun clear() { saved -= owner }
    }
    override fun clearAll() = saved.clear()
}

class PersonalTest {
    private val term = Term.defaultFor(2026, 1)
    private val odd = Course("代数", 1, 1, 2, listOf(1, 3, 5, 7), "主楼 101", "甲")
    private val daily = Course("物理", 2, 3, 4, (1..10).toList(), "主楼 102")
    private val table = Timetable(term, listOf(odd, daily))
    private val monday = term.date(3, 1)
    private val tuesday = monday.plusDays(1)
    private fun move(to: LocalDate, first: Int = 5) =
        Move("m", "代数", 1, 2, monday.toString(), to.toString(), first, first + 1)
    private fun titles(day: LocalDate, personal: Personal) = table.lessons(day, personal).map { it.title }

    @Test fun oneSessionMovesAndOnlyThatWeekChanges() {
        val personal = Personal().with(move(tuesday)).with("代数", Style(note = "带计算器"))
        assertEquals(emptyList<String>(), titles(monday, personal))
        assertEquals(listOf("物理", "代数"), titles(tuesday, personal))
        val moved = table.lessons(tuesday, personal).last()
        assertEquals("13:10 – 14:45", moved.course.time)
        assertEquals("带计算器", moved.note)
        assertEquals(listOf("代数"), titles(term.date(5, 1), personal))
        assertEquals(emptyList<String>(), titles(term.date(4, 1), personal))
        assertEquals(listOf("物理"), titles(term.date(4, 2), personal))
        val undone = personal.copy(moves = emptyList())
        assertEquals(listOf("代数"), titles(monday, undone))
        assertEquals("带计算器", table.lessons(monday, undone).single().note)
    }

    @Test fun moveSurvivesResyncAndVanishesWithItsCourse() {
        val personal = Personal().with(move(tuesday))
        val changedRoom = table.copy(courses = listOf(odd.copy(room = "二教 E401"), daily))
        assertEquals("二教 E401", changedRoom.lessons(tuesday, personal).last().course.room)
        val dropped = table.copy(courses = listOf(daily))
        assertEquals(listOf("物理"), dropped.lessons(tuesday, personal).map { it.title })
        // Moving the same session again replaces the first adjustment.
        assertEquals(1, personal.with(move(monday, 7).copy(id = "n")).moves.size)
    }

    @Test fun holidaysAndMakeupDaysApplyToCoursesOnly() {
        val study = Entry("s", EntryKind.STUDY, "自习", term = term.studyTerm,
            course = Course("自习", 1, 9, 10, (1..10).toList()))
        val off = Personal(entries = listOf(study)).with(DayRule(monday.toString(), label = "放假"))
        assertEquals(listOf("自习"), titles(monday, off))
        val saturday = monday.plusDays(5)
        val makeup = off.with(DayRule(saturday.toString(), monday.toString()))
        assertEquals(listOf("代数"), titles(saturday, makeup))
        assertTrue(saturday in makeup.days())
        // A session moved off the holiday stays visible at its new time.
        assertEquals(listOf("物理", "代数"), titles(tuesday, off.with(move(tuesday))))
    }

    @Test fun hidingAndRenamingKeepSchoolDataIntact() {
        val personal = Personal().with("代数", Style(alias = "线代", hidden = false)).with("物理", Style(hidden = true))
        assertEquals(listOf("线代"), titles(monday, personal))
        assertEquals(emptyList<String>(), titles(tuesday, personal))
        assertEquals(listOf("物理"), titles(tuesday, personal.with("物理", Style())))
        assertEquals(1, table.on(tuesday).size)
    }

    @Test fun reportsClashesBeforeSaving() {
        val exam = listOf(Exam("英语", "$monday 13:30-15:30")).sittings()
        val once = Entry("a", EntryKind.ACTIVITY, "讲座", date = monday.toString(), begin = "09:00", end = "14:00")
        assertEquals(listOf("代数", "英语"), table.clashesWith(once, exam, Personal()).map { it.plan.title })
        assertTrue(table.clashesWith(once.copy(begin = "16:00", end = "17:00"), exam, Personal()).isEmpty())
        val weekly = Entry("b", EntryKind.COURSE, "选修", term = term.studyTerm,
            course = Course("选修", 1, 2, 3, (1..4).toList()))
        assertEquals(listOf(term.date(1, 1), monday), table.clashesWith(weekly, emptyList(), Personal()).map { it.date })
        // Editing an entry does not clash with its own saved version.
        assertEquals(2, table.clashesWith(weekly, emptyList(), Personal().with(weekly)).size)
        assertEquals("物理", table.clashesWith(move(tuesday, 3), emptyList(), Personal()).single().plan.title)
        assertTrue(table.clashesWith(move(tuesday), emptyList(), Personal()).isEmpty())
    }

    @Test fun otherSemestersDoNotShowWeeklyEntries() {
        val weekly = Entry("b", EntryKind.COURSE, "选修", term = StudyTerm(2025, 2),
            course = Course("选修", 1, 7, 8, (1..20).toList()))
        assertEquals(listOf("代数"), titles(monday, Personal(entries = listOf(weekly))))
        assertThrows(IllegalArgumentException::class.java) {
            Entry("c", EntryKind.ACTIVITY, "讲座", date = "2026-10-01", begin = "10:00", end = "09:00")
        }
    }

    @Test fun repeatingTasksCreateTheNextOccurrence() {
        val today = LocalDate.parse("2026-10-20")
        val weekly = Task("t", "周报", due = "2026-10-06", repeat = Repeat.WEEKLY, steps = listOf(Step("初稿", true)))
        val next = Personal(tasks = listOf(weekly)).complete("t", 5, today) { "n" }
        assertEquals(5L, next.tasks.first { it.id == "t" }.doneAt)
        val created = next.tasks.first { it.id == "n" }
        assertEquals("2026-10-27", created.due)
        assertFalse(created.steps.single().done)
        assertEquals(next, next.complete("t", 6, today))
        assertFalse(next.reopen("t").tasks.first { it.id == "t" }.done)
        assertEquals("已逾期 14 天", weekly.dueText(today))
        assertEquals("2026-10-21", weekly.postponed(1, today).due)
        val sorted = listOf(Task("1", "无"), Task("2", "低", due = "2026-10-21", priority = Priority.LOW),
            Task("3", "高", due = "2026-10-21", priority = Priority.HIGH), weekly).openTasks()
        assertEquals(listOf("周报", "高", "低", "无"), sorted.map { it.title })
    }

    @Test fun accountsNeverShareEditsAndUnreadableDataIsNotOverwritten() = runTest(StandardTestDispatcher()) {
        val stores = MemoryStores()
        val repo = PersonalRepository(stores, StandardTestDispatcher(testScheduler))
        assertEquals(Problem.LOCAL, (runCatching { repo.edit { it } }.exceptionOrNull() as CampusException).problem)
        val first = ownerKey("fixture1234")
        val second = ownerKey("fixture5678")
        assertNotEquals(first, second)
        assertFalse(first.contains("1234") && first.contains("fixture"))
        repo.open(first)
        repo.edit { it.with("代数", Style(note = "秘密")) }
        repo.open(second)
        assertTrue(repo.state.value.empty)
        repo.open(first)
        assertEquals("秘密", repo.state.value.styles["代数"]?.note)
        repo.open(null)
        assertTrue(repo.state.value.empty)
        stores.broken = true
        assertTrue(runCatching { repo.open(first) }.isFailure)
        assertTrue(runCatching { repo.edit { Personal() } }.isFailure)
        stores.broken = false
        repo.open(first)
        assertEquals("秘密", repo.state.value.styles["代数"]?.note)
        repo.clearAll()
        assertTrue(stores.saved.isEmpty() && repo.state.value.empty)
    }

    @Test fun undoTakesBackOneEditAndKeepsLaterOnes() {
        val a = Task("a", "甲")
        val b = Task("b", "乙")
        val before = Personal(tasks = listOf(a, b), styles = mapOf("代数" to Style(note = "旧")))
        val deleted = before.copy(tasks = listOf(b))
        assertEquals(before, deleted.undo(before, deleted))
        assertEquals(setOf("a", "b", "c"), deleted.with(Task("c", "丙")).undo(before, deleted).tasks.map { it.id }.toSet())
        // The same item was changed again in the meantime, so the newer text stays.
        val renamed = before.with(a.copy(title = "甲二"))
        val again = renamed.with(a.copy(title = "甲三"))
        assertEquals("甲三", again.undo(before, renamed).tasks.first { it.id == "a" }.title)
        val hidden = before.with("代数", Style(hidden = true))
        assertEquals(Style(note = "旧"), hidden.with("物理", Style(note = "新")).undo(before, hidden).styles["代数"])
        // Ticking off a repeating task also created the next one, and both steps are taken back.
        val daily = Personal(tasks = listOf(Task("d", "打卡", due = "2026-12-30", repeat = Repeat.DAILY)))
        val done = daily.complete("d", 1, LocalDate.of(2026, 12, 30)) { "n" }
        assertEquals(2, done.tasks.size)
        val restored = done.with(b).undo(daily, done).tasks
        assertEquals(setOf("d", "b"), restored.map { it.id }.toSet())
        assertTrue(restored.none { it.done })
    }

    @Test fun weeksReadLikeTheSchoolWritesThem() {
        assertEquals("1–3、5、7–8 周", weeksText(setOf(8, 1, 2, 3, 5, 7)))
        assertEquals("未选择", weeksText(emptySet()))
    }
}
