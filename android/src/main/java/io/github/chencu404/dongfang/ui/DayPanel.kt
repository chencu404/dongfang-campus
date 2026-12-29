package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.tools.Weather
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

internal val Exam.seatText get() = if (seat.isBlank()) "" else "座位 $seat"
internal val Plan.timeText get() = when {
    begin == null -> "时间待定"
    end == null -> "$begin 开始"
    else -> "$begin – $end"
}

private fun place(plan: Plan, full: Boolean) = when (plan) {
    is Lesson -> listOf(plan.course.room.ifBlank { if (full) "" else "地点待定" }, plan.course.teacher.takeIf { full }.orEmpty())
    is Sitting -> listOf(plan.exam.room.ifBlank { "考场待定" }, plan.exam.seatText)
    is Event -> listOf(plan.entry.place)
}.filter(String::isNotBlank).joinToString(" · ")

/** The home page, assembled from the modules the user kept, in their order. */
@Composable
internal fun DayPanel(
    scene: Scene, table: Timetable, span: IntRange, date: LocalDate, choose: (LocalDate) -> Unit,
    inspect: (Plan, LocalDate) -> Unit, showWeek: (LocalDate) -> Unit, add: (LocalDate) -> Unit,
    open: (Page) -> Unit, finish: (Task) -> Unit, weather: Weather?
) {
    val today = scene.now.toLocalDate()
    val items = remember(table, scene.exams, scene.personal, date) { table.agenda(date, scene.exams, scene.personal) }
    val tomorrow = remember(table, scene.exams, scene.personal, today) {
        table.agenda(today.plusDays(1), scene.exams, scene.personal)
    }
    val tasks = scene.personal.tasks
    // Seat numbers get the same screenshot protection here as on the exam page.
    if (!scene.sample && items.any { it is Sitting }) ProtectReport()
    for (module in scene.settings.modules) when (module) {
        Module.BRIEF -> {
            val lines = remember(items, tasks, scene.exams, today, date) {
                if (date == today) briefing(scene.now, items, scene.exams, tasks) else emptyList()
            }
            if (lines.isNotEmpty()) Panel {
                Text("每日简报", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                for (line in lines) Text(line, Modifier.padding(top = 4.dp), fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
        Module.HERO -> Hero(items, date, scene.now, table.courses.isNotEmpty() || scene.exams.isNotEmpty()) {
            showWeek(table.focus(date, scene.exams.map { it.date } + scene.personal.days()))
        }
        Module.CALENDAR -> DayStrip(scene, table, span, date, choose)
        Module.AGENDA -> Agenda(scene, table, items, date, choose, inspect, showWeek, add)
        Module.TOMORROW -> if (date == today) Panel(Modifier.testTag("tomorrow")) {
            Text("明日概览", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            if (tomorrow.isEmpty()) Caption("明天没有安排。", Modifier.padding(top = 6.dp))
            for (plan in tomorrow.take(5)) Text("${plan.begin ?: "待定"}　${if (plan is Sitting) "考试 · " else ""}${plan.title}" +
                place(plan, false).let { if (it.isBlank() || plan is Sitting) "" else " · $it" },
                Modifier.padding(top = 6.dp), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (tomorrow.size > 5) Caption("另有 ${tomorrow.size - 5} 项")
        }
        Module.TASKS -> {
            val openTasks = tasks.openTasks()
            if (openTasks.isNotEmpty()) Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("近期待办", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    TextButton({ open(Page.TASKS) }) { Text("全部 ${openTasks.size} 项") }
                }
                for (task in openTasks.take(3)) TaskRow(task, today, { finish(task) }) { open(Page.TASKS) }
            }
        }
        Module.COUNTDOWN -> {
            val next = upcoming(today, scene.personal, scene.exams, table).take(3)
            if (next.isNotEmpty()) Panel(Modifier.clickable { open(Page.CALENDAR) }) {
                Text("倒计时", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                for (item in next) Row(Modifier.padding(top = 7.dp)) {
                    Text(item.title, Modifier.weight(1f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(daysText(today, item.date), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.primary)
                }
            }
        }
        Module.WEATHER -> WeatherCard(weather, table.agenda(today, scene.exams, scene.personal).firstOrNull()?.begin)
        Module.PET -> PetCard(items.highlight(date, scene.now), tasks.count { it.overdue(today) }, scene.settings.motion)
    }
}

@Composable
private fun Hero(items: List<Plan>, date: LocalDate, now: LocalDateTime, anything: Boolean, showBusy: () -> Unit) {
    val today = now.toLocalDate()
    val highlight = items.highlight(date, now)
    val upcoming = highlight?.plan
    val active = highlight?.active == true
    val gap = highlight?.minutes
    val title = when (upcoming) {
        null -> dateText(date)
        is Lesson -> if (date != today) "当天首课" else if (active) "正在上课" else "下一节课"
        is Sitting -> if (date != today) "当天考试" else if (active) "正在考试" else "今日考试"
        is Event -> if (date != today) "当天安排" else if (active) "正在进行" else "下一项安排"
    }
    val finish = if (upcoming is Lesson) "下课" else "结束"
    Surface(shape = CardShape, color = if (LocalDark.current) Color(0xff452e25) else Color(0xffffe5c6)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 156.dp)) {
            CampusScene(Modifier.align(Alignment.BottomEnd).fillMaxWidth(.58f).height(131.dp))
            Column(Modifier.padding(horizontal = 19.dp, vertical = 20.dp).fillMaxWidth(.65f),
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(title + if (gap != null && gap <= 120) "  ·  $gap 分钟后${if (active) finish else "开始"}" else "",
                    fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onPrimaryContainer)
                Text(upcoming?.title ?: if (items.isEmpty()) "当天没有安排" else "当天安排已结束",
                    fontSize = 23.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                if (upcoming != null) {
                    Text(upcoming.timeText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    val begin = upcoming.begin
                    val end = upcoming.end
                    if (active && begin != null && end != null) {
                        val total = Duration.between(begin, end).toMinutes().coerceAtLeast(1)
                        val done = Duration.between(begin, now.toLocalTime()).toMinutes()
                        LinearProgressIndicator({ (done.toFloat() / total).coerceIn(0f, 1f) },
                            Modifier.fillMaxWidth().semantics { contentDescription = "已进行 $done 分钟，共 $total 分钟" })
                    }
                    Text(place(upcoming, false), fontSize = 13.sp, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, color = colors.onPrimaryContainer)
                } else if (anything) {
                    TextButton(onClick = showBusy, contentPadding = PaddingValues(0.dp)) { Text("查看有安排的周") }
                }
            }
        }
    }
}

@Composable
private fun DayStrip(scene: Scene, table: Timetable, span: IntRange, date: LocalDate, choose: (LocalDate) -> Unit) {
    val week = table.term.week(date)
    val today = scene.now.toLocalDate()
    val m = date.monday()
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton({ choose(date.minusWeeks(1)) }, enabled = week > span.first) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "上一周")
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(table.weekLabel(week), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text("${dateText(m)} – ${dateText(m.plusDays(6))}", fontSize = 12.sp, color = colors.onSurfaceVariant)
            }
            IconButton({ choose(date.plusWeeks(1)) }, enabled = week < span.last) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "下一周")
            }
        }
        Spacer(Modifier.height(9.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 0..6) {
                val day = m.plusDays(i.toLong())
                val chosen = day == date
                val plans = remember(table, scene.exams, scene.personal, day) { table.agenda(day, scene.exams, scene.personal) }
                Column(Modifier.weight(1f).clip(RoundedCornerShape(15.dp))
                    .background(if (chosen) colors.primary else Color.Transparent)
                    .clickable { choose(day) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(weekdayNames[i].toString(), color = if (chosen) colors.onPrimary else colors.onSurfaceVariant,
                        fontSize = 12.sp)
                    Text(day.dayOfMonth.toString(), fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                        color = when { chosen -> colors.onPrimary; day == today -> colors.primary; else -> colors.onSurface })
                    Spacer(Modifier.height(3.dp))
                    // A wide bar marks an exam day, a dot marks a day with other plans only.
                    val examDay = plans.any { it is Sitting }
                    Box(Modifier.size(if (examDay) 16.dp else 4.dp, 4.dp).background(when {
                        plans.isEmpty() -> Color.Transparent
                        chosen -> colors.onPrimary
                        else -> colors.primary
                    }, CircleShape).then(if (examDay) Modifier.semantics { contentDescription = "有考试" } else Modifier))
                }
            }
        }
    }
}

@Composable
private fun Agenda(scene: Scene, table: Timetable, items: List<Plan>, date: LocalDate, choose: (LocalDate) -> Unit,
                   inspect: (Plan, LocalDate) -> Unit, showWeek: (LocalDate) -> Unit, add: (LocalDate) -> Unit) {
    val today = scene.now.toLocalDate()
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (date == today) "今日安排" else dateText(date) + "安排",
                fontWeight = FontWeight.Bold, fontSize = 18.sp)
            if (date == today) TextButton(onClick = { showWeek(date) }, modifier = Modifier.testTag("openWeek")) {
                Text("查看周课表")
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp))
            } else TextButton(onClick = { choose(today) }) { Text("回到今天") }
        }
        scene.personal.rules.firstOrNull { it.date == date.toString() }?.let {
            Caption((if (it.source == null) "当天已设为停课" else "当天按 ${dateText(LocalDate.parse(it.source))} 的课表补课") +
                it.label.let { label -> if (label.isBlank()) "" else "（$label）" })
        }
        if (items.isEmpty()) Text(if (table.courses.isEmpty() && scene.exams.isEmpty()) "这个学期暂无课程，请核对教务系统。"
            else "这一天没有安排。", Modifier.padding(vertical = 12.dp), color = colors.onSurfaceVariant)
        items.forEachIndexed { index, plan ->
            val overlap = items.any { it.clashes(plan) }
            val palette = when (plan) {
                is Lesson -> lessonTones(plan, LocalDark.current)
                is Sitting -> colors.primaryContainer to colors.primary
                is Event -> plan.entry.color?.let { tones(it, LocalDark.current) }
                    ?: (colors.secondaryContainer to colors.onSecondaryContainer)
            }
            if (index != 0) HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().testTag("plan$index").clickable { inspect(plan, date) }.padding(vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column {
                    Text(plan.begin?.toString() ?: "待定", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    plan.end?.let { Text(it.toString(), fontSize = 13.sp, color = colors.onSurfaceVariant) }
                }
                Box(Modifier.size(4.dp, 40.dp).background(palette.second, CircleShape))
                Column(Modifier.weight(1f)) {
                    Text(plan.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    place(plan, true).let { if (it.isNotEmpty()) Text(it, color = colors.onSurfaceVariant, fontSize = 12.sp) }
                    val note = when (plan) { is Lesson -> plan.note; is Event -> plan.entry.note; is Sitting -> "" }
                    if (note.isNotBlank()) Text(note, color = colors.onSurfaceVariant, fontSize = 12.sp, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    if (overlap && plan !is Lesson) Text("与其他安排时间冲突", color = colors.error, fontSize = 12.sp)
                }
                Text(when (plan) {
                    is Lesson -> if (overlap) "冲突" else if (plan.move != null) "调课" else plan.course.sections.removePrefix("第 ")
                    is Sitting -> "考试"
                    is Event -> plan.entry.kind.title
                }, Modifier.background(palette.first, RoundedCornerShape(9.dp)).padding(7.dp, 5.dp),
                    fontSize = 12.sp, color = if (overlap && plan is Lesson) colors.error else palette.second)
            }
        }
        TextButton({ add(date) }, Modifier.testTag("addEntry")) { Text("＋ 添加课程或活动") }
    }
}
