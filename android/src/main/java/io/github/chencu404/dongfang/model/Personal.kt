package io.github.chencu404.dongfang.model

import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.serialization.Serializable

internal fun newId(): String = UUID.randomUUID().toString()

@Serializable
internal enum class EntryKind(val title: String) { COURSE("课程"), STUDY("自习"), ACTIVITY("活动") }

/** A personal item: either weekly (term and course are set) or on one date with explicit times. */
@Serializable
internal data class Entry(
    val id: String,
    val kind: EntryKind,
    val name: String,
    val place: String = "",
    val note: String = "",
    val color: Int? = null,
    val term: StudyTerm? = null,
    val course: Course? = null,
    val date: String? = null,
    val begin: String? = null,
    val end: String? = null
) {
    init {
        require(name.isNotBlank() && name.length <= 160 && place.length <= 256 && note.length <= 2000)
        if (course != null) require(term != null && date == null)
        else {
            LocalDate.parse(checkNotNull(date))
            require(LocalTime.parse(checkNotNull(begin)) < LocalTime.parse(checkNotNull(end)))
        }
    }
    override fun toString() = "Entry(<redacted>)"
}

/** Applies to every session of one school course. The downloaded timetable itself is never modified. */
@Serializable
internal data class Style(
    val alias: String = "", val note: String = "", val color: Int? = null, val hidden: Boolean = false
) {
    val blank get() = this == Style()
    override fun toString() = "Style(<redacted>)"
}

/** Moves exactly one session. It only takes effect while the original session still exists. */
@Serializable
internal data class Move(
    val id: String, val name: String, val first: Int, val last: Int, val from: String,
    val to: String, val toFirst: Int, val toLast: Int, val room: String? = null
) {
    init {
        LocalDate.parse(from)
        LocalDate.parse(to)
        require(first in 1..10 && last in first..10 && toFirst in 1..10 && toLast in toFirst..10)
    }
    fun matches(lesson: Lesson) = lesson.course.name == name && lesson.course.first == first &&
        lesson.course.last == last
    override fun toString() = "Move(<redacted>)"
}

/** Classes are cancelled on [date], or replaced by those of [source] when it is set. */
@Serializable
internal data class DayRule(val date: String, val source: String? = null, val label: String = "") {
    init {
        LocalDate.parse(date)
        source?.let(LocalDate::parse)
        require(source != date)
    }
}

@Serializable
internal data class Countdown(val id: String, val title: String, val date: String) {
    init { LocalDate.parse(date); require(title.isNotBlank() && title.length <= 100) }
    override fun toString() = "Countdown(<redacted>)"
}

@Serializable
internal data class Friend(val id: String, val name: String, val table: Timetable) {
    override fun toString() = "Friend(<redacted>)"
}

@Serializable
internal data class Personal(
    val entries: List<Entry> = emptyList(),
    val styles: Map<String, Style> = emptyMap(),
    val moves: List<Move> = emptyList(),
    val rules: List<DayRule> = emptyList(),
    val tasks: List<Task> = emptyList(),
    val countdowns: List<Countdown> = emptyList(),
    val friends: List<Friend> = emptyList()
) {
    val empty get() = this == Personal()

    fun with(entry: Entry) = copy(entries = entries.filterNot { it.id == entry.id } + entry)
    fun with(move: Move) = copy(moves = moves.filterNot {
        it.id == move.id || it.name == move.name && it.from == move.from && it.first == move.first
    } + move)
    fun with(rule: DayRule) = copy(rules = (rules.filterNot { it.date == rule.date } + rule).sortedBy { it.date })
    fun with(name: String, style: Style) = copy(styles = if (style.blank) styles - name else styles + (name to style))
    fun with(task: Task) = copy(tasks = tasks.filterNot { it.id == task.id } + task)

    /** Days that must stay reachable even outside the teaching weeks. */
    fun days(): List<LocalDate> = (entries.mapNotNull { it.date } + moves.map { it.to } +
        rules.filter { it.source != null }.map { it.date }).map(LocalDate::parse)

    override fun toString() = "Personal(<redacted>)"
}

/** Reverts what one edit did to a list. An item that was changed again afterwards stays as it is. */
private fun <T, K> List<T>.back(old: List<T>, new: List<T>, key: (T) -> K): List<T> {
    val was = old.associateBy(key)
    val then = new.associateBy(key)
    val current = associateBy(key)
    fun revert(k: K) = was[k] != then[k] && current[k] == then[k]
    return mapNotNull { if (revert(key(it))) was[key(it)] else it } +
        old.filter { key(it) !in current && revert(key(it)) }
}

/** Takes back the edit that turned [before] into [after], without touching later edits. */
internal fun Personal.undo(before: Personal, after: Personal): Personal = if (this == after) before else Personal(
    entries.back(before.entries, after.entries) { it.id },
    styles.toList().back(before.styles.toList(), after.styles.toList()) { it.first }.toMap(),
    moves.back(before.moves, after.moves) { it.id },
    rules.back(before.rules, after.rules) { it.date }.sortedBy { it.date },
    tasks.back(before.tasks, after.tasks) { it.id },
    countdowns.back(before.countdowns, after.countdowns) { it.id },
    friends.back(before.friends, after.friends) { it.id }
)
