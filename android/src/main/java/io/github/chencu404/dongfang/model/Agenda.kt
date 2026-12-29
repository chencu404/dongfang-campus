package io.github.chencu404.dongfang.model

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** One entry on a calendar day. Times are null when the school has not published them. */
internal sealed interface Plan {
    val title: String
    val begin: LocalTime?
    val end: LocalTime?

    fun clashes(other: Plan): Boolean {
        if (this == other) return false
        val mine = begin ?: return false
        val theirs = other.begin ?: return false
        // With no published end, only the known starting moment can be compared.
        return mine == theirs ||
            if (mine < theirs) end?.let { it > theirs } == true else other.end?.let { it > mine } == true
    }
}

/** A class session. [entry] is set for personal courses, [move] for a session shown at its new time. */
internal data class Lesson(
    val course: Course, val style: Style? = null, val entry: Entry? = null, val move: Move? = null, val tint: Int = 0
) : Plan {
    override val title get() = style?.alias?.ifBlank { null } ?: course.name
    override val begin: LocalTime get() = course.begin
    override val end: LocalTime get() = course.end
    val note get() = (style?.note ?: entry?.note).orEmpty()
    val color get() = style?.color ?: entry?.color ?: tint
    override fun toString() = "Lesson(<redacted>)"
}

internal data class Sitting(
    val exam: Exam, val date: LocalDate, override val begin: LocalTime?, override val end: LocalTime?
) : Plan {
    override val title get() = exam.name
    override fun toString() = "Sitting(<redacted>)"
}

/** A personal item on one date. */
internal data class Event(val entry: Entry) : Plan {
    override val title get() = entry.name
    override val begin: LocalTime get() = LocalTime.parse(entry.begin)
    override val end: LocalTime get() = LocalTime.parse(entry.end)
    override fun toString() = "Event(<redacted>)"
}

/** Exams without one definite date stay on the exam page and never reach the timetable. */
internal fun List<Exam>.sittings(): List<Sitting> = mapNotNull { exam ->
    val slot = exam.slot
    slot.date?.let { Sitting(exam, it, slot.start, slot.end) }
}

/** Number of course colours. */
internal const val TINTS = 6

/**
 * Colours of all courses by name. Each starts from a colour of its own and moves on when others already use it, so
 * that courses of one timetable look as different as possible. Personal courses never change the colour of others.
 */
internal fun tints(courses: Collection<String>, personal: Collection<String> = emptyList()): Map<String, Int> {
    val used = IntArray(TINTS)
    val out = mutableMapOf<String, Int>()
    for (name in courses.sorted() + personal) if (name !in out) {
        val own = Math.floorMod(name.hashCode(), TINTS)
        out[name] = (0 until TINTS).map { (own + it) % TINTS }.minBy { used[it] }.also { used[it]++ }
    }
    return out
}

/** Sessions before single moves. A day rule affects courses, but not personal study or activities. */
private fun Timetable.scheduled(date: LocalDate, personal: Personal, useRules: Boolean = true): List<Lesson> {
    val rule = if (useRules) personal.rules.firstOrNull { it.date == date.toString() } else null
    val source = if (rule == null) date else rule.source?.let(LocalDate::parse)
    val tints = tints(names, personal.entries.filter { it.course != null && it.term == term.studyTerm }.map { it.name })
    val school = source?.let(::on).orEmpty().map { Lesson(it, personal.styles[it.name], tint = tints.getValue(it.name)) }
        .filter { it.style?.hidden != true }
    val mine = personal.entries.filter { entry ->
        val day = if (entry.kind == EntryKind.COURSE) source else date
        val course = entry.course
        course != null && day != null && entry.term == term.studyTerm &&
            course.day == day.dayOfWeek.value && term.week(day) in course.weeks
    }.map { Lesson(it.course!!, entry = it, tint = tints.getValue(it.name)) }
    return school + mine
}

internal fun Timetable.lessons(date: LocalDate, personal: Personal = Personal()): List<Lesson> {
    val day = date.toString()
    val staying = scheduled(date, personal).filter { lesson ->
        personal.moves.none { it.from == day && it.matches(lesson) }
    }
    val arriving = personal.moves.filter { it.to == day }.mapNotNull { move ->
        val from = LocalDate.parse(move.from)
        // A holiday added after the move must not make the moved session disappear.
        val origin = scheduled(from, personal).firstOrNull(move::matches)
            ?: scheduled(from, personal, useRules = false).firstOrNull(move::matches)
        origin?.copy(move = move, course = origin.course.copy(day = date.dayOfWeek.value, first = move.toFirst,
            last = move.toLast, room = move.room ?: origin.course.room))
    }
    return (staying + arriving).sortedWith(compareBy({ it.begin }, { it.end }, { it.title }))
}

/** Entries with an unknown time come first, so they are not mistaken for the end of the day. */
internal fun Timetable.agenda(
    date: LocalDate, exams: List<Sitting>, personal: Personal = Personal()
): List<Plan> = (exams.filter { it.date == date } + lessons(date, personal) +
    personal.entries.filter { it.date == date.toString() }.map(::Event))
    .sortedWith(compareBy({ it.begin }, { it.end }, { it.title }))

internal data class Clash(val date: LocalDate, val plan: Plan)

/** What a new or edited entry would overlap with, before it is saved. */
internal fun Timetable.clashesWith(entry: Entry, exams: List<Sitting>, personal: Personal): List<Clash> {
    val others = personal.copy(entries = personal.entries.filterNot { it.id == entry.id })
    val only = Personal(entries = listOf(entry), rules = personal.rules)
    val days = entry.course?.let { c -> c.weeks.map { term.date(it, c.day) } } ?: listOf(LocalDate.parse(entry.date))
    return days.flatMap { day ->
        val mine = agenda(day, emptyList(), only).filter { it is Event || it is Lesson && it.entry != null }
        agenda(day, exams, others).filter { other -> mine.any { it.clashes(other) } }.map { Clash(day, it) }
    }
}

internal fun Timetable.clashesWith(move: Move, exams: List<Sitting>, personal: Personal): List<Clash> {
    val day = LocalDate.parse(move.to)
    val plans = agenda(day, exams, personal.with(move))
    val mine = plans.firstOrNull { it is Lesson && it.move?.id == move.id } ?: return emptyList()
    return plans.filter { it.clashes(mine) }.map { Clash(day, it) }
}

internal data class Highlight(val plan: Plan, val active: Boolean, val minutes: Long?)

/** The entry to feature for a day, or null when nothing is planned or everything has finished. */
internal fun List<Plan>.highlight(date: LocalDate, now: LocalDateTime): Highlight? {
    if (date != now.toLocalDate()) {
        return (firstOrNull { it is Sitting } ?: firstOrNull())?.let { Highlight(it, false, null) }
    }
    val time = now.toLocalTime().withSecond(0).withNano(0)
    val running = filter { plan ->
        val begin = plan.begin
        val end = plan.end
        begin != null && end != null && time >= begin && time < end
    }
    (running.firstOrNull { it is Sitting } ?: running.firstOrNull())?.let {
        return Highlight(it, true, Duration.between(time, it.end).toMinutes())
    }
    firstOrNull { plan -> plan.begin?.let { it > time } == true }?.let {
        return Highlight(it, false, Duration.between(time, it.begin).toMinutes())
    }
    // An exam with an incomplete time cannot be called finished before the day is over.
    return firstOrNull { it.end == null }?.let { Highlight(it, false, null) }
}
