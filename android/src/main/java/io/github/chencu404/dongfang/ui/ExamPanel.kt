package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import io.github.chencu404.dongfang.model.*
import java.time.LocalDateTime

private data class Slot(val exam: Exam, val time: ExamSlot = exam.slot)

@Composable
internal fun ExamPanel(all: List<Exam>, now: LocalDateTime, stale: Boolean, table: Timetable? = null) {
    var week by remember(all, table) { mutableStateOf<Int?>(null) }
    val weeks = remember(all, table) {
        if (table == null) emptyList() else all.sittings().map { table.term.week(it.date) }.distinct().sorted()
    }
    if (table != null && weeks.size > 1) {
        Choices(listOf<Int?>(null) + weeks, week, { if (it == null) "全部" else if (it in 1..table.weeks) "第 $it 周" else "第 $it 周（教学周外）" }) { week = it }
    }
    // Exams without a date cannot belong to a week, so they stay visible under every filter.
    val exams = remember(all, week) { if (week == null) all else all.filter { e -> e.slot.date.let { it == null || table!!.term.week(it) == week } } }
    val sorted = remember(exams) {
        exams.map { Slot(it) }.sortedWith(compareBy({ it.time.date }, { it.time.start }, { it.exam.name }))
    }
    val future = sorted.filter { it.time.phase(now) in listOf(ExamPhase.ONGOING, ExamPhase.UPCOMING) }
    val unknown = sorted.filter { it.time.phase(now) == ExamPhase.UNDATED }
    val past = sorted.filter { it.time.phase(now) == ExamPhase.PAST }.reversed()
    var selected by remember(exams) { mutableStateOf<Exam?>(null) }
    var showPast by remember(exams) { mutableStateOf(false) }
    var limit by remember(exams) { mutableIntStateOf(30) }
    val upcoming = if (stale) null else future.firstOrNull()

    if (upcoming != null) {
        val exam = upcoming.exam
        val date = checkNotNull(upcoming.time.date)
        Surface(modifier = Modifier.fillMaxWidth().testTag("nextExam"), shape = CardShape, color = colors.primaryContainer,
            onClick = { selected = exam }) {
            Column(Modifier.padding(19.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.DateRange, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("最近一场", Modifier.weight(1f), fontSize = 14.sp, color = colors.onPrimaryContainer,
                        fontWeight = FontWeight.Medium)
                    Text(upcoming.time.relative(now), Modifier.background(colors.primary, RoundedCornerShape(20.dp))
                        .padding(11.dp, 5.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.onPrimary)
                }
                Text(exam.name, fontWeight = FontWeight.Bold, fontSize = 23.sp, lineHeight = 29.sp)
                val time = upcoming.time
                val pretty = if (time.start != null && time.end != null)
                    "${dateText(date)} 周${weekdayNames[date.dayOfWeek.value - 1]}  ·  ${time.start} – ${time.end}"
                    else exam.rawTime
                Text(pretty, color = colors.onPrimaryContainer, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                HorizontalDivider(color = colors.onPrimaryContainer.copy(alpha = .14f))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Outlined.Place, null, Modifier.size(18.dp), tint = colors.primary)
                    Text(exam.room.ifBlank { "考场待定" }, Modifier.weight(1f), fontSize = 15.sp)
                    if (exam.seat.isNotBlank()) Text("座位 ${exam.seat}", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    val remaining = if (upcoming == null) future else future.drop(1)
    if (remaining.isNotEmpty()) {
        GroupLabel(if (stale) "上次记录" else "后续考试", remaining.size)
        for ((i, row) in remaining.take(limit).withIndex()) ExamRow(row, now, "upcoming$i") { selected = row.exam }
    }
    if (unknown.isNotEmpty()) {
        GroupLabel("时间待核对", unknown.size)
        for ((i, row) in unknown.take(limit).withIndex()) ExamRow(row, now, "unknown$i") { selected = row.exam }
    }
    if (past.isNotEmpty()) {
        val expandable = future.isNotEmpty() || unknown.isNotEmpty()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            GroupLabel("已结束", past.size)
            if (expandable) TextButton({ showPast = !showPast }, Modifier.testTag("togglePast")) {
                Text(if (showPast) "收起" else "展开")
                Icon(if (showPast) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null)
            }
        }
        if (showPast || !expandable) {
            for ((i, row) in past.take(limit).withIndex()) ExamRow(row, now, "past$i") { selected = row.exam }
        }
    }
    if (listOf(remaining.size, unknown.size, past.size).any { it > limit }) {
        TextButton(onClick = { showPast = true; limit += 30 }) { Text("查看更多考试") }
    }

    selected?.let { exam -> ExamDialog(listOf(exam), secure = false) { selected = null } }
}

/** [secure] blocks screenshots when the page behind the dialog is not already protected. */
@Composable
internal fun ExamDialog(exams: List<Exam>, secure: Boolean, close: () -> Unit) {
    val single = exams.singleOrNull()
    AlertDialog(onDismissRequest = close,
        properties = DialogProperties(securePolicy =
            if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit),
        title = { Text(single?.name ?: "当天考试 · ${exams.size} 场") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                exams.forEachIndexed { index, exam ->
                    if (index != 0) HorizontalDivider(color = colors.outlineVariant)
                    if (single == null) Text(exam.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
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
        }, confirmButton = { TextButton(onClick = close) { Text("关闭") } })
}

@Composable
private fun GroupLabel(title: String, count: Int) {
    Text("$title  ·  $count 场", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
}

@Composable
private fun ExamRow(slot: Slot, now: LocalDateTime, tag: String, open: () -> Unit) {
    val item = slot.exam
    val time = slot.time
    Surface(modifier = Modifier.fillMaxWidth().testTag(tag), onClick = open, shape = CardShape, color = colors.surface) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(item.name, Modifier.weight(1f), fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
                if (time.phase(now) == ExamPhase.UPCOMING) Text(time.relative(now), color = colors.primary,
                    fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            Text(item.rawTime.ifBlank { "时间待通知" }, fontSize = 14.sp, lineHeight = 20.sp)
            val info = listOfNotNull(item.room.ifBlank { "考场待定" },
                item.seat.takeIf(String::isNotEmpty)?.let { "座位 $it" }, item.mode.takeIf(String::isNotEmpty))
            Text(info.joinToString("  ·  "), color = colors.onSurfaceVariant, fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
}
