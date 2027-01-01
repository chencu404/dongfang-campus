package io.github.chencu404.dongfang.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.tools.Weather
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.drop

internal val Exam.seatText get() = if (seat.isBlank()) "" else "座位 $seat"
internal val Plan.timeText get() = when {
    begin == null -> "时间待定"
    end == null -> "$begin 开始"
    else -> "$begin – $end"
}

internal fun Plan.facts(teacher: Boolean = true): List<Pair<ImageVector, String>> = when (this) {
    is Lesson -> listOf(Glyphs.Place to course.room.ifBlank { "地点待定" }, Glyphs.Mine to course.teacher.takeIf { teacher }.orEmpty())
    is Sitting -> listOf(Glyphs.Place to exam.room.ifBlank { "考场待定" }, Glyphs.Exams to exam.seatText)
    is Event -> listOf(Glyphs.Place to entry.place)
}.filter { it.second.isNotBlank() }

/** Height of [TodayBar], which lies on top of the picture. Two lines of text need more with a large font. */
@Composable
private fun barHeight() = with(LocalDensity.current) { maxOf(60.dp, 29.sp.toDp() + 17.sp.toDp() + 10.dp) }

/** Now at the top, any other day below it. The modules appear in the order the user chose. */
@Composable
internal fun TodayTab(
    scene: Scene, span: IntRange, date: LocalDate, choose: (LocalDate) -> Unit, nav: Nav,
    inspect: (Plan, LocalDate) -> Unit, showWeek: (LocalDate) -> Unit, weather: Weather?, stale: Boolean,
    refresh: () -> Unit, again: SharedFlow<Unit>, banner: @Composable () -> Unit
) {
    val table = scene.table
    val today = scene.today
    val busy = scene.account.busy && !scene.sample
    val hero = Module.HERO !in scene.settings.hidden
    // A picture chosen by the user takes the place of the drawn sky, and a very low window has no room for it.
    val scenic = hero && !scene.settings.background && windowSize().height >= 480.dp
    val plans = remember(table, scene.exams, scene.personal, today) {
        table?.agenda(today, scene.exams, scene.personal).orEmpty()
    }
    val items = remember(table, scene.exams, scene.personal, date) {
        table?.agenda(date, scene.exams, scene.personal).orEmpty()
    }
    // Seat numbers get the same screenshot protection here as on the exam page.
    if (!scene.sample && (plans + items).any { it is Sitting }) ProtectReport()
    val scroll = rememberScrollState()
    val bar = barHeight()
    LaunchedEffect(again) { again.collect { scroll.animateScrollTo(0) } }

    @Composable
    fun Body() = Column(Modifier.fillMaxSize().verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
        if (scenic) Box(Modifier.fillMaxWidth()) {
            CampusScene(scene.now, Modifier.matchParentSize(), WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + bar,
                scrolled = { scroll.value })
            Column(Modifier.align(Alignment.TopCenter).widthIn(max = PageWidth).fillMaxWidth().statusBarsPadding()
                .padding(top = bar + 6.dp, bottom = if (sideTabs()) 146.dp else 108.dp).padding(horizontal = 10.dp).heightIn(min = 76.dp)) {
                if (table != null) Column(Modifier.fillMaxWidth(.64f)) {
                    Current(scene, table, plans, inspect, showWeek, Color.White, Color.White.copy(alpha = .9f), Color(0xffffc69a))
                }
            }
        }
        Column(Modifier.widthIn(max = PageWidth).fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            banner()
            if (table == null) NoTable(scene, refresh) else {
                if (hero && !scenic) Panel {
                    Current(scene, table, plans, inspect, showWeek, colors.onSurface, colors.onSurfaceVariant, colors.tertiary)
                }
                for (module in scene.settings.modules) ModuleView(module, scene, table, span, date, choose, plans, items, nav, inspect, showWeek, weather)
                if (stale) Remark("考试安排为上次同步的记录，可能已有变动，请以教务通知为准。")
                if (!scene.sample && scene.account.updated != 0L) Updated(scene.account.updated, busy, refresh)
            }
        }
    }

    if (scenic) Box(Modifier.fillMaxSize()) {
        val edge = with(LocalDensity.current) { 84.dp.roundToPx() }
        val clear by remember(edge) { derivedStateOf { scroll.value < edge } }
        LightStatusIcons(clear && !sideTabs())
        PullBox(busy, refresh, top = bar) { Body() }
        TodayBar(scene, date, clear, animateColorAsState(colors.background.copy(alpha = if (clear) 0f else 1f), label = "bar").value, nav)
    } else Column(Modifier.fillMaxSize()) {
        TodayBar(scene, date, false, Color.Transparent, nav)
        PullBox(busy, refresh, Modifier.weight(1f)) { Body() }
    }
}

@Composable
internal fun NoTable(scene: Scene, refresh: () -> Unit) {
    if (scene.account.busy) Blank("正在同步个人课表", "同步成功后，断网也可以查看。")
    else Blank("还没有本机课表", "同步成功后，断网也可以查看。", if (scene.account.connected) "重新同步" else "重新登录", refresh)
}

@Composable
private fun TodayBar(scene: Scene, date: LocalDate, clear: Boolean, back: Color, nav: Nav) {
    val ink by animateColorAsState(if (clear) Color.White else colors.onBackground, label = "ink")
    val term = scene.table?.term
    CompositionLocalProvider(LocalContentColor provides ink) {
        Box(Modifier.fillMaxWidth().background(back).statusBarsPadding(), contentAlignment = Alignment.Center) {
            TitleBar(longDate(scene.today, scene.today), Modifier.widthIn(max = PageWidth + 16.dp),
                term?.let { scene.table.weekLabel(it.week(scene.today)) }.orEmpty(), soft = ink.copy(alpha = .85f)) {
                IconButton({ nav.open(Page.SEARCH) }, Modifier.testTag("search")) { Icon(Glyphs.Search, "搜索") }
                AddMenu(scene, date, nav)
            }
        }
    }
}

internal fun newTask(scene: Scene, due: LocalDate? = scene.today, course: String = "") =
    Edit.Todo(Task(newId(), "新待办", course = course, due = due?.toString()), true)

@Composable
private fun AddMenu(scene: Scene, date: LocalDate, nav: Nav) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }, Modifier.testTag("add")) { Icon(Glyphs.Add, "添加") }
        DropdownMenu(open, { open = false }, shape = ButtonShape, containerColor = colors.surface) {
            val day = maxOf(date, scene.today)
            if (scene.table != null) DropdownMenuItem({ Text("课程或活动") }, { open = false; nav.edit(Edit.Item(null, date)) },
                Modifier.testTag("newEntry"), leadingIcon = { Icon(Glyphs.Week, null) })
            DropdownMenuItem({ Text("作业或待办") }, { open = false; nav.edit(newTask(scene, day)) },
                Modifier.testTag("newTask"), leadingIcon = { Icon(Glyphs.Tasks, null) })
        }
    }
}

/** What is going on right now, or what comes next. Always about today, whichever day is shown below. */
@Composable
private fun Current(scene: Scene, table: Timetable, plans: List<Plan>, inspect: (Plan, LocalDate) -> Unit,
                    showWeek: (LocalDate) -> Unit, ink: Color, soft: Color, mark: Color) {
    val today = scene.today
    val highlight = plans.highlight(today, scene.now)
    if (highlight == null) {
        val next = remember(table, scene.exams, scene.personal, today) {
            table.agenda(today.plusDays(1), scene.exams, scene.personal).firstOrNull()
        }
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (plans.isEmpty()) "今天没有安排" else "今天的安排已结束", style = type.headlineMedium, color = ink)
            if (next != null) Text("明天 ${next.begin ?: ""} ${next.title}${if (next is Sitting) "考试" else ""}", style = type.bodyMedium, color = soft,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (next == null && (table.courses.isNotEmpty() || scene.exams.isNotEmpty())) TextButton({
            showWeek(table.focus(today, scene.exams.map { it.date } + scene.personal.days()))
        }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("查看有安排的周", color = ink) }
        return
    }
    val plan = highlight.plan
    val left = highlight.minutes
    val state = when (plan) {
        is Lesson -> if (highlight.active) "正在上课" else "下一节课"
        is Sitting -> if (highlight.active) "正在考试" else "今日考试"
        is Event -> if (highlight.active) "正在进行" else "下一项安排"
    }
    Column(Modifier.fillMaxWidth().clip(ButtonShape).clickable(onClickLabel = "查看详情") { inspect(plan, today) }.padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(state + when {
            left == null || !highlight.active && left > 120 -> ""
            highlight.active -> "，还有 $left 分钟${if (plan is Lesson) "下课" else "结束"}"
            else -> "，$left 分钟后开始"
        }, style = type.labelLarge, color = soft)
        Text(plan.title, style = type.headlineMedium, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val begin = plan.begin
        val end = plan.end
        if (highlight.active && begin != null && end != null) {
            val total = Duration.between(begin, end).toMinutes().coerceAtLeast(1)
            val done = Duration.between(begin, scene.now.toLocalTime()).toMinutes()
            Progress(done.toFloat() / total, "已进行 $done 分钟，共 $total 分钟", Modifier.padding(vertical = 4.dp), mark, ink.copy(alpha = .28f))
        }
        Facts(listOf(Glyphs.Clock to plan.timeText) + plan.facts(teacher = false), ink, Modifier.padding(top = 2.dp), type.bodyMedium)
    }
}

@Composable
private fun ModuleView(module: Module, scene: Scene, table: Timetable, span: IntRange, date: LocalDate, choose: (LocalDate) -> Unit,
                       plans: List<Plan>, items: List<Plan>, nav: Nav, inspect: (Plan, LocalDate) -> Unit,
                       showWeek: (LocalDate) -> Unit, weather: Weather?) {
    val today = scene.today
    val tasks = scene.personal.tasks
    when (module) {
        Module.HERO -> Unit
        Module.CALENDAR -> {
            // The following day has to be reachable from the card about tomorrow.
            val weeks = minOf(span.first, table.term.week(today))..maxOf(span.last, table.term.week(today.plusDays(1)))
            key(table.term, weeks.first) { WeekStrip(scene, table, weeks, date, choose) }
        }
        Module.BRIEF -> {
            val lines = remember(plans, tasks, scene.exams, scene.power, today) {
                briefing(scene.now, plans, scene.exams, tasks, scene.power.warning(System.currentTimeMillis()))
            }
            if (lines.isNotEmpty()) Panel {
                Heading("每日简报")
                for (line in lines) Text(line, Modifier.padding(top = 4.dp), style = type.bodyMedium)
            }
        }
        Module.AGENDA -> Agenda(scene, table, items, date, choose, inspect, showWeek) { nav.edit(Edit.Item(null, date)) }
        Module.TOMORROW -> {
            val next = remember(table, scene.exams, scene.personal, today) { table.agenda(today.plusDays(1), scene.exams, scene.personal) }
            if (date == today) Panel(Modifier.testTag("tomorrow"), { choose(today.plusDays(1)) }) {
                Heading("明天")
                if (next.isEmpty()) Caption("没有安排。", Modifier.padding(top = 4.dp))
                for (plan in next.take(5)) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${plan.begin ?: "待定"}", Modifier.width(textWidth(46)), style = type.bodyMedium.copy(fontFeatureSettings = DIGITS), color = colors.onSurfaceVariant)
                    Box(Modifier.size(8.dp).background(if (plan is Sitting) colors.primary else planTones(plan).second, CircleShape))
                    Text(plan.title, Modifier.padding(start = 10.dp).weight(1f), style = type.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (plan is Sitting) "考试" else plan.facts(false).firstOrNull()?.second.orEmpty(), Modifier.padding(start = 8.dp),
                        style = type.bodySmall, color = if (plan is Sitting) colors.primary else colors.onSurfaceVariant, maxLines = 1)
                }
                if (next.size > 5) Caption("另有 ${next.size - 5} 项", Modifier.padding(top = 8.dp))
            }
        }
        Module.TASKS -> {
            val open = tasks.openTasks()
            if (open.isNotEmpty()) Surface(shape = CardShape, color = colors.surface) {
                Column(Modifier.padding(bottom = 6.dp)) {
                    Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Heading("近期待办", Modifier.weight(1f))
                        TextButton({ nav.open(Page.TASKS) }) { Text("全部 ${open.size} 项") }
                    }
                    for (task in open.take(3)) key(task.id) {
                        TaskRow(task, today, { finishTask(scene.vm, task, today) }) { nav.edit(Edit.Todo(task, false)) }
                    }
                }
            }
        }
        Module.COUNTDOWN -> {
            val next = upcoming(today, scene.personal, scene.exams, table).take(3)
            if (next.isNotEmpty()) Panel(onClick = { nav.open(Page.CALENDAR) }) {
                Heading("倒计时")
                for (item in next) Row(Modifier.padding(top = 8.dp)) {
                    Text(item.title, Modifier.weight(1f), style = type.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(daysText(today, item.date), Modifier.padding(start = 10.dp), style = type.titleSmall, color = colors.primary)
                }
            }
        }
        Module.POWER -> if (scene.power.room != null) PowerCard(scene.power) { nav.open(Page.POWER) }
        Module.WEATHER -> WeatherCard(weather, plans.firstOrNull()?.begin)
        Module.PET -> PetCard(plans.highlight(today, scene.now), tasks.count { it.overdue(today) }, scene.settings.motion)
    }
}

/** A size that grows like small text. Android enlarges bigger sizes less, so a wide column cannot be given in sp itself. */
@Composable
internal fun textWidth(value: Int) = with(LocalDensity.current) { 14.sp.toDp() } * (value / 14f)

/** One week that can be swiped. Moving to another week keeps the day of the week. */
@Composable
private fun WeekStrip(scene: Scene, table: Timetable, weeks: IntRange, date: LocalDate, choose: (LocalDate) -> Unit) {
    val term = table.term
    val pager = rememberPagerState(term.week(date) - weeks.first) { weeks.count() }
    val chosen by rememberUpdatedState(date)
    val pick by rememberUpdatedState(choose)
    val motion = LocalMotion.current
    var picking by remember { mutableStateOf(false) }
    LaunchedEffect(date) {
        val page = term.week(date) - weeks.first
        if (page != pager.settledPage) { if (motion) pager.animateScrollToPage(page) else pager.scrollToPage(page) }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { page ->
            val week = weeks.first + page
            if (week != term.week(chosen)) pick(term.date(week, chosen.dayOfWeek.value))
        }
    }
    Column {
        val week = weeks.first + pager.currentPage
        Row(Modifier.clip(ButtonShape).clickable(onClickLabel = "选择日期") { picking = true }.testTag("pickDate").padding(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(table.weekLabel(week), style = type.titleMedium)
            Text("${dateText(term.date(week, 1))} – ${dateText(term.date(week, 7))}", Modifier.padding(start = 8.dp),
                style = type.labelMedium, color = colors.onSurfaceVariant)
            Icon(Glyphs.Down, null, Modifier.padding(start = 3.dp).size(15.dp), tint = colors.onSurfaceVariant)
        }
        HorizontalPager(pager, Modifier.fillMaxWidth().padding(top = 4.dp), pageSpacing = 8.dp) { page ->
            // The mark slides to the day that was tapped. While swiping, the next week already shows it on the same weekday.
            val place = animateFloatAsState(date.dayOfWeek.value - 1f, settle(), label = "day")
            val seen = animateFloatAsState(if (term.week(date) == weeks.first + page) 1f else .25f, settle(), label = "mark")
            val mark = colors.primary
            Row(Modifier.drawBehind {
                val gap = 3.dp.toPx()
                val width = (size.width - 6 * gap) / 7
                drawRoundRect(mark, Offset(place.value * (width + gap), 0f), Size(width, size.height), CornerRadius(14.dp.toPx()),
                    alpha = seen.value.coerceIn(0f, 1f))
            }, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (i in 1..7) DayCell(scene, table, term.date(weeks.first + page, i), date, Modifier.weight(1f), choose)
            }
        }
    }
    if (picking) DayDialog(date, { picking = false }) {
        choose(it.coerceIn(term.date(weeks.first, 1), term.date(weeks.last, 7)))
    }
}

@Composable
private fun DayCell(scene: Scene, table: Timetable, day: LocalDate, date: LocalDate, modifier: Modifier, choose: (LocalDate) -> Unit) {
    val chosen = day == date
    val plans = remember(table, scene.exams, scene.personal, day) { table.agenda(day, scene.exams, scene.personal) }
    val exam = plans.any { it is Sitting }
    val ink by animateColorAsState(when { chosen -> colors.onPrimary; day == scene.today -> colors.tertiary; else -> colors.onBackground }, settle(), label = "ink")
    Column(modifier.clip(ButtonShape)
        .selectable(chosen, role = Role.Tab) { choose(day) }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (day == scene.today) "今" else weekdayNames[day.dayOfWeek.value - 1].toString(), style = type.labelMedium,
            color = if (chosen || day == scene.today) ink else colors.onSurfaceVariant)
        Text("${day.dayOfMonth}", fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, color = ink)
        // A wide bar marks an exam day, a dot marks a day with other plans only.
        Box(Modifier.padding(top = 3.dp).size(if (exam) 16.dp else 4.dp, 4.dp).background(when {
            plans.isEmpty() -> Color.Transparent
            chosen -> colors.onPrimary
            exam -> colors.primary
            else -> colors.outline
        }, CircleShape).then(if (exam) Modifier.semantics { contentDescription = "有考试" } else Modifier))
    }
}

@Composable
private fun Agenda(scene: Scene, table: Timetable, items: List<Plan>, date: LocalDate, choose: (LocalDate) -> Unit,
                   inspect: (Plan, LocalDate) -> Unit, showWeek: (LocalDate) -> Unit, add: () -> Unit) {
    val today = scene.today
    val time = scene.now.toLocalTime()
    val side = textWidth(48)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading(if (date == today) "今日安排" else longDate(date, today), Modifier.weight(1f).padding(start = 6.dp))
            if (date == today) TextButton({ showWeek(date) }, Modifier.testTag("openWeek")) { Text("查看周课表") }
            else TextButton({ choose(today) }) { Text("回到今天") }
        }
        scene.personal.rules.firstOrNull { it.date == date.toString() }?.let {
            Caption((if (it.source == null) "当天已设为停课" else "当天按 ${dateText(LocalDate.parse(it.source))} 的课表补课") +
                it.label.let { label -> if (label.isBlank()) "" else "（$label）" }, Modifier.padding(start = 6.dp))
        }
        DayChange(date, items) { date, items -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (items.isEmpty()) Text(if (table.courses.isEmpty() && scene.exams.isEmpty()) "这个学期暂无课程，请核对教务系统。"
            else "这一天没有安排。", Modifier.padding(start = 6.dp, bottom = 4.dp), style = type.bodyLarge, color = colors.onSurfaceVariant)
        // Between two entries the line says where the day has got to. During an entry its own block fills up instead.
        val running = items.any { plan -> plan.begin?.let { it <= time } == true && plan.end?.let { it > time } == true }
        val line = if (date != today || running) -1 else items.indexOfFirst { plan -> plan.begin?.let { it > time } == true }
        items.forEachIndexed { index, plan ->
            if (index == line && index > 0) NowLine(time, side)
            PlanRow(plan, items.any { it.clashes(plan) }, time.takeIf { date == today }, side, Modifier.testTag("plan$index")) { inspect(plan, date) }
        }
        } }
        Box(Modifier.padding(start = side + 8.dp).fillMaxWidth().heightIn(min = 48.dp).clip(ButtonShape).clickable(role = Role.Button, onClick = add)
            .testTag("addEntry").dashed(colors.outline.copy(alpha = .7f), 14.dp).padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Glyphs.Add, null, Modifier.size(17.dp), tint = colors.primary)
                Text("添加课程或活动", Modifier.padding(start = 6.dp), style = type.labelLarge, color = colors.primary)
            }
        }
    }
}

/** The entries of another day come in from the side on which that day lies. */
@Composable
private fun DayChange(date: LocalDate, items: List<Plan>, content: @Composable (LocalDate, List<Plan>) -> Unit) {
    if (!LocalMotion.current) return content(date, items)
    AnimatedContent(date to items, transitionSpec = {
        val side = if (targetState.first > initialState.first) 1 else -1
        ContentTransform(fadeIn(tween(220, 60)) + slideInHorizontally(tween(280, easing = Arriving)) { side * it / 8 }, fadeOut(tween(90)),
            sizeTransform = SizeTransform(clip = false) { _, _ -> tween(280, easing = Arriving) })
    }, contentKey = { it.first }, label = "day") { (day, plans) -> content(day, plans) }
}

@Composable
private fun NowLine(time: LocalTime, side: Dp) {
    val text = "%02d:%02d".format(time.hour, time.minute)
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "现在 $text" }, verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.width(side), style = type.labelLarge.copy(fontFeatureSettings = DIGITS), fontWeight = FontWeight.Bold, color = colors.tertiary)
        Box(Modifier.padding(start = 4.dp).size(8.dp).background(colors.tertiary, CircleShape))
        Box(Modifier.weight(1f).height(2.dp).background(colors.tertiary))
    }
}

/** [now] is only given for today, where finished entries step back and the current one fills up as time passes. */
@Composable
private fun PlanRow(plan: Plan, clash: Boolean, now: LocalTime?, side: Dp, modifier: Modifier, open: () -> Unit) {
    val begin = plan.begin
    val end = plan.end
    val over = now != null && end != null && end <= now
    val part = if (now == null || over || begin == null || end == null || begin > now) 0f
        else Duration.between(begin, now).toMinutes().toFloat() / Duration.between(begin, end).toMinutes().coerceAtLeast(1)
    val (back, front) = planTones(plan)
    val ink = if (over) colors.onSurfaceVariant else front
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.width(side).padding(top = 11.dp)) {
            Text("${begin ?: "待定"}", style = type.titleSmall.copy(fontFeatureSettings = DIGITS),
                color = if (over) colors.onSurfaceVariant else colors.onBackground)
            if (end != null) Text("$end", style = type.labelMedium.copy(fontFeatureSettings = DIGITS), color = colors.onSurfaceVariant)
        }
        Surface(open, modifier.padding(start = 8.dp).weight(1f), shape = ButtonShape, color = if (over) colors.surfaceVariant.copy(alpha = .6f) else back) {
            Row(Modifier.drawBehind { if (part > 0) drawRect(ink.copy(alpha = .13f), size = Size(size.width * part, size.height)) }
                .heightIn(min = 58.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(plan.title, style = type.titleMedium, color = ink)
                    val facts = plan.facts()
                    if (facts.isNotEmpty()) Facts(facts, ink)
                    val note = when (plan) { is Lesson -> plan.note; is Event -> plan.entry.note; is Sitting -> "" }
                    if (note.isNotBlank()) Text(note, style = type.bodySmall, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Column(Modifier.padding(start = 10.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (clash) Tag("时间冲突", colors.errorContainer, colors.onErrorContainer)
                    if (plan is Lesson && plan.move != null) Tag("调课", ink.copy(alpha = .14f), ink)
                    Text(when (plan) {
                        is Lesson -> plan.course.sections.removePrefix("第 ")
                        is Sitting -> "考试"
                        is Event -> plan.entry.kind.title
                    }, style = type.labelMedium, color = ink)
                }
            }
        }
    }
}
