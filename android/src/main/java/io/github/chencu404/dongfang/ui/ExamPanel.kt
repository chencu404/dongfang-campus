package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.chencu404.dongfang.model.*
import java.time.LocalDateTime

private data class Slot(val exam: Exam, val time: ExamSlot = exam.slot) {
    /** The school's own words are kept whenever they say more than a date with two times. */
    val text get() = if (time.date != null && time.start != null && time.end != null)
        "${dateText(time.date)} 周${weekdayNames[time.date.dayOfWeek.value - 1]}　${time.start} – ${time.end}"
        else exam.rawTime.ifBlank { "时间待通知" }
}

@Composable
internal fun ExamPanel(all: List<Exam>, now: LocalDateTime, stale: Boolean, table: Timetable? = null) {
    var week by remember(all, table) { mutableStateOf<Int?>(null) }
    val weeks = remember(all, table) {
        if (table == null) emptyList() else all.sittings().map { table.term.week(it.date) }.distinct().sorted()
    }
    if (table != null && weeks.size > 1) ChoiceStrip(listOf<Int?>(null) + weeks, week, {
        if (it == null) "全部" else if (it in 1..table.weeks) "第 $it 周" else "第 $it 周（教学周外）"
    }) { week = it }
    // Exams without a date cannot belong to a week, so they stay visible under every filter.
    val exams = remember(all, week) {
        if (week == null) all else all.filter { e -> e.slot.date.let { it == null || table!!.term.week(it) == week } }
    }
    val sorted = remember(exams) {
        exams.map { Slot(it) }.sortedWith(compareBy({ it.time.date }, { it.time.start }, { it.exam.name }))
    }
    val future = sorted.filter { it.time.phase(now) in listOf(ExamPhase.ONGOING, ExamPhase.UPCOMING) }
    val unknown = sorted.filter { it.time.phase(now) == ExamPhase.UNDATED }
    val past = sorted.filter { it.time.phase(now) == ExamPhase.PAST }.reversed()
    var selected by remember(exams) { mutableStateOf<Exam?>(null) }
    var showPast by remember(exams) { mutableStateOf(false) }
    var limit by remember(exams) { mutableIntStateOf(30) }
    val next = if (stale) null else future.firstOrNull()
    val remaining = if (next == null) future else future.drop(1)
    // With nothing else to show, the finished exams are the content and need no button.
    val folded = past.isNotEmpty() && (future.isNotEmpty() || unknown.isNotEmpty())

    @Composable
    fun Rows(title: String, items: List<Slot>, tag: String) {
        if (items.isNotEmpty()) Group(title) {
            for ((i, item) in items.take(limit).withIndex()) {
                if (i > 0) Line(76.dp)
                ExamRow(item, now, "$tag$i") { selected = item.exam }
            }
        }
    }
    if (next != null) Ticket(next, now) { selected = next.exam }
    Rows(if (stale) "上次记录的 ${remaining.size} 场" else if (next == null) "接下来的 ${remaining.size} 场" else "之后还有 ${remaining.size} 场", remaining, "upcoming")
    Rows("时间待核对", unknown, "unknown")
    if (folded) Surface(shape = CardShape, color = colors.surface) {
        ListRow("已结束 ${past.size} 场", tag = "togglePast", onClick = { showPast = !showPast }) {
            Icon(if (showPast) Glyphs.Up else Glyphs.Down, if (showPast) "收起" else "展开", Modifier.padding(end = 8.dp).size(18.dp), tint = colors.outline)
        }
    }
    if (showPast || !folded) Rows(if (folded) "" else "已结束", past, "past")
    if (listOf(remaining.size, unknown.size, past.size).any { it > limit }) {
        TextButton({ showPast = true; limit += 30 }) { Text("查看更多考试") }
    }
    selected?.let { exam -> ExamSheet(listOf(exam), secure = false) { selected = null } }
}

/** The next exam as an admission ticket: what and when above the perforation, where to sit below it. */
@Composable
private fun Ticket(slot: Slot, now: LocalDateTime, open: () -> Unit) {
    val exam = slot.exam
    val ink = colors.onPrimary
    val soft = ink.copy(alpha = .86f)
    Surface(open, Modifier.fillMaxWidth().testTag("nextExam").graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
        shape = CardShape, color = colors.primary, contentColor = ink) {
        Column {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 17.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("最近一场", Modifier.weight(1f), style = type.labelLarge, color = soft)
                    Text(slot.time.relative(now), style = type.titleMedium)
                }
                Text(exam.name, style = type.headlineMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(slot.text, style = type.bodyLarge)
            }
            Box(Modifier.fillMaxWidth().height(20.dp).drawBehind {
                val r = 9.dp.toPx()
                val y = size.height / 2
                for (x in listOf(0f, size.width)) drawCircle(Color.Black, r, Offset(x, y), blendMode = BlendMode.Clear)
                drawLine(soft.copy(alpha = .5f), Offset(r + 9.dp.toPx(), y), Offset(size.width - r - 9.dp.toPx(), y), 1.3.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())))
            })
            Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                for ((name, value, part) in listOf(Triple("考场", exam.room.ifBlank { "待定" }, 2f), Triple("座位", exam.seat.ifBlank { "未公布" }, 1f),
                    Triple("方式", exam.mode, 1f))) if (value.isNotBlank()) Column(Modifier.weight(part)) {
                    Text(name, style = type.labelMedium, color = soft)
                    Text(value, Modifier.padding(top = 2.dp), style = type.titleMedium)
                }
            }
        }
    }
}

/** [secure] blocks screenshots when the page behind the sheet is not already protected. */
@Composable
internal fun ExamSheet(exams: List<Exam>, secure: Boolean, close: () -> Unit) {
    val single = exams.singleOrNull()
    Sheet(single?.name ?: "当天有 ${exams.size} 场考试", close, secure, "examDetails") {
        exams.forEachIndexed { index, exam ->
            if (index != 0) Line(0.dp)
            if (single == null) Heading(exam.name)
            DetailLine("考试时间", exam.rawTime.ifBlank { "待教务通知" })
            DetailLine("校区", exam.campus)
            DetailLine("考场", exam.room.ifBlank { "待定" })
            DetailLine("座位号", exam.seat.ifBlank { "未公布" })
            DetailLine("考试方式", exam.mode)
            DetailLine("考试批次", exam.batch)
            DetailLine("课程号", exam.code)
            DetailLine("备注", exam.note)
        }
    }
}

@Composable
private fun ExamRow(slot: Slot, now: LocalDateTime, tag: String, open: () -> Unit) {
    val exam = slot.exam
    val date = slot.time.date
    val phase = slot.time.phase(now)
    val over = phase == ExamPhase.PAST
    Row(Modifier.fillMaxWidth().clickable(onClick = open).testTag(tag).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Column(Modifier.width(50.dp).background(if (over || date == null) colors.surfaceVariant else colors.primaryContainer, ButtonShape)
            .padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val ink = if (over || date == null) colors.onSurfaceVariant else colors.onPrimaryContainer
            Text(if (date == null) "日期" else "${date.monthValue}月", style = type.labelSmall, color = ink)
            Text(if (date == null) "待定" else "${date.dayOfMonth}", style = if (date == null) type.labelLarge else type.titleLarge, color = ink)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(exam.name, Modifier.weight(1f), style = type.titleMedium, color = if (over) colors.onSurfaceVariant else colors.onSurface)
                if (!over && date != null) Text(slot.time.relative(now), Modifier.padding(start = 8.dp), style = type.labelLarge, color = colors.primary)
            }
            Text(if (date != null && slot.time.start != null && slot.time.end != null)
                "周${weekdayNames[date.dayOfWeek.value - 1]}　${slot.time.start} – ${slot.time.end}" else slot.text, style = type.bodyMedium)
            Facts(listOfNotNull(Glyphs.Place to exam.room.ifBlank { "考场待定" }, exam.seatText.ifEmpty { null }?.let { Glyphs.Exams to it },
                exam.mode.ifBlank { null }?.let { Glyphs.Edit to it }), colors.onSurfaceVariant)
        }
    }
}
