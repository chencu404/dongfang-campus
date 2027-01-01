package io.github.chencu404.dongfang.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.tools.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Renders off the main thread and keeps showing the previous picture until the next one is ready. */
@Composable
private fun rememberImage(vararg keys: Any?, draw: () -> Bitmap): Bitmap? {
    val image by produceState<Bitmap?>(null, *keys) { value = withContext(Dispatchers.Default) { draw() } }
    return image
}

/** The two things that can be done with a prepared result, side by side. */
@Composable
private fun TwoButtons(first: String, second: String, one: () -> Unit, two: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(one, Modifier.weight(1f).heightIn(min = 48.dp), shape = ButtonShape) { Text(first) }
        OutlinedButton(two, Modifier.weight(1f).heightIn(min = 48.dp), shape = ButtonShape) { Text(second) }
    }
}

@Composable
private fun SharePreview(image: Bitmap?, name: String, label: String, scene: Scene) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null && image != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)!!.use { image.compress(Bitmap.CompressFormat.PNG, 100, it) } }.isSuccess
            }
            scene.vm.notify(if (ok) "已保存" else "保存失败，请换一个位置")
        }
    }
    if (image == null) return Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    Image(image.asImageBitmap(), "$label 预览", Modifier.fillMaxWidth().heightIn(max = 460.dp).testTag("preview$name"), contentScale = ContentScale.Fit)
    Caption("预览就是导出的全部内容，请先检查再分享。")
    TwoButtons("保存图片", "分享图片", { saver.launch("$name.png") }) {
        scope.launch {
            val file = withContext(Dispatchers.IO) { Files.png(context.applicationContext, "$name.png", image) }
            Files.share(context, file, "image/png")
        }
    }
}

@Composable
internal fun ExportPage(scene: Scene, table: Timetable, nav: Nav) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dusk = LocalDark.current
    var week by remember { mutableIntStateOf(table.term.week(table.focus(scene.today)).coerceIn(1, table.weeks)) }
    var room by remember { mutableStateOf(true) }
    var teacher by remember { mutableStateOf(false) }
    var exams by remember { mutableStateOf(true) }
    var mine by remember { mutableStateOf(true) }
    var dark by remember { mutableStateOf(dusk) }
    var wallpaper by remember { mutableStateOf(false) }
    val personal = if (mine) scene.personal else Personal(styles = scene.personal.styles, moves = scene.personal.moves, rules = scene.personal.rules)
    val options = ImageOptions(scene.settings.accent, dark, room, teacher, exams, scene.settings.week.weekend)
    val metrics = context.resources.displayMetrics
    val image = rememberImage(table, week, scene.exams, personal, options, wallpaper) {
        if (wallpaper) Render.wallpaper(context.resources, table, week, scene.exams, personal, options,
            metrics.widthPixels.coerceIn(720, 1440), maxOf(metrics.heightPixels, metrics.widthPixels * 2).coerceIn(1280, 3200))
        else Render.week(table, week, scene.exams, personal, options, 1080, 1560)
    }
    Frame(Page.EXPORT.title, nav.back) {
        Panel { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Segments(listOf(false, true), wallpaper, { if (it) "手机壁纸" else "周课表图片" }) { wallpaper = it }
            Stepper("周次", week, 1..table.weeks, { "第 $it 周" }) { week = it }
            SharePreview(image, if (wallpaper) "课表壁纸-第${week}周" else "课表-第${week}周", "课表", scene)
            if (wallpaper) Caption("保存后可在系统相册中设为桌面或锁屏壁纸。")
        } }
        Group("图片里包含什么") {
            SwitchRow("教室", room, inset = 16.dp) { room = it }
            Line()
            SwitchRow("教师", teacher, inset = 16.dp) { teacher = it }
            Line()
            SwitchRow("考试", exams, "只含科目、时间和考场，不含座位", inset = 16.dp) { exams = it }
            Line()
            SwitchRow("个人课程与活动", mine, inset = 16.dp) { mine = it }
            Line()
            SwitchRow("深色", dark, inset = 16.dp) { dark = it }
        }
        Panel {
            Heading("导入系统日历")
            val text = remember(table, scene.exams, personal, teacher, exams, mine) {
                table.toIcs(scene.exams, personal, IcsOptions(teacher, exams, mine), scene.now)
            }
            Caption("整学期共 ${Regex("BEGIN:VEVENT").findAll(text).count()} 个日程，已计入单双周、停课、补课和调课，时区为北京时间。" +
                "导入后不会随教务自动更新，时间不完整的考试不会导出。", Modifier.padding(vertical = 6.dp))
            Button({
                scope.launch {
                    val file = withContext(Dispatchers.IO) { Files.prepare(context.applicationContext, "东方晓课.ics") { it.writeText(text) } }
                    Files.share(context, file, "text/calendar")
                }
            }, Modifier.fillMaxWidth().padding(top = 6.dp).testTag("shareIcs"), shape = ButtonShape) { Text("导出日历文件") }
        }
    }
}

@Composable
internal fun ReviewImagePanel(scene: Scene, table: Timetable, stats: TermStats) {
    var open by remember { mutableStateOf(false) }
    var names by remember { mutableStateOf(true) }
    Panel { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Heading("学期回顾长图")
        Caption("不含姓名、学号、成绩和座位。")
        if (!open) Button({ open = true }, Modifier.fillMaxWidth(), shape = ButtonShape) { Text("生成预览") } else {
            SwitchRow("显示课程名", names) { names = it }
            val done = scene.personal.tasks.count { it.done }
            val options = ImageOptions(scene.settings.accent, LocalDark.current)
            SharePreview(rememberImage(stats, done, names, options) { Render.review(table, stats, done, names, options) },
                "学期回顾", "学期回顾", scene)
        }
    } }
}

@Composable
internal fun FriendsPage(scene: Scene, table: Timetable, nav: Nav) {
    val vm = scene.vm
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val friends = scene.personal.friends
    var name by remember { mutableStateOf("") }
    var options by remember { mutableStateOf(ShareOptions()) }
    var showCode by remember { mutableStateOf(false) }
    var chosen by remember(friends) { mutableStateOf(friends.map { it.id }.toSet()) }
    var week by remember { mutableIntStateOf(0) }
    var pasted by remember { mutableStateOf("") }
    var pasting by remember { mutableStateOf(false) }
    fun add(text: String?) {
        val friend = text?.let(ShareCode::decode)
        if (friend == null) vm.notify("没有识别到好友课表")
        else {
            val known = friends.any { it.name == friend.name }
            vm.edit(if (known) "已更新 ${friend.name}，同名的旧课表已替换" else "已添加 ${friend.name}") { p -> p.copy(friends = (p.friends.filterNot { it.name == friend.name } + friend).take(30)) }
            pasted = ""
            pasting = false
        }
    }
    val picture = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            add(withContext(Dispatchers.Default) { Files.readBitmap(context, uri)?.let(Qr::decode) })
        }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { add(withContext(Dispatchers.IO) { Files.readText(context, uri, 262_144) }) }
    }
    Frame(Page.FRIENDS.title, nav.back) {
        val group = friends.filter { it.id in chosen }
        if (group.isNotEmpty()) Panel {
            Heading("${group.size + 1} 个人都有空的节次")
            Stepper("周次", week, -20..20, { if (it == 0) "本周" else if (it > 0) "$it 周后" else "${-it} 周前" }) { week = it }
            val monday = scene.today.monday().plusWeeks(week.toLong())
            // The own timetable includes personal courses, holidays and moves. Friends share only school classes.
            val free = remember(group, table, scene.personal, monday) {
                val others = commonFree(group.map { it.table }, monday)
                others.mapValues { (day, sections) ->
                    val busy = table.lessons(monday.plusDays(day - 1L), scene.personal).flatMap { it.course.first..it.course.last }
                    sections - busy.toSet()
                }
            }
            for ((day, sections) in free) {
                val today = week == 0 && day == scene.today.dayOfWeek.value
                Row(Modifier.padding(top = 7.dp)) {
                    Text(if (today) "今天" else "周${weekdayNames[day - 1]}", Modifier.width(textWidth(50)), style = type.titleSmall,
                        color = if (today) colors.tertiary else colors.onSurface)
                    Text(sectionRanges(sections), Modifier.weight(1f), style = type.bodyLarge)
                }
            }
            Caption("按节次计算，未包含考试和对方的临时调整。", Modifier.padding(top = 8.dp))
        }
        Group("好友") {
            for (friend in friends) {
                ListRow(friend.name, "${friend.table.courses.size} 条排课，${friend.table.term.label}") {
                    IconButton({ vm.edit("已删除 ${friend.name}") { p -> p.copy(friends = p.friends.filterNot { it.id == friend.id }) } }) {
                        Icon(Glyphs.Trash, "删除 ${friend.name}", Modifier.size(19.dp), tint = colors.onSurfaceVariant)
                    }
                    Ring(friend.id in chosen, "计算与 ${friend.name} 的共同空闲") { chosen = if (it) chosen + friend.id else chosen - friend.id }
                }
                Line()
            }
            ListRow("从二维码图片添加", icon = Glyphs.Image, chevron = false, onClick = { picture.launch("image/*") })
            Line(52.dp)
            ListRow("从文件添加", icon = Glyphs.File, chevron = false, onClick = { file.launch(arrayOf("text/*", "application/octet-stream")) })
            Line(52.dp)
            ListRow("粘贴分享内容", icon = Glyphs.Edit, chevron = false, onClick = { pasting = true })
        }
        Panel { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading("分享我的课表")
            Caption("只分享教务课表，不含学号、成绩、考试、备注和待办。")
            Field("显示给好友的名字", name, limit = 20) { name = it }
            SwitchRow("包含课程名", options.names, "关闭后只显示“有课”") { options = options.copy(names = it) }
            SwitchRow("包含教室", options.rooms) { options = options.copy(rooms = it) }
            SwitchRow("包含教师", options.teachers) { options = options.copy(teachers = it) }
            // Hidden courses are private, so they are not sent either.
            val shared = table.copy(courses = table.courses.filter { scene.personal.styles[it.name]?.hidden != true })
            val code = remember(shared, name, options) { ShareCode.encode(name, shared, options) }
            TwoButtons(if (showCode) "收起二维码" else "显示二维码", "发送文件", { showCode = !showCode }) {
                scope.launch {
                    val target = withContext(Dispatchers.IO) { Files.prepare(context.applicationContext, "课表分享.txt") { it.writeText(code) } }
                    Files.share(context, target, "text/plain")
                }
            }
            if (showCode) {
                val image = rememberImage(code) { Qr.encode(code) ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) }
                if (image != null && image.width > 1) Image(image.asImageBitmap(), "课表二维码", Modifier.fillMaxWidth().clip(ButtonShape).testTag("qr"))
                else if (image != null) Notice("课程较多，二维码放不下，请改用发送文件。", error = true)
            }
        } }
    }
    if (pasting) FormSheet("粘贴分享内容", { pasting = false }, if (pasted.isBlank()) null else ({ add(pasted) }), false, "添加") {
        Field("好友发来的内容", pasted, "friendCode", lines = 4, limit = 200_000, focus = true) { pasted = it }
    }
}

@Composable
internal fun RoomsPage(scene: Scene, table: Timetable, nav: Nav) {
    val vm = scene.vm
    val top = minOf(table.weeks, 30)
    var date by remember { mutableStateOf(scene.today) }
    var first by remember { mutableIntStateOf(1) }
    var last by remember { mutableIntStateOf(2) }
    var campus by remember { mutableStateOf("") }
    var building by remember { mutableStateOf("") }
    var floor by remember { mutableStateOf("") }
    var seats by remember { mutableIntStateOf(0) }
    var starred by remember { mutableStateOf(false) }
    val week = table.term.week(date)
    val result = vm.rooms
    Frame(Page.ROOMS.title, nav.back) {
        Panel { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            DateButton("日期", date) { date = it }
            Block("节次", if (first == last) "第 $first 节" else "第 $first–$last 节") { PeriodPicker(first, last) { a, b -> first = a; last = b } }
            if (result != null && result.campuses.size > 1) Block("校区") {
                Choices(result.campuses.map { it.id }, campus, { id -> result.campuses.first { it.id == id }.name }) { campus = it }
            }
            if (week !in 1..top) Text("所选日期不在教学周内。", color = colors.error, style = type.bodySmall)
            Button({
                vm.findRooms(RoomQuery(table.term.studyTerm, week, date.dayOfWeek.value, first, last, campus))
                building = ""; floor = ""
            }, Modifier.fillMaxWidth().heightIn(min = 48.dp), scene.account.connected && !scene.account.busy && week in 1..top, ButtonShape) { Text("查询空教室") }
            Caption("使用教务系统的教室借用页面，只读取不提交。本校是否向学生开放尚未核实，结果请以实际为准。")
        } }
        if (result == null) return@Frame
        val stars = scene.settings.rooms
        val rooms = result.rooms.filter { (building.isBlank() || it.building == building) && (floor.isBlank() || it.floor == floor) &&
            (it.seats ?: 0) >= seats && (!starred || it.name in stars) }.sortedByDescending { it.name in stars }
        val buildings = result.rooms.map { it.building }.filter(String::isNotBlank).distinct().sorted()
        if (buildings.size > 1) ChoiceStrip(listOf("") + buildings, building, { it.ifBlank { "全部楼栋" } }) { building = it; floor = "" }
        val floors = result.rooms.filter { building.isBlank() || it.building == building }.map { it.floor }.filter(String::isNotBlank).distinct().sorted()
        if (floors.size > 1) ChoiceStrip(listOf("") + floors, floor, { if (it.isBlank()) "全部楼层" else "$it 层" }) { floor = it }
        ChoiceStrip(listOf(-1, 0, 30, 60, 100), if (starred) -1 else seats, { if (it < 0) "只看收藏" else if (it == 0) "不限座位" else "$it 座以上" }) {
            starred = it < 0
            seats = maxOf(it, 0)
        }
        if (rooms.isEmpty()) Blank("没有符合条件的空教室", "换个节次、楼栋或座位数试试。")
        else Group("${rooms.size} 间空教室") {
            rooms.take(100).forEachIndexed { i, room ->
                if (i > 0) Line()
                val on = room.name in stars
                ListRow(room.name, listOf(room.building, room.type, room.seats?.let { "$it 座" }.orEmpty()).filter(String::isNotBlank).joinToString("　")) {
                    IconButton({ vm.configure { it.copy(rooms = if (room.name in it.rooms) it.rooms - room.name else it.rooms + room.name) } }) {
                        Icon(if (on) Glyphs.StarOn else Glyphs.Star, if (on) "取消收藏 ${room.name}" else "收藏 ${room.name}", Modifier.size(21.dp),
                            tint = if (on) colors.primary else colors.onSurfaceVariant)
                    }
                }
            }
            if (rooms.size > 100) Caption("仅显示前 100 间，请缩小范围。", Modifier.padding(16.dp, 10.dp))
        }
    }
}
