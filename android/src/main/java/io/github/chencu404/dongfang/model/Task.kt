package io.github.chencu404.dongfang.model

import java.time.LocalDate
import kotlinx.serialization.Serializable

@Serializable internal enum class Repeat(val title: String) { NONE("不重复"), DAILY("每天"), WEEKLY("每周") }
@Serializable internal enum class Priority(val title: String) { LOW("低"), NORMAL("普通"), HIGH("重要") }
@Serializable internal data class Step(val title: String, val done: Boolean = false)
@Serializable internal data class Attachment(val id: String, val name: String, val type: String)

@Serializable
internal data class Task(
    val id: String,
    val title: String,
    val note: String = "",
    val course: String = "",
    val due: String? = null,
    val priority: Priority = Priority.NORMAL,
    val repeat: Repeat = Repeat.NONE,
    val steps: List<Step> = emptyList(),
    val files: List<Attachment> = emptyList(),
    val doneAt: Long? = null
) {
    init {
        require(title.isNotBlank() && title.length <= 200 && note.length <= 4000 && steps.size <= 50)
        due?.let(LocalDate::parse)
        require(repeat == Repeat.NONE || due != null)
    }
    val dueDate: LocalDate? get() = due?.let(LocalDate::parse)
    val done get() = doneAt != null
    fun overdue(today: LocalDate) = !done && dueDate?.let { it < today } == true
    fun postponed(days: Long, today: LocalDate) = copy(due = maxOf(dueDate ?: today, today).plusDays(days).toString())

    fun dueText(today: LocalDate): String {
        val date = dueDate ?: return "无截止日期"
        return when (val days = date.toEpochDay() - today.toEpochDay()) {
            0L -> "今天截止"
            1L -> "明天截止"
            in 2..6 -> "$days 天后截止"
            else -> if (days < 0) "已逾期 ${-days} 天" else "${date.monthValue}月${date.dayOfMonth}日截止"
        }
    }
    override fun toString() = "Task(<redacted>)"
}

/** Completing a repeating task archives this occurrence and creates the next one after today. */
internal fun Personal.complete(id: String, now: Long, today: LocalDate, nextId: () -> String = ::newId): Personal {
    val task = tasks.firstOrNull { it.id == id && !it.done } ?: return this
    val done = with(task.copy(doneAt = now))
    val step = when (task.repeat) { Repeat.NONE -> return done; Repeat.DAILY -> 1L; Repeat.WEEKLY -> 7L }
    var next = checkNotNull(task.dueDate).plusDays(step)
    while (next <= today) next = next.plusDays(step)
    // Attachments stay with the finished occurrence, so deleting one never affects the other.
    return done.with(task.copy(id = nextId(), due = next.toString(), files = emptyList(),
        steps = task.steps.map { it.copy(done = false) }))
}

internal fun Personal.reopen(id: String) =
    tasks.firstOrNull { it.id == id }?.let { with(it.copy(doneAt = null, repeat = Repeat.NONE)) } ?: this

internal fun List<Task>.openTasks(): List<Task> = filter { !it.done }
    .sortedWith(compareBy<Task> { it.due ?: "9999" }.thenByDescending { it.priority }.thenBy { it.title })
