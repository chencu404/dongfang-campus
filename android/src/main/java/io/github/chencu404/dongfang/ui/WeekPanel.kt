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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.model.*
import java.time.LocalDate

@Composable
internal fun WeekPanel(
    table: Timetable,
    exams: List<Sitting>,
    span: IntRange,
    week: Int,
    today: LocalDate,
    choose: (Int) -> Unit,
    showDay: (LocalDate) -> Unit,
    inspect: (List<Course>) -> Unit,
    inspectExams: (List<Exam>) -> Unit
) {
    val first = table.term.date(week, 1)
    val current = table.term.week(today)
    val examsByDay = exams.filter { table.term.week(it.date) == week }
        .sortedWith(compareBy({ it.begin }, { it.end }, { it.title })).groupBy { it.date }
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
                val width = maxOf(maxWidth, 352.dp * scale)
                val rowHeight = 59.dp * scale
                val examHeight = 72.dp * scale
                Row(Modifier.horizontalScroll(rememberScrollState()).width(width),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Column(Modifier.width(34.dp * scale), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.height(51.dp * scale), contentAlignment = Alignment.Center) {
                            Text("节次", fontSize = 11.sp, color = colors.onSurfaceVariant)
                        }
                        // Exams rarely match class periods, so they get their own row with exact times.
                        if (examsByDay.isNotEmpty()) Box(Modifier.height(examHeight),
                            contentAlignment = Alignment.Center) {
                            Text("考试", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                        }
                        for (i in 1..10) {
                            Column(Modifier.height(rowHeight), verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$i", fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp)
                                Text(Periods.slot(i).first, fontSize = 10.sp, color = colors.onSurfaceVariant,
                                    lineHeight = 14.sp, maxLines = 1)
                                if (i in 3..4) Text(Periods.slot(i, true).first, fontSize = 10.sp,
                                    lineHeight = 14.sp, maxLines = 1, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                    for (day in 1..7) {
                        val date = first.plusDays(day - 1L)
                        val courses = table.on(date)
                        Column(Modifier.weight(1f)) {
                            Column(Modifier.fillMaxWidth().height(51.dp * scale).clip(RoundedCornerShape(10.dp))
                                .clickable { showDay(date) }, horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center) {
                                Text("周${weekdayNames[day - 1]}", fontSize = 12.sp,
                                    color = if (date == today) colors.primary else colors.onSurfaceVariant)
                                Text(date.dayOfMonth.toString(), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                    color = if (date == today) colors.primary else colors.onSurface)
                            }
                            if (examsByDay.isNotEmpty()) ExamCell(examsByDay[date].orEmpty(),
                                Modifier.fillMaxWidth().height(examHeight).testTag("weekExam$day"), inspectExams)
                            var next = 1
                            while (next <= 10) {
                                val start = next
                                val group = courses.filter { it.first == start }.toMutableList()
                                var last = group.maxOfOrNull { it.last } ?: start
                                for (course in courses) {
                                    if (course.first > start && course.first <= last) {
                                        group += course
                                        last = maxOf(course.last, last)
                                    }
                                }
                                val modifier = Modifier.fillMaxWidth().height(rowHeight * (last - start + 1))
                                    .padding(vertical = 1.5.dp).clip(RoundedCornerShape(8.dp))
                                if (group.isEmpty()) {
                                    Box(modifier.background(colors.surfaceVariant))
                                } else {
                                    val c = group.first()
                                    val (bg, ink) = courseColors(c)
                                    Column(modifier.background(bg).clickable { inspect(group) }
                                        .padding(horizontal = 3.dp, vertical = 5.dp)) {
                                        if (group.size > 1) Text("${group.size} 门", color = colors.error,
                                            fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 15.sp)
                                        Text(c.name, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                            style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading),
                                            lineHeight = 16.sp, color = ink, maxLines = if (last == start) 2 else 4,
                                            overflow = TextOverflow.Ellipsis)
                                        if (last > start && c.room.isNotBlank()) Text(c.room,
                                            Modifier.padding(top = 4.dp), fontSize = 10.sp, lineHeight = 13.sp,
                                            color = ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                next = last + 1
                            }
                        }
                    }
                }
            }
            if (current in span && current != week) {
                TextButton({ choose(current) }, Modifier.align(Alignment.CenterHorizontally)) {
                    Text("回到本周 · ${table.weekLabel(current)}")
                }
            }
        }
    }
    Text("点日期查看当天，点色块查看课程详情。第 3、4 节依次列出主楼与一教、二教上课时间。",
        color = colors.onSurfaceVariant, fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.Start)
}

@Composable
private fun ExamCell(items: List<Sitting>, modifier: Modifier, inspect: (List<Exam>) -> Unit) {
    val first = items.firstOrNull() ?: return Spacer(modifier)
    Column(modifier.padding(vertical = 1.5.dp).clip(RoundedCornerShape(8.dp)).background(colors.primary)
        .clickable { inspect(items.map { it.exam }) }.padding(horizontal = 3.dp, vertical = 5.dp)) {
        Text(if (items.size > 1) "${items.size} 场" else first.begin?.toString() ?: "待定",
            fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, color = colors.onPrimary, maxLines = 1)
        Text(first.title, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold,
            style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading),
            color = colors.onPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}
