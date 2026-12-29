package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.model.*
import java.time.LocalDate

/** Sessions that share any period, in display order. Used by the screen, the exported image and the widget. */
internal fun List<Lesson>.periodGroups(): List<Triple<Int, Int, List<Lesson>>> {
    val groups = mutableListOf<Triple<Int, Int, List<Lesson>>>()
    for (lesson in sortedWith(compareBy({ it.course.first }, { it.course.last }))) {
        val last = groups.lastOrNull()
        if (last != null && lesson.course.first <= last.second) groups[groups.lastIndex] =
            Triple(last.first, maxOf(last.second, lesson.course.last), last.third + lesson)
        else groups += Triple(lesson.course.first, lesson.course.last, listOf(lesson))
    }
    return groups
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WeekPanel(
    table: Timetable, exams: List<Sitting>, personal: Personal, options: WeekOptions, span: IntRange,
    week: Int, today: LocalDate, choose: (Int) -> Unit, showDay: (LocalDate) -> Unit,
    inspect: (List<Session>) -> Unit, inspectDated: (List<Plan>, LocalDate) -> Unit, shift: ((Session) -> Unit)?
) {
    val first = table.term.date(week, 1)
    val current = table.term.week(today)
    val dates = (0L..6L).map(first::plusDays)
    val agenda = dates.associateWith { table.agenda(it, exams, personal) }
    val shown = dates.filter { options.weekend || it.dayOfWeek.value <= 5 }
    val dated = shown.any { day -> agenda.getValue(day).any { it !is Lesson } }
    Text(table.term.label, color = colors.onSurfaceVariant, fontSize = 13.sp)
    Surface(shape = CardShape, color = colors.surface) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ choose(week - 1) }, enabled = week > span.first) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "上一周")
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(table.weekLabel(week), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text("${dateText(first)} – ${dateText(first.plusDays(6))}",
                        fontSize = 12.sp, color = colors.onSurfaceVariant)
                }
                IconButton({ choose(week + 1) }, enabled = week < span.last) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "下一周")
                }
            }
            Spacer(Modifier.height(9.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                val width = maxOf(maxWidth, (if (options.weekend) 352.dp else 270.dp) * scale)
                val rowHeight = 59.dp * scale
                val datedHeight = 72.dp * scale
                Row(Modifier.horizontalScroll(rememberScrollState()).width(width),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Column(Modifier.width(34.dp * scale), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.height(51.dp * scale), contentAlignment = Alignment.Center) {
                            Text("节次", fontSize = 11.sp, color = colors.onSurfaceVariant)
                        }
                        // Exams and dated activities rarely match class periods, so they show exact times instead.
                        if (dated) Box(Modifier.height(datedHeight), contentAlignment = Alignment.Center) {
                            Text("考试\n活动", fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold,
                                color = colors.primary)
                        }
                        for (i in 1..10) {
                            Column(Modifier.height(rowHeight), verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$i", fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp)
                                Text(Periods.slot(i).first, fontSize = 10.sp, color = colors.onSurfaceVariant,
                                    lineHeight = 14.sp, maxLines = 1)
                                if (i in 3..4 && Periods.custom == null) Text(Periods.slot(i, true).first, fontSize = 10.sp,
                                    lineHeight = 14.sp, maxLines = 1, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                    for (date in shown) {
                        val plans = agenda.getValue(date)
                        Column(Modifier.weight(1f)) {
                            val rule = personal.rules.firstOrNull { it.date == date.toString() }
                            Column(Modifier.fillMaxWidth().height(51.dp * scale).clip(RoundedCornerShape(10.dp))
                                .clickable { showDay(date) }, horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center) {
                                Text(if (rule == null) "周${weekdayNames[date.dayOfWeek.value - 1]}"
                                    else if (rule.source == null) "停课" else "补课", fontSize = 12.sp,
                                    color = if (date == today || rule != null) colors.primary else colors.onSurfaceVariant)
                                Text(date.dayOfMonth.toString(), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                    color = if (date == today) colors.primary else colors.onSurface)
                            }
                            if (dated) DatedCell(plans.filter { it !is Lesson },
                                Modifier.fillMaxWidth().height(datedHeight).testTag("weekExam${date.dayOfWeek.value}")) {
                                inspectDated(it, date)
                            }
                            var next = 1
                            for ((start, last, group) in plans.filterIsInstance<Lesson>().periodGroups()) {
                                for (empty in next until start) EmptyCell(rowHeight, options)
                                val lesson = group.first()
                                val (bg, ink) = lessonTones(lesson, LocalDark.current)
                                val sessions = group.map { Session(it, date) }
                                Column(Modifier.fillMaxWidth().height(rowHeight * (last - start + 1))
                                    .padding(vertical = 1.5.dp).clip(RoundedCornerShape(8.dp))
                                    .background(bg.copy(alpha = bg.alpha * options.opacity / 100f))
                                    .combinedClickable(onLongClickLabel = "调整本次上课",
                                        onLongClick = shift?.let { { it(sessions.first()) } }) { inspect(sessions) }
                                    .testTag("cell${date.dayOfWeek.value}-$start")
                                    .padding(horizontal = 3.dp, vertical = 5.dp)) {
                                    if (group.size > 1) Text("${group.size} 门", color = colors.error,
                                        fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 15.sp)
                                    if (lesson.move != null) Text("调课", color = ink, fontSize = 10.sp, lineHeight = 13.sp)
                                    Text(lesson.title, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                        style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading),
                                        lineHeight = 16.sp, color = ink, maxLines = if (last == start) 2 else 4,
                                        overflow = TextOverflow.Ellipsis)
                                    if (last > start) for (text in listOfNotNull(
                                        lesson.course.room.takeIf { options.room }, lesson.course.teacher.takeIf { options.teacher },
                                        lesson.note.takeIf { options.note })) {
                                        if (text.isNotBlank()) Text(text, Modifier.padding(top = 3.dp), fontSize = 10.sp,
                                            lineHeight = 13.sp, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                next = last + 1
                            }
                            for (empty in next..10) EmptyCell(rowHeight, options)
                        }
                    }
                }
            }
            if (!options.weekend && dates.drop(5).any { agenda.getValue(it).isNotEmpty() }) {
                Text("这个周末有安排，当前设置隐藏了周末。", Modifier.padding(8.dp), color = colors.error, fontSize = 12.sp)
            }
            if (current in span && current != week) {
                TextButton({ choose(current) }, Modifier.align(Alignment.CenterHorizontally)) {
                    Text("回到本周 · ${table.weekLabel(current)}")
                }
            }
        }
    }
    Caption("点日期查看当天，点色块查看详情${if (shift != null) "，长按可调整单次上课" else ""}。" +
        if (Periods.custom == null) "第 3、4 节依次列出主楼与一教、二教上课时间。" else "当前使用自定作息。")
}

@Composable
private fun EmptyCell(height: androidx.compose.ui.unit.Dp, options: WeekOptions) = Box(Modifier.fillMaxWidth()
    .height(height).padding(vertical = 1.5.dp).clip(RoundedCornerShape(8.dp))
    .background(colors.surfaceVariant.copy(alpha = options.opacity / 100f)))

@Composable
private fun DatedCell(items: List<Plan>, modifier: Modifier, inspect: (List<Plan>) -> Unit) {
    val first = items.firstOrNull { it is Sitting } ?: items.firstOrNull() ?: return Spacer(modifier)
    val exam = first is Sitting
    val ink = if (exam) colors.onPrimary else colors.onSecondaryContainer
    Column(modifier.padding(vertical = 1.5.dp).clip(RoundedCornerShape(8.dp))
        .background(if (exam) colors.primary else colors.secondaryContainer)
        .clickable { inspect(items) }.padding(horizontal = 3.dp, vertical = 5.dp)) {
        Text(if (items.size > 1) "${items.size} ${if (items.all { it is Sitting }) "场" else "项"}"
            else first.begin?.toString() ?: "待定",
            fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, color = ink, maxLines = 1)
        Text(first.title, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold,
            style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading),
            color = ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}
