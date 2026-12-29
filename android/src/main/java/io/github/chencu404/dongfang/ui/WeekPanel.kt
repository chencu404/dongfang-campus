package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.model.*
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.flow.drop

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

/** What the cells of a week can do. Without [add] and [shift] the week is read-only. */
internal class WeekActions(
    val inspect: (List<Session>) -> Unit, val showDay: (LocalDate) -> Unit = {},
    val inspectDated: (List<Plan>, LocalDate) -> Unit = { _, _ -> },
    val add: ((LocalDate, IntRange) -> Unit)? = null, val shift: ((Session) -> Unit)? = null
)

@Composable
internal fun WeekTab(
    scene: Scene, span: IntRange, week: Int, choose: (Int) -> Unit, showDay: (LocalDate) -> Unit,
    inspect: (List<Session>) -> Unit, inspectDated: (List<Plan>, LocalDate) -> Unit, nav: Nav,
    stale: Boolean, refresh: () -> Unit, banner: @Composable () -> Unit
) {
    val table = scene.table
    var picking by remember { mutableStateOf(false) }
    // The title follows the finger, while the chosen week only changes once the page has settled.
    var shown by remember(week) { mutableIntStateOf(week) }
    Column(Modifier.fillMaxSize().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (table == null) {
            TitleBar("课表")
            Column(Modifier.widthIn(max = PageWidth).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { banner() }
            PullBox(scene.account.busy, refresh, Modifier.weight(1f)) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { NoTable(scene, refresh) }
            }
            return@Column
        }
        val current = table.term.week(scene.today)
        val first = table.term.date(shown, 1)
        TitleBar(table.weekLabel(shown), detail = "${dateText(first)} – ${dateText(first.plusDays(6))}",
            onTitle = { picking = true }, tag = "weekTitle") {
            if (shown != current && current in span) TextButton({ choose(current) }, Modifier.testTag("thisWeek")) { Text("回本周") }
            IconButton({ nav.open(Page.SEARCH) }, Modifier.testTag("search")) { Icon(Glyphs.Search, "搜索") }
            IconButton({ nav.edit(Edit.Item(null, if (shown == current) scene.today else first)) }, Modifier.testTag("addWeek")) {
                Icon(Glyphs.Add, "添加课程或活动")
            }
        }
        Column(Modifier.widthIn(max = PageWidth).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            banner()
            if (stale) Caption("考试安排为上次同步的记录，可能已有变动，请以教务通知为准。")
        }
        PullBox(scene.account.busy && !scene.sample, refresh, Modifier.weight(1f)) {
            WeekPager(table, scene.exams, scene.personal, scene.settings.week, span, week, scene.now, choose, { shown = it },
                WeekActions(inspect, showDay, inspectDated, { day, periods -> nav.edit(Edit.Item(null, day, periods)) }) {
                    if (it.lesson.move == null) nav.edit(Edit.Shift(it)) else inspect(listOf(it))
                })
        }
        if (picking) WeekSheet(scene, table, span, shown, current, nav, { picking = false }) { choose(it); picking = false }
    }
}

/** One page per week. [follow] is told which week is mostly visible, [choose] where the swipe ended. */
@Composable
internal fun WeekPager(
    table: Timetable, exams: List<Sitting>, personal: Personal, options: WeekOptions, span: IntRange, week: Int,
    now: LocalDateTime, choose: (Int) -> Unit, follow: (Int) -> Unit, actions: WeekActions
) = key(table.term, span.first) {
    val pager = rememberPagerState(week - span.first) { span.count() }
    val chosen by rememberUpdatedState(week)
    val pick by rememberUpdatedState(choose)
    val tell by rememberUpdatedState(follow)
    val motion = LocalMotion.current
    LaunchedEffect(week) {
        val page = week - span.first
        if (page != pager.settledPage) { if (motion) pager.animateScrollToPage(page) else pager.scrollToPage(page) }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { if (span.first + it != chosen) pick(span.first + it) }
    }
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.drop(1).collect { tell(span.first + it) } }
    // On a small screen every week opens at the height where the last one was left.
    val height = remember { intArrayOf(0) }
    HorizontalPager(pager, Modifier.fillMaxSize().testTag("weekPager")) { page ->
        val scroll = remember { ScrollState(height[0]) }
        LaunchedEffect(scroll) { snapshotFlow { scroll.value }.collect { if (pager.currentPage == page) height[0] = it } }
        WeekGrid(table, exams, personal, options, span.first + page, now, scroll, actions)
    }
}

/** Where a time lies on the period axis, counted in rows. Null before the first class and after the last. */
private fun row(time: LocalTime): Float? {
    for (n in 1..10) {
        val (begin, end) = Periods.slot(n).let { LocalTime.parse(it.first) to LocalTime.parse(it.second) }
        if (time < begin) return if (n == 1) null else n - 1f
        if (time < end) return n - 1 + Duration.between(begin, time).toMinutes().toFloat() / Duration.between(begin, end).toMinutes()
    }
    return null
}

@Composable
private fun WeekGrid(table: Timetable, exams: List<Sitting>, personal: Personal, options: WeekOptions, week: Int,
                     now: LocalDateTime, scroll: ScrollState, actions: WeekActions) {
    val system = LocalDensity.current
    // Seven narrow columns cannot take the largest system fonts. The details open in full size.
    CompositionLocalProvider(LocalDensity provides Density(system.density, system.fontScale.coerceAtMost(1.3f))) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val today = now.toLocalDate()
        val dates = (1..7).map { table.term.date(week, it) }
        val agenda = remember(table, exams, personal, week) { dates.associateWith { table.agenda(it, exams, personal) } }
        val days = dates.filter { options.weekend || it.dayOfWeek.value <= 5 }
        val dated = days.any { day -> agenda.getValue(day).any { it !is Lesson } }
        val side = 36.dp * scale
        var ghost by remember { mutableStateOf<Pair<LocalDate, IntRange>?>(null) }
        Column(Modifier.fillMaxSize().padding(start = 2.dp, end = 6.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                Box(Modifier.width(side).height(48.dp * scale), contentAlignment = Alignment.Center) {
                    Text("${days.first().monthValue}月", style = type.labelSmall, color = colors.onSurfaceVariant)
                }
                for (day in days) DayHead(day, day == today, personal.rules.firstOrNull { it.date == day.toString() },
                    Modifier.weight(1f).height(48.dp * scale)) { actions.showDay(day) }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val extra = if (dated) 66.dp * scale else 0.dp
                // All ten periods fit on one screen, unless they would become too low to read.
                val height = maxOf((maxHeight - extra - 6.dp) / 10, 50.dp * scale)
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    // Exams and dated activities rarely match class periods, so they show exact times instead.
                    if (dated) Row(Modifier.fillMaxWidth().height(extra).padding(bottom = 4.dp)) {
                        Box(Modifier.width(side).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            Text("考试\n活动", style = type.labelSmall, textAlign = TextAlign.Center, color = colors.primary)
                        }
                        for (day in days) DatedCell(agenda.getValue(day).filter { it !is Lesson },
                            Modifier.weight(1f).fillMaxHeight().testTag("weekExam${day.dayOfWeek.value}")) { actions.inspectDated(it, day) }
                    }
                    val at = if (today in days) row(now.toLocalTime()) else null
                    val thin = colors.outlineVariant
                    val strong = colors.outline.copy(alpha = .55f)
                    Row(Modifier.fillMaxWidth().height(height * 10).drawBehind {
                        for (n in 1..9) {
                            val y = height.toPx() * n
                            // Lunch and supper separate the day into three parts.
                            drawLine(if (n == 4 || n == 8) strong else thin, Offset(side.toPx(), y), Offset(size.width, y), 1f.coerceAtLeast(.7.dp.toPx()))
                        }
                    }) {
                        Column(Modifier.width(side)) {
                            for (n in 1..10) PeriodHead(n, at != null && at.toInt() + 1 == n && at % 1 > 0, Modifier.fillMaxWidth().height(height))
                        }
                        for (day in days) DayColumn(day, agenda.getValue(day).filterIsInstance<Lesson>(), options, height,
                            at.takeIf { day == today }, day == today, ghost?.takeIf { it.first == day }?.second, { ghost = day to it }, actions,
                            Modifier.weight(1f).fillMaxHeight())
                    }
                    if (!options.weekend && dates.drop(5).any { agenda.getValue(it).isNotEmpty() }) Text(
                        "这个周末有安排，当前设置隐藏了周末。", Modifier.padding(10.dp), color = colors.error, style = type.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun DayHead(day: LocalDate, today: Boolean, rule: DayRule?, modifier: Modifier, open: () -> Unit) {
    Column(modifier.clip(CellShape).clickable(onClickLabel = "查看当天", onClick = open), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Text(if (rule == null) "周${weekdayNames[day.dayOfWeek.value - 1]}" else if (rule.source == null) "停课" else "补课", style = type.labelSmall,
            color = when { rule != null -> colors.primary; today -> colors.tertiary; else -> colors.onSurfaceVariant })
        Box(Modifier.padding(top = 1.dp).background(if (today) colors.tertiary else Color.Transparent, CircleShape)
            .padding(horizontal = 7.dp, vertical = 1.dp)) {
            Text("${day.dayOfMonth}", style = type.titleSmall, color = if (today) colors.onTertiary else colors.onBackground)
        }
    }
}

@Composable
private fun PeriodHead(n: Int, now: Boolean, modifier: Modifier) {
    val ink = if (now) colors.tertiary else colors.onBackground
    Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$n", style = type.titleSmall, color = ink)
        val (begin, end) = Periods.slot(n)
        for (time in listOf(begin, end)) Text(time, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1,
            color = if (now) colors.tertiary else colors.onSurfaceVariant)
    }
}

@Composable
private fun DayColumn(day: LocalDate, lessons: List<Lesson>, options: WeekOptions, height: Dp, now: Float?, today: Boolean,
                      ghost: IntRange?, place: (IntRange) -> Unit, actions: WeekActions, modifier: Modifier) {
    val groups = remember(lessons) { lessons.periodGroups() }
    val busy = groups.flatMap { it.first..it.second }.toSet()
    val tap = rememberUpdatedState { n: Int ->
        // Classes come in pairs of periods, so a free pair is offered as a whole.
        val first = n - (n + 1) % 2
        if (n !in busy) place(if (first in busy || first + 1 in busy) n..n else first..first + 1)
    }
    val running = now?.let { at -> groups.firstOrNull { at > it.first - 1 && at < it.second } }
    Box(modifier.background(if (today) colors.tertiaryContainer.copy(alpha = .38f) else Color.Transparent)
        .then(if (actions.add == null) Modifier else Modifier.pointerInput(height) {
            detectTapGestures { tap.value((it.y / height.toPx()).toInt().coerceIn(0, 9) + 1) }
        })) {
        if (ghost != null && actions.add != null && ghost.none { it in busy }) Box(Modifier.offset(y = height * (ghost.first - 1))
            .fillMaxWidth().height(height * ghost.count()).padding(2.dp).clip(CellShape).background(colors.primaryContainer)
            .clickable(role = Role.Button) { actions.add.invoke(day, ghost) }.testTag("ghost").dashed(colors.primary, 9.dp),
            contentAlignment = Alignment.Center) { Icon(Glyphs.Add, "在这里添加课程或活动", tint = colors.primary) }
        for ((first, last, group) in groups) LessonBlock(day, first, last, group, options, actions,
            if (now != null && first == running?.first) (now - first + 1) / (last - first + 1) else 0f, Modifier.offset(y = height * (first - 1)).fillMaxWidth().height(height * (last - first + 1)))
        // A line across a running class would strike out its name. That class fills up from the top instead.
        if (now != null && running == null) Row(Modifier.offset(y = height * now - 3.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).background(colors.tertiary, CircleShape))
            Box(Modifier.weight(1f).height(1.6.dp).background(colors.tertiary))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LessonBlock(day: LocalDate, first: Int, last: Int, group: List<Lesson>, options: WeekOptions,
                        actions: WeekActions, done: Float, modifier: Modifier) {
    val lesson = group.first()
    val course = lesson.course
    val (tone, ink) = lessonTones(lesson, LocalDark.current)
    val back = tone.compositeOver(colors.surface).copy(alpha = options.opacity / 100f)
    val sessions = group.map { Session(it, day) }
    val spoken = group.joinToString("；") { "${it.title}，${it.course.weekday}${it.course.sections.replace(" ", "")}，${it.course.room.ifBlank { "地点待定" }}" }
    Column(modifier.padding(1.5.dp).clip(CellShape).background(back)
        .drawBehind { if (done > 0) drawRect(ink.copy(alpha = .16f), size = Size(size.width, size.height * done)) }
        .combinedClickable(onClickLabel = "查看详情", onLongClickLabel = "调整本次上课",
            onLongClick = actions.shift?.let { { it(sessions.first()) } }) { actions.inspect(sessions) }
        .testTag("cell${day.dayOfWeek.value}-$first").semantics { contentDescription = spoken }
        .padding(horizontal = 3.dp, vertical = 4.dp)) {
        if (group.size > 1) Text("${group.size} 门", color = colors.error, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 14.sp)
        if (lesson.move != null) Text("调课", color = ink, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
        // Two buildings start the third and fourth period ten minutes later than the column on the left says.
        val begin = "${course.begin}"
        if (begin != Periods.slot(course.first).first) Text("$begin 起", color = ink, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1)
        Text(lesson.title, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, color = ink,
            style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading), maxLines = if (last == first) 2 else 4, overflow = TextOverflow.Ellipsis)
        if (last > first) for (text in listOfNotNull(course.room.takeIf { options.room }, course.teacher.takeIf { options.teacher },
            lesson.note.takeIf { options.note })) {
            if (text.isNotBlank()) Text(text, Modifier.padding(top = 2.dp), fontSize = 10.sp, lineHeight = 13.sp, color = ink,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DatedCell(items: List<Plan>, modifier: Modifier, inspect: (List<Plan>) -> Unit) {
    val first = items.firstOrNull { it is Sitting } ?: items.firstOrNull() ?: return Spacer(modifier)
    val (back, ink) = planTones(first)
    Column(modifier.padding(1.5.dp).clip(CellShape).background(back.compositeOver(colors.surface))
        .clickable(onClickLabel = "查看详情") { inspect(items) }.padding(horizontal = 3.dp, vertical = 4.dp)) {
        Text(if (items.size > 1) "${items.size} ${if (items.all { it is Sitting }) "场" else "项"}" else "${first.begin ?: "待定"}",
            fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium, color = ink, maxLines = 1)
        Text(first.title, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold,
            style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading), color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** All weeks at a glance, so that a distant one takes a single tap. */
@Composable
private fun WeekSheet(scene: Scene, table: Timetable, span: IntRange, week: Int, current: Int, nav: Nav, close: () -> Unit, pick: (Int) -> Unit) {
    val examWeeks = remember(scene.exams, table) { scene.exams.map { table.term.week(it.date) }.toSet() }
    Sheet("选择教学周", close) {
        Caption(table.term.label)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (line in span.chunked(5)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (n in line) {
                    val on = n == week
                    val count = remember(table, n) { table.courses.count { n in it.weeks } }
                    Column(Modifier.weight(1f).clip(ButtonShape).background(if (on) colors.primary else colors.background)
                        .clickable(role = Role.Button) { pick(n) }.testTag("pick$n").padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (n < 1) "开学前" else "$n", style = type.titleMedium, color = if (on) colors.onPrimary else colors.onSurface)
                        val exam = n in examWeeks
                        Text(when { n == current -> "本周"; exam -> "有考试"; count == 0 -> "无课"; else -> "$count 次课" }, style = type.labelSmall,
                            maxLines = 1, softWrap = false,
                            color = when { on -> colors.onPrimary; n == current -> colors.tertiary; exam -> colors.primary; else -> colors.onSurfaceVariant })
                    }
                }
                repeat(5 - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Group(color = colors.background) {
            ListRow("周课表显示与作息", icon = Glyphs.Clock, onClick = { close(); nav.open(Page.PERIODS) })
            if (!scene.sample) {
                Line(52.dp)
                ListRow("其他学期课表", icon = Glyphs.Archive, onClick = { close(); nav.open(Page.TERMS) })
            }
        }
    }
}
