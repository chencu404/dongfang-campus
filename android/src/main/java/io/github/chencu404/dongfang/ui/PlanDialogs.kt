package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.model.*
import java.time.LocalDate
import java.time.LocalTime

internal data class Session(val lesson: Lesson, val date: LocalDate)

/** What a detail dialog can ask the dashboard to open next. */
internal sealed interface Edit {
    data class Course(val name: String) : Edit
    data class Shift(val session: Session) : Edit
    data class Item(val entry: Entry?, val date: LocalDate) : Edit
    data class Homework(val course: String) : Edit
}

@Composable
internal fun LessonDialog(sessions: List<Session>, close: () -> Unit, open: (Edit) -> Unit, undo: (Move) -> Unit) {
    AlertDialog(onDismissRequest = close, title = {
        Text(if (sessions.size > 1) "同一时段 · ${sessions.size} 门课" else "课程详情")
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            sessions.forEachIndexed { i, session ->
                val lesson = session.lesson
                val c = lesson.course
                if (i != 0) HorizontalDivider(color = colors.outlineVariant)
                Text(lesson.title, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                if (lesson.title != c.name) Caption("教务名称　${c.name}")
                Text("${dateText(session.date)} ${c.weekday}  ·  ${c.sections}  ·  ${c.time}")
                Text("上课周次　${c.weekText}")
                Text("上课地点　${c.room.ifBlank { "待定" }}")
                if (lesson.entry == null) Text("授课教师　${c.teacher.ifBlank { "待定" }}")
                if (lesson.note.isNotBlank()) Text("备注　${lesson.note}")
                lesson.move?.let {
                    Caption("本次已从 ${dateText(LocalDate.parse(it.from))} 第 ${it.first}–${it.last} 节调到这里，其他周次不变。")
                }
                if (Periods.custom == null && c.first <= 4 && c.last >= 3) Caption(
                    if (c.delayed) "按一教、二教作息" else "按主楼作息")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton({ open(if (lesson.entry == null) Edit.Course(c.name) else Edit.Item(lesson.entry, session.date)) },
                        Modifier.testTag("editCourse$i"), contentPadding = PaddingValues(4.dp)) { Text("编辑") }
                    if (lesson.move != null) TextButton({ undo(lesson.move) }, contentPadding = PaddingValues(4.dp)) { Text("撤销调课") }
                    else TextButton({ open(Edit.Shift(session)) }, contentPadding = PaddingValues(4.dp)) { Text("调整本次") }
                    TextButton({ open(Edit.Homework(lesson.title)) }, contentPadding = PaddingValues(4.dp)) { Text("记作业") }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("关闭") } })
}

@Composable
private fun ClashNotice(clashes: List<Clash>) {
    if (clashes.isEmpty()) return Caption("没有时间冲突。")
    val shown = clashes.take(4).joinToString("；") {
        "${dateText(it.date)} ${it.plan.title}（${it.plan.begin}${it.plan.end?.let { end -> "–$end" }.orEmpty()}）"
    }
    Text("时间冲突 ${clashes.size} 处：$shown${if (clashes.size > 4) " 等" else ""}。仍可保存。",
        fontSize = 13.sp, lineHeight = 19.sp, color = colors.error)
}

@Composable
internal fun StyleDialog(name: String, style: Style, close: () -> Unit, save: (Style) -> Unit) {
    var alias by remember { mutableStateOf(style.alias) }
    var note by remember { mutableStateOf(style.note) }
    var color by remember { mutableStateOf(style.color) }
    var hidden by remember { mutableStateOf(style.hidden) }
    EditDialog(name, close, { save(Style(alias.trim(), note.trim(), color, hidden)) }) {
        Caption("修改整门课程，只在本机生效，刷新课表后仍会保留。")
        Field("显示名称（可选）", alias, "alias") { alias = it }
        Field("备注", note, "note", lines = 2, limit = 1000) { note = it }
        ColorChoice(color) { color = it }
        SwitchRow("隐藏这门课程", hidden, "可在「个人课程与调整」中恢复", "hide") { hidden = it }
    }
}

@Composable
internal fun ShiftDialog(session: Session, table: Timetable, exams: List<Sitting>, personal: Personal,
                         close: () -> Unit, save: (Move) -> Unit) {
    val c = session.lesson.course
    val size = c.last - c.first
    val id = remember { newId() }
    var date by remember { mutableStateOf(session.date) }
    var first by remember { mutableIntStateOf(c.first) }
    var room by remember { mutableStateOf(c.room) }
    val changed = date != session.date || first != c.first || room.trim() != c.room
    val move = Move(id, c.name, c.first, c.last, session.date.toString(), date.toString(), first, first + size,
        room.trim().takeIf { it != c.room })
    EditDialog("调整本次上课", close, if (changed) ({ save(move) }) else null) {
        Text("${session.lesson.title}　原定 ${dateText(session.date)} ${c.sections}")
        DateButton("改到", date, "shiftDate") { date = it }
        Stepper("开始节次", first, 1..10 - size, { "第 $it 节" }) { first = it }
        Field("地点", room, limit = 256) { room = it }
        if (changed) ClashNotice(remember(move, personal, exams) { table.clashesWith(move, exams, personal) })
        Caption("只影响这一次，其他周次保持不变，可随时撤销。")
    }
}

@Composable
internal fun EntryDialog(entry: Entry?, day: LocalDate, table: Timetable, exams: List<Sitting>, personal: Personal,
                         close: () -> Unit, delete: (Entry) -> Unit, save: (Entry) -> Unit) {
    val id = remember { entry?.id ?: newId() }
    val course = entry?.course
    var kind by remember { mutableStateOf(entry?.kind ?: EntryKind.COURSE) }
    var name by remember { mutableStateOf(entry?.name.orEmpty()) }
    var place by remember { mutableStateOf(entry?.place.orEmpty()) }
    var note by remember { mutableStateOf(entry?.note.orEmpty()) }
    var color by remember { mutableStateOf(entry?.color) }
    var weekly by remember { mutableStateOf(entry == null || course != null) }
    var weekday by remember { mutableIntStateOf(course?.day ?: day.dayOfWeek.value) }
    var first by remember { mutableIntStateOf(course?.first ?: 1) }
    var last by remember { mutableIntStateOf(course?.last ?: 2) }
    val top = minOf(table.weeks, 30)
    var from by remember { mutableIntStateOf(course?.weeks?.first() ?: table.term.week(day).coerceIn(1, top)) }
    var to by remember { mutableIntStateOf(course?.weeks?.last() ?: top) }
    var parity by remember {
        mutableIntStateOf(course?.weeks?.let { w ->
            if (w.size > 1 && w.zipWithNext().all { (a, b) -> b - a == 2 }) (if (w.first() % 2 == 1) 1 else 2) else 0
        } ?: 0)
    }
    var date by remember { mutableStateOf(entry?.date?.let(LocalDate::parse) ?: day) }
    var begin by remember { mutableStateOf(entry?.begin?.let(LocalTime::parse) ?: LocalTime.of(19, 0)) }
    var end by remember { mutableStateOf(entry?.end?.let(LocalTime::parse) ?: LocalTime.of(20, 0)) }
    val weeks = (from..to).filter { parity == 0 || it % 2 == parity % 2 }
    val value = remember(kind, name, place, note, color, weekly, weekday, first, last, weeks, date, begin, end) {
        runCatching {
            val title = name.trim()
            if (weekly) Entry(id, kind, title, place.trim(), note.trim(), color, term = table.term.studyTerm,
                course = Course(title, weekday, first, last, weeks, place.trim()))
            else Entry(id, kind, title, place.trim(), note.trim(), color, date = date.toString(),
                begin = begin.toString(), end = end.toString())
        }.getOrNull()
    }
    EditDialog(if (entry == null) "添加课程或活动" else "编辑${entry.kind.title}", close, value?.let { { save(it) } },
        extra = { if (entry != null) TextButton({ delete(entry) }) { Text("删除", color = colors.error) } }) {
        Choices(EntryKind.entries, kind, { it.title }) { kind = it }
        Field("名称", name, "entryName") { name = it }
        Field("地点", place, limit = 256) { place = it }
        Choices(listOf(true, false), weekly, { if (it) "每周重复" else "指定日期" }) { weekly = it }
        if (weekly) {
            Choices((1..7).toList(), weekday, { "周${weekdayNames[it - 1]}" }) { weekday = it }
            Stepper("开始", first, 1..10, { "第 $it 节" }) { first = it; last = maxOf(last, it) }
            Stepper("结束", last, first..10, { "第 $it 节" }) { last = it }
            Stepper("起始周", from, 1..top, { "第 $it 周" }) { from = it; to = maxOf(to, it) }
            Stepper("结束周", to, from..top, { "第 $it 周" }) { to = it }
            Choices(listOf(0, 1, 2), parity, { listOf("每周", "单周", "双周")[it] }) { parity = it }
            if (weeks.isEmpty()) Text("所选范围内没有符合的周次。", color = colors.error, fontSize = 13.sp)
        } else {
            DateButton("日期", date) { date = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeButton("开始", begin) { begin = it }
                TimeButton("结束", end) { end = it }
            }
            if (begin >= end) Text("结束时间需要晚于开始时间。", color = colors.error, fontSize = 13.sp)
        }
        Field("备注", note, lines = 2, limit = 1000) { note = it }
        ColorChoice(color) { color = it }
        value?.let { ClashNotice(remember(it, personal, exams) { table.clashesWith(it, exams, personal) }) }
    }
}
