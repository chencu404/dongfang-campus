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

internal data class Lesson(val course: Course) : Plan {
    override val title get() = course.name
    override val begin: LocalTime get() = course.begin
    override val end: LocalTime get() = course.end
}

internal data class Sitting(
    val exam: Exam, val date: LocalDate, override val begin: LocalTime?, override val end: LocalTime?
) : Plan {
    override val title get() = exam.name
    override fun toString() = "Sitting(<redacted>)"
}

/** Exams without one definite date stay on the exam page and never reach the timetable. */
internal fun List<Exam>.sittings(): List<Sitting> = mapNotNull { exam ->
    val slot = exam.slot
    slot.date?.let { Sitting(exam, it, slot.start, slot.end) }
}

/** Entries with an unknown time come first, so they are not mistaken for the end of the day. */
internal fun Timetable.agenda(date: LocalDate, exams: List<Sitting>): List<Plan> =
    (exams.filter { it.date == date } + on(date).map(::Lesson))
        .sortedWith(compareBy({ it.begin }, { it.end }, { it.title }))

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
