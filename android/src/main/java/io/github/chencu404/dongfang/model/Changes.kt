package io.github.chencu404.dongfang.model

import kotlinx.serialization.Serializable

/** One difference between two timetables, limited to the weeks that are actually affected. */
@Serializable
internal data class Change(val before: Course? = null, val after: Course? = null) {
    init { require(before != null || after != null) }
    val name get() = (after ?: before)!!.name
    val timeChanged get() = before != null && after != null &&
        (before.day != after.day || before.sections != after.sections || before.time != after.time ||
            before.weeks != after.weeks)
    val roomChanged get() = before != null && after != null && before.room != after.room
    val teacherChanged get() = before != null && after != null && before.teacher != after.teacher
    val tags: List<String> get() = when {
        before == null -> listOf("新增")
        after == null -> listOf("移除")
        else -> listOfNotNull("改时间".takeIf { timeChanged }, "换教室".takeIf { roomChanged },
            "换教师".takeIf { teacherChanged })
    }
    override fun toString() = "Change(<redacted>)"
}

@Serializable
internal data class ChangeLog(val at: Long, val items: List<Change>, val seen: Boolean = false) {
    override fun toString() = "ChangeLog(<redacted>)"
}

/** A suspiciously small result that waits for the user while the previous timetable stays in use. */
@Serializable
internal data class Pending(val table: Timetable, val at: Long, val declined: Boolean = false) {
    fun sameCourses(other: Timetable) = table.courses.toSet() == other.courses.toSet()
    override fun toString() = "Pending(<redacted>)"
}

private const val MAX_LOGS = 10
private const val MAX_CHANGES = 300

/** Newest first. Older entries are dropped to keep the encrypted snapshot small. */
internal fun List<ChangeLog>.plusLog(at: Long, items: List<Change>, seen: Boolean = false): List<ChangeLog> {
    if (items.isEmpty()) return this
    var total = 0
    return (listOf(ChangeLog(at, items.take(MAX_CHANGES), seen)) + this).take(MAX_LOGS)
        .takeWhile { total += it.items.size; total <= MAX_CHANGES }
}

private val Timetable.hours get() = courses.sumOf { it.weeks.size * (it.last - it.first + 1) }
private val Timetable.names get() = courses.map { it.name }.toSet()

/** True when over a third of class hours, or at least two and a quarter of all courses, disappeared. */
internal fun Timetable.shrunkFrom(old: Timetable): Boolean {
    val lost = old.names.size - names.size
    return hours * 3 < old.hours * 2 || lost >= 2 && lost * 4 >= old.names.size
}

private class Row(val course: Course) {
    val left = course.weeks.toSortedSet()
    fun of(weeks: Collection<Int>) = course.copy(weeks = weeks.sorted())
}

/**
 * Compares week by week: a course that only moves rooms from week 9 is one room change for weeks 9-16,
 * not a removed course and two new ones.
 */
internal fun Timetable.changesFrom(old: Timetable): List<Change> {
    fun rows(table: Timetable) = table.courses.groupBy { it.copy(weeks = listOf(1)) }.map { (_, same) ->
        Row(same.first().copy(weeks = same.flatMap { it.weeks }.distinct().sorted()))
    }.groupBy { it.course.name }
    val before = rows(old)
    val after = rows(this)
    val result = mutableListOf<Change>()
    for (name in before.keys + after.keys) {
        val a = before[name].orEmpty()
        val b = after[name].orEmpty()
        // Exact matches must be consumed first, before looking for a new room in the same period.
        for (exact in listOf(true, false)) for (x in a) for (y in b) {
            val c = x.course
            val d = y.course
            if (c.day != d.day || c.first != d.first || c.last != d.last) continue
            val same = c.copy(weeks = d.weeks) == d
            if (exact != same) continue
            val shared = x.left.intersect(y.left)
            if (shared.isEmpty()) continue
            if (!same) result += Change(x.of(shared), y.of(shared))
            x.left -= shared
            y.left -= shared
        }
        val oldRows = a.filter { it.left.isNotEmpty() }
        val newRows = b.filter { it.left.isNotEmpty() }
        fun score(x: Row, y: Row): Int {
            val c = x.course
            val d = y.course
            return (if (x.left == y.left) 4 else 0) +
                (if (c.day == d.day && c.first == d.first && c.last == d.last) 2 else 0) +
                (if (c.room == d.room) 1 else 0) + (if (c.teacher == d.teacher) 1 else 0)
        }
        val used = mutableSetOf<Row>()
        for ((x, y) in oldRows.flatMap { x -> newRows.map { x to it } }.sortedByDescending { score(it.first, it.second) }) {
            if (x in used || y in used) continue
            used += x
            used += y
            result += Change(x.of(x.left), y.of(y.left))
        }
        oldRows.filter { it !in used }.mapTo(result) { Change(before = it.of(it.left)) }
        newRows.filter { it !in used }.mapTo(result) { Change(after = it.of(it.left)) }
    }
    // Removals matter most, then moved classes, then new ones.
    return result.sortedWith(compareBy({ if (it.after == null) 0 else if (it.before != null) 1 else 2 }, { it.name },
        { (it.after ?: it.before)!!.day }, { (it.after ?: it.before)!!.first }))
}
