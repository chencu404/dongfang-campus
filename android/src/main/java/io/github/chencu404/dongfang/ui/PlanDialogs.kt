package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.chencu404.dongfang.model.*
import java.time.LocalDate
import java.time.LocalTime

internal data class Session(val lesson: Lesson, val date: LocalDate)

/** The forms that can be opened from anywhere. */
internal sealed interface Edit {
    data class Course(val name: String) : Edit
    data class Shift(val session: Session) : Edit
    /** A new entry when [entry] is null. [periods] are already filled in when a free cell was tapped. */
    data class Item(val entry: Entry?, val date: LocalDate, val periods: IntRange? = null) : Edit
    data class Todo(val task: Task, val fresh: Boolean) : Edit
}

/** Details of one class, or of several at the same time. Without [open] nothing can be changed. */
@Composable
internal fun LessonSheet(sessions: List<Session>, close: () -> Unit, open: ((Edit) -> Unit)? = null, undo: (Move) -> Unit = {}) {
    val single = sessions.singleOrNull()
    Sheet(single?.lesson?.title ?: "同一时段有 ${sessions.size} 门课", close) {
        sessions.forEachIndexed { i, session ->
            val lesson = session.lesson
            val c = lesson.course
            if (i != 0) Line(0.dp)
            if (single == null) Heading(lesson.title)
            if (lesson.title != c.name) Caption("教务名称　${c.name}")
            IconLine(Glyphs.Clock, "${dateText(session.date)} ${c.weekday}　${c.time}", c.sections +
                if (Periods.custom == null && c.first <= 4 && c.last >= 3) (if (c.delayed) "，按一教、二教作息" else "，按主楼作息") else "")
            IconLine(Glyphs.Place, c.room.ifBlank { "地点待定" })
            if (lesson.entry == null) IconLine(Glyphs.Mine, c.teacher.ifBlank { "教师待定" })
            IconLine(Glyphs.Week, c.weekText)
            IconLine(Glyphs.Edit, lesson.note)
            lesson.move?.let {
                IconLine(Glyphs.Swap, "本次由 ${dateText(LocalDate.parse(it.from))} 第 ${it.first}–${it.last} 节调来", "其他周次不变")
            }
            if (open != null) Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Deed(Glyphs.Edit, "编辑", Modifier.weight(1f), "editCourse$i") {
                    open(if (lesson.entry == null) Edit.Course(c.name) else Edit.Item(lesson.entry, session.date))
                }
                if (lesson.move != null) Deed(Glyphs.Swap, "撤销调课", Modifier.weight(1f)) { undo(lesson.move) }
                else Deed(Glyphs.Swap, "调整本次", Modifier.weight(1f)) { open(Edit.Shift(session)) }
                Deed(Glyphs.Tasks, "记作业", Modifier.weight(1f)) {
                    // Most homework is due in the next class of the same course.
                    open(Edit.Todo(Task(newId(), "新待办", course = lesson.title, due = session.date.plusDays(7).toString()), true))
                }
            }
        }
    }
}

@Composable
private fun ClashNotice(clashes: List<Clash>) {
    if (clashes.isEmpty()) return Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Glyphs.Check, null, Modifier.size(17.dp), tint = colors.onSurfaceVariant)
        Caption("没有时间冲突")
    }
    val shown = clashes.take(4).joinToString("；") {
        "${dateText(it.date)} ${it.plan.title}（${it.plan.begin}${it.plan.end?.let { end -> "–$end" }.orEmpty()}）"
    }
    Notice("时间冲突 ${clashes.size} 处：$shown${if (clashes.size > 4) " 等" else ""}。仍可保存。", error = true)
}

@Composable
internal fun StyleForm(name: String, style: Style, close: () -> Unit, save: (Style) -> Unit) {
    var alias by remember { mutableStateOf(style.alias) }
    var note by remember { mutableStateOf(style.note) }
    var color by remember { mutableStateOf(style.color) }
    var hidden by remember { mutableStateOf(style.hidden) }
    val value = Style(alias.trim(), note.trim(), color, hidden)
    FormSheet(name, close, { save(value) }, value != style) {
        Caption("修改整门课程，只在本机生效，刷新课表后仍会保留。")
        Field("显示名称（可选）", alias, "alias") { alias = it }
        Field("备注", note, "note", lines = 2, limit = 1000) { note = it }
        Block("颜色") { ColorChoice(color) { color = it } }
        SwitchRow("隐藏这门课程", hidden, "可在“课程调整”中恢复", "hide") { hidden = it }
    }
}

@Composable
internal fun ShiftForm(session: Session, table: Timetable, exams: List<Sitting>, personal: Personal,
                       close: () -> Unit, save: (Move) -> Unit) {
    val c = session.lesson.course
    val size = c.last - c.first + 1
    val id = remember { newId() }
    var date by remember { mutableStateOf(session.date) }
    var first by remember { mutableIntStateOf(c.first) }
    var room by remember { mutableStateOf(c.room) }
    val changed = date != session.date || first != c.first || room.trim() != c.room
    val move = Move(id, c.name, c.first, c.last, session.date.toString(), date.toString(), first, first + size - 1,
        room.trim().takeIf { it != c.room })
    FormSheet("调整本次上课", close, if (changed) ({ save(move) }) else null, changed) {
        Column {
            Text(session.lesson.title, style = type.titleMedium)
            Caption("原定 ${dateText(session.date)} ${c.weekday} ${c.sections}，其他周次不变。")
        }
        DateButton("改到", date, tag = "shiftDate") { date = it }
        Block("节次", "第 ${if (size == 1) "$first" else "$first–${first + size - 1}"} 节") {
            PeriodPicker(first, first + size - 1, size) { n, _ -> first = n }
        }
        Field("地点", room, limit = 256) { room = it }
        if (changed) ClashNotice(remember(move, personal, exams) { table.clashesWith(move, exams, personal) })
    }
}

@Composable
internal fun EntryForm(edit: Edit.Item, table: Timetable, exams: List<Sitting>, personal: Personal,
                       close: () -> Unit, delete: (Entry) -> Unit, save: (Entry) -> Unit) {
    val entry = edit.entry
    val day = edit.date
    val id = remember { entry?.id ?: newId() }
    val course = entry?.course
    val top = minOf(table.weeks, 30)
    var kind by remember { mutableStateOf(entry?.kind ?: EntryKind.COURSE) }
    var name by remember { mutableStateOf(entry?.name.orEmpty()) }
    var place by remember { mutableStateOf(entry?.place.orEmpty()) }
    var note by remember { mutableStateOf(entry?.note.orEmpty()) }
    var color by remember { mutableStateOf(entry?.color) }
    var weekly by remember { mutableStateOf(entry == null || course != null) }
    var weekday by remember { mutableIntStateOf(course?.day ?: day.dayOfWeek.value) }
    var first by remember { mutableIntStateOf(course?.first ?: edit.periods?.first ?: 1) }
    var last by remember { mutableIntStateOf(course?.last ?: edit.periods?.last ?: 2) }
    var weeks by remember { mutableStateOf(course?.weeks?.toSet() ?: (table.term.week(day).coerceIn(1, top)..top).toSet()) }
    var date by remember { mutableStateOf(entry?.date?.let(LocalDate::parse) ?: day) }
    var begin by remember { mutableStateOf(entry?.begin?.let(LocalTime::parse) ?: LocalTime.of(19, 0)) }
    var end by remember { mutableStateOf(entry?.end?.let(LocalTime::parse) ?: LocalTime.of(20, 0)) }
    val value = remember(kind, name, place, note, color, weekly, weekday, first, last, weeks, date, begin, end) {
        runCatching {
            val title = name.trim()
            if (weekly) Entry(id, kind, title, place.trim(), note.trim(), color, term = table.term.studyTerm,
                course = Course(title, weekday, first, last, weeks.sorted(), place.trim()))
            else Entry(id, kind, title, place.trim(), note.trim(), color, date = date.toString(),
                begin = begin.toString(), end = end.toString())
        }.getOrNull()
    }
    FormSheet(if (entry == null) "添加课程或活动" else "编辑${entry.kind.title}", close, value?.let { { save(it) } },
        if (entry == null) (name + place + note).isNotBlank() else value != entry, delete = entry?.let { { delete(it) } }) {
        Segments(EntryKind.entries, kind, { it.title }) { kind = it }
        Field("名称", name, "entryName", focus = entry == null) { name = it }
        Field("地点（可选）", place, limit = 256) { place = it }
        Segments(listOf(true, false), weekly, { if (it) "每周重复" else "只有一天" }) { weekly = it }
        if (weekly) {
            Block("星期") { WeekdayPicker(weekday) { weekday = it } }
            Block("节次", "${if (first == last) "第 $first 节" else "第 $first–$last 节"}，${Periods.slot(first).first} – ${Periods.slot(last).second}") {
                PeriodPicker(first, last) { a, b -> first = a; last = b }
            }
            Block("周次", weeksText(weeks)) { WeeksPicker(weeks, maxOf(top, weeks.maxOrNull() ?: 1)) { weeks = it } }
        } else {
            DateButton("日期", date) { date = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeButton("开始", begin, Modifier.weight(1f)) { begin = it }
                TimeButton("结束", end, Modifier.weight(1f)) { end = it }
            }
            if (begin >= end) Text("结束时间需要晚于开始时间。", color = colors.error, style = type.bodySmall)
        }
        Field("备注（可选）", note, lines = 2, limit = 1000) { note = it }
        Block("颜色") { ColorChoice(color) { color = it } }
        value?.let { ClashNotice(remember(it, personal, exams) { table.clashesWith(it, exams, personal) }) }
    }
}
