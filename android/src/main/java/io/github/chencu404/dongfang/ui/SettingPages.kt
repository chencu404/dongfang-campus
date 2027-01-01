package io.github.chencu404.dongfang.ui

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.chencu404.dongfang.BuildConfig
import io.github.chencu404.dongfang.data.CampusRepository
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.tools.*
import io.github.chencu404.dongfang.widget.Widgets
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun StylePage(scene: Scene, nav: Nav) {
    val vm = scene.vm
    val settings = scene.settings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) {
                val image = Files.readBitmap(context, uri, 1600) ?: return@withContext false
                runCatching { Files.background(context).outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 85, it) } }.isSuccess
            }
            if (saved) { vm.configure { it.copy(background = false) }; vm.configure { it.copy(background = true) } }
            else vm.notify("无法读取这张图片")
        }
    }
    Frame(Page.STYLE.title, nav.back) {
        Panel { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Block("明暗") { Segments(ThemeMode.entries, settings.mode, { it.title }) { vm.configure { s -> s.copy(mode = it) } } }
            Block("主色") { AccentRow(settings.accent) { vm.configure { s -> s.copy(accent = it) } } }
            SwitchRow("动画效果", settings.motion, "飘雪、人物动作和切换过渡") { vm.configure { s -> s.copy(motion = it) } }
        } }
        Group("背景") {
            ListRow(if (settings.background) "更换背景图片" else "选择背景图片", "只保存在本机，会淡化以保证文字清晰。使用后今日页不再显示校园天空。",
                Glyphs.Image, onClick = { picker.launch("image/*") })
            if (settings.background) {
                Line(52.dp)
                ListRow("移除背景图片", icon = Glyphs.Trash, chevron = false, onClick = {
                    vm.configure { it.copy(background = false) }
                    Files.background(context).delete()
                })
            }
        }
        ModuleList(settings, vm::configure)
        if (settings.weather) Remark("天气会向 Open-Meteo 查询哈尔滨北部的固定区域，不发送账号、课表和手机定位。")
        TextButton({ vm.configure { it.copy(order = Settings().order, hidden = Settings().hidden) } }, Modifier.fillMaxWidth()) { Text("恢复默认布局") }
    }
}

@Composable
private fun AccentRow(selected: Accent, pick: (Accent) -> Unit) {
    val dark = LocalDark.current
    Row(Modifier.fillMaxWidth()) {
        for (accent in Accent.entries) {
            val (main, onMain) = accent.tones(dark)
            Column(Modifier.weight(1f).clip(ButtonShape).selectable(accent == selected, role = Role.RadioButton) { pick(accent) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(40.dp).background(main, CircleShape), contentAlignment = Alignment.Center) {
                    if (accent == selected) Icon(Glyphs.Check, null, Modifier.size(21.dp), tint = onMain)
                }
                Text(accent.title, Modifier.padding(top = 6.dp), style = type.labelMedium,
                    color = if (accent == selected) colors.primary else colors.onSurfaceVariant)
            }
        }
    }
}

/** Dragging the handle changes the order. Screen readers get the same as two actions on every row. */
@Composable
private fun ModuleList(settings: Settings, configure: ((Settings) -> Settings) -> Unit) {
    // The current class always stays at the top, so it can only be switched off.
    val saved = (settings.order.distinct() + Module.entries.filter { it !in settings.order }).filter { it != Module.HERO }
    var items by remember(saved) { mutableStateOf(saved) }
    var held by remember { mutableStateOf<Module?>(null) }
    var shift by remember { mutableFloatStateOf(0f) }
    val height = 56.dp
    val step = with(LocalDensity.current) { height.toPx() }
    fun store() = configure { it.copy(order = listOf(Module.HERO) + items) }
    fun show(module: Module, on: Boolean) = configure { it.copy(hidden = if (on) it.hidden - module else it.hidden + module) }
    Group("今日页显示什么") {
        SwitchRow(Module.HERO.title, Module.HERO !in settings.hidden, tag = "moduleHERO", icon = Glyphs.Today, inset = 16.dp) { show(Module.HERO, it) }
        for (module in items) key(module) {
            val lifted = held == module
            Row(Modifier.fillMaxWidth().height(height).zIndex(if (lifted) 1f else 0f).graphicsLayer { translationY = if (lifted) shift else 0f }
                .shadow(if (lifted) 6.dp else 0.dp, ButtonShape).background(colors.surface)
                .semantics { customActions = listOf(-1 to "上移", 1 to "下移").map { (by, name) ->
                    CustomAccessibilityAction(name) { configure { it.move(module, by) }; true }
                } }, verticalAlignment = Alignment.CenterVertically) {
                // A stored order brings a new list with it, and a gesture that still held the old one would move nothing.
                Box(Modifier.size(52.dp).testTag("drag${module.name}").pointerInput(module, saved) {
                    detectVerticalDragGestures({ held = module; shift = 0f }, { held = null; store() }, { held = null; items = saved }) { change, by ->
                        change.consume()
                        shift += by
                        val from = items.indexOf(module)
                        val to = (from + (shift / step).roundToInt()).coerceIn(items.indices)
                        if (to != from) {
                            items = items.toMutableList().apply { add(to, removeAt(from)) }
                            shift -= (to - from) * step
                        }
                    }
                }, contentAlignment = Alignment.Center) { Icon(Glyphs.Drag, "拖动排序", Modifier.size(22.dp), tint = colors.onSurfaceVariant) }
                Box(Modifier.weight(1f)) {
                    SwitchRow(module.title, module !in settings.hidden, tag = "module${module.name}") { show(module, it) }
                }
                Spacer(Modifier.width(16.dp))
            }
        }
    }
}

@Composable
internal fun PeriodPage(scene: Scene, nav: Nav) {
    val vm = scene.vm
    val settings = scene.settings
    Frame(Page.PERIODS.title, nav.back) {
        val week = settings.week
        fun set(change: (WeekOptions) -> WeekOptions) = vm.configure { it.copy(week = change(it.week)) }
        Group("周课表显示") {
            SwitchRow("周末", week.weekend, tag = "showWeekend", inset = 16.dp) { on -> set { it.copy(weekend = on) } }
            Line()
            SwitchRow("教室", week.room, inset = 16.dp) { on -> set { it.copy(room = on) } }
            Line()
            SwitchRow("教师", week.teacher, inset = 16.dp) { on -> set { it.copy(teacher = on) } }
            Line()
            SwitchRow("备注", week.note, inset = 16.dp) { on -> set { it.copy(note = on) } }
            Line()
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                var opacity by remember(week.opacity) { mutableFloatStateOf(week.opacity.toFloat()) }
                Text("色块不透明度 ${opacity.toInt()}%", style = type.bodyLarge)
                Slider(opacity, { opacity = it }, Modifier.semantics { contentDescription = "色块不透明度" }, valueRange = 30f..100f,
                    onValueChangeFinished = { set { it.copy(opacity = opacity.toInt().coerceIn(30, 100)) } })
            }
        }
        Panel { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Heading("上课时间")
            Segments(PeriodPlan.entries, settings.plan, { it.title }) { vm.configure { s -> s.copy(plan = it) } }
            Caption("“学校作息”按教务处公布的时间，并区分主楼与一教、二教。冬季和夏季的初始值相同，可按学校通知自行修改。")
            val times = settings.times
            if (times != null) {
                fun save(next: List<ClassTime>) = if (!Settings.valid(next)) vm.notify("时间有重叠或顺序不对，未保存")
                    else vm.configure { if (it.plan == PeriodPlan.WINTER) it.copy(winter = next) else it.copy(summer = next) }
                fun shift(minutes: Long) = save(times.map { ClassTime("${it.start.plusMinutes(minutes)}", "${it.stop.plusMinutes(minutes)}") })
                Block("整体调整") {
                    for (line in listOf(listOf(-10L, -5L), listOf(5L, 10L))) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (m in line) FilledTonalButton({ shift(m) }, Modifier.weight(1f), shape = ButtonShape,
                            colors = ButtonDefaults.filledTonalButtonColors(colors.surfaceVariant, colors.onSurface)) {
                            Text("${if (m > 0) "推迟" else "提前"} ${abs(m)} 分")
                        }
                    }
                }
                Block("逐节修改") { times.forEachIndexed { i, time ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("第 ${i + 1} 节", Modifier.width(textWidth(48)), style = type.labelLarge)
                        fun edit(value: ClassTime) = save(times.mapIndexed { n, old -> if (n == i) value else old })
                        TimeButton("上课", time.start, Modifier.weight(1f)) { edit(ClassTime("$it", time.end)) }
                        TimeButton("下课", time.stop, Modifier.weight(1f)) { edit(ClassTime(time.begin, "$it")) }
                    }
                } }
                TextButton({ save(schoolTimes) }, Modifier.fillMaxWidth()) { Text("恢复为学校时间") }
            }
        } }
    }
}

@Composable
internal fun WidgetPage(scene: Scene, nav: Nav) {
    val vm = scene.vm
    val context = LocalContext.current
    Frame(Page.WIDGETS.title, nav.back) {
        Remark("组件会显示数据更新时间，断网时继续显示本机记录，不显示座位号和成绩。也可以长按桌面空白处，在小组件里找到“东方课表”添加。")
        for (kind in WidgetKind.entries) {
            val options = scene.settings.widgets[kind] ?: WidgetOptions()
            fun set(value: WidgetOptions) = vm.configure { it.copy(widgets = it.widgets + (kind to value)) }
            Panel { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Heading(kind.title, Modifier.weight(1f))
                    TextButton({ if (!Widgets.pin(context, kind)) vm.notify("当前桌面不支持直接添加，请长按桌面空白处添加") }) { Text("添加到桌面") }
                }
                Choices(listOf<Accent?>(null) + Accent.entries, options.accent, { it?.title ?: "跟随应用" }) { set(options.copy(accent = it)) }
                SwitchRow("深色", options.dark) { set(options.copy(dark = it)) }
                if (kind != WidgetKind.CAMPUS) SwitchRow("显示教室", options.room) { set(options.copy(room = it)) }
                if (kind == WidgetKind.NEXT) SwitchRow("精确到秒的倒计时", options.countdown, "关闭后只显示开始时间") { set(options.copy(countdown = it)) }
            } }
        }
    }
}

@Composable
internal fun DataPage(scene: Scene, nav: Nav) {
    val vm = scene.vm
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var withSettings by remember { mutableStateOf(true) }
    var withPersonal by remember { mutableStateOf(false) }
    var incoming by remember { mutableStateOf<Backup?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val text = BackupCode.encode(scene.settings.copy(background = false).takeIf { withSettings }, scene.personal.takeIf { withPersonal })
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess
            }
            vm.notify(if (ok) "已导出" else "导出失败，请换一个位置")
        }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            incoming = withContext(Dispatchers.IO) { Files.readText(context, uri)?.let(BackupCode::decode) }
            if (incoming == null) vm.notify("这不是有效的备份文件")
        }
    }
    var version by remember { mutableIntStateOf(0) }
    val shared = remember(version) { Files.shared(context) }
    // With edits of several accounts on this device, an unused file here may still belong to another one.
    val orphans = remember(version, scene.personal) {
        Files.orphans(context, scene.personal, scene.account.owner.takeIf { !scene.sample })
    }
    fun size(files: List<java.io.File>) = if (files.isEmpty()) "没有文件" else "${files.size} 个文件，${(files.sumOf { it.length() } + 1023) / 1024} KB"
    Frame(Page.DATA.title, nav.back) {
        Panel { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Heading("导出备份")
            SwitchRow("外观、作息和首页布局", withSettings) { withSettings = it }
            SwitchRow("个人课程、备注、调课和待办", withPersonal, "文件未加密，可能含个人内容，请妥善保管") { withPersonal = it }
            Caption("不含密码、登录状态、教务课表、成绩、考试、附件和好友课表。")
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ saver.launch("东方课表备份.json") }, Modifier.weight(1f), withSettings || withPersonal, ButtonShape) { Text("导出") }
                OutlinedButton({ opener.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }, Modifier.weight(1f), shape = ButtonShape) {
                    Text("从备份恢复")
                }
            }
        } }
        Group("清理缓存") {
            Caption("只清理下列内容，不会删除个人课程、备注、待办、正在使用的附件和当前课表。", Modifier.padding(16.dp, 12.dp))
            @Composable fun Item(title: String, detail: String, enabled: Boolean, clean: () -> Unit) {
                Line()
                ListRow(title, detail) { TextButton(clean, enabled = enabled) { Text("清理") } }
            }
            val account = scene.account
            val old = account.reports.filter { it.term != account.currentTerm }
            if (!scene.sample) {
                Item("往期成绩和考试", "${old.size} 份，可重新查询", old.isNotEmpty()) { vm.clearCache(CampusRepository.Cache.REPORTS) }
                Item("其他学期课表", "${account.terms.size} 份，历史学期不一定能再次读取", account.terms.isNotEmpty()) { vm.clearCache(CampusRepository.Cache.TERMS) }
                Item("变动与同步记录", "${account.changes.size + account.log.size} 条", account.changes.isNotEmpty() || account.log.isNotEmpty()) {
                    vm.clearCache(CampusRepository.Cache.HISTORY)
                }
            }
            Item("分享时生成的文件", size(shared), shared.isNotEmpty()) { shared.forEach { it.delete() }; version++ }
            Item("未使用的附件", size(orphans), orphans.isNotEmpty()) { orphans.forEach { it.delete() }; version++ }
            val weather by vm.weather.state.collectAsState()
            Item("天气", weather?.let { "更新于 ${stamp(it.at)}" } ?: "无记录", weather != null) { vm.weather.clear() }
            if (!scene.sample) Item("宿舍用电", if (scene.power.room == null) "无记录" else "所选宿舍和用电记录，清理后需要重新选择",
                scene.power.room != null, vm::clearPower)
        }
    }
    incoming?.let { backup ->
        AlertDialog({ incoming = null }, title = { Text("恢复备份？") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                backup.settings?.let { Text("外观、作息和首页布局：将替换当前设置。") }
                backup.personal?.let { p -> Text("个人内容：${p.entries.size} 项课程或活动、${p.styles.size} 门课程备注、${p.moves.size} 次调课、" +
                    "${p.rules.size} 天停补课、${p.tasks.size} 项待办、${p.countdowns.size} 个倒计时。相同项目会被替换，其余保留。") }
            }
        }, dismissButton = { TextButton({ incoming = null }) { Text("取消") } }, confirmButton = {
            TextButton({
                vm.restore(backup)
                incoming = null
            }) { Text("恢复") }
        })
    }
}

@Composable
internal fun DiagnosticsPage(scene: Scene, nav: Nav) {
    val context = LocalContext.current
    val account = scene.account
    Frame(Page.DIAGNOSTICS.title, nav.back) {
        Panel {
            Heading(if (account.periodic) "自动同步已开启，约每 6 小时一次" else if (!account.connected) "登录已过期，自动同步已暂停" else "自动同步已关闭")
            Caption(account.log.firstOrNull { it.background }?.let { "最近一次后台执行：${stamp(it.at)}，${it.problem?.message ?: "成功"}" }
                ?: "还没有后台执行记录。如果超过一天仍没有，请在系统设置中允许本应用后台运行。", Modifier.padding(top = 5.dp))
        }
        Group("最近记录") {
            if (account.log.isEmpty()) Caption("暂无记录。", Modifier.padding(16.dp))
            account.log.take(15).forEachIndexed { i, event ->
                if (i > 0) Line()
                ListRow(stamp(event.at), event.problem?.message.orEmpty(),
                    value = "${if (event.background) "后台" else "前台"}${if (event.problem == null) "成功" else "未完成"}")
            }
        }
        val report = remember(account) { diagnosticReport(account, BuildConfig.VERSION_NAME, Build.VERSION.SDK_INT) }
        Panel {
            Heading("诊断报告")
            Caption("下面就是分享的全部内容，不含学号、课程、成绩和服务器返回内容。", Modifier.padding(vertical = 6.dp))
            SelectionContainer { Text(report, Modifier.testTag("report"), fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp) }
            Button({ Files.shareText(context, report) }, Modifier.padding(top = 12.dp).fillMaxWidth(), shape = ButtonShape) { Text("分享报告") }
        }
    }
}

@Composable
internal fun WeatherCard(weather: Weather?, first: LocalTime?) {
    val links = LocalUriHandler.current
    Panel {
        if (weather == null) Caption("暂无天气数据，联网后会自动更新。") else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${weather.temperature.toInt()}°", style = type.displaySmall)
                Column(Modifier.padding(start = 14.dp)) {
                    Text("${weather.text}　${weather.low.toInt()}° ~ ${weather.high.toInt()}°", style = type.titleSmall)
                    Caption("明天 ${Weather.describe(weather.tomorrowCode)}，${weather.tomorrowLow.toInt()}° ~ ${weather.tomorrowHigh.toInt()}°")
                }
            }
            weather.advice(first).let { if (it.isNotBlank()) Text(it, Modifier.padding(top = 8.dp), style = type.bodyMedium) }
        }
        Text((if (weather == null) "" else "校区附近，${stamp(weather.at)} 更新。") + "天气数据来自 Open-Meteo.com（CC BY 4.0）",
            Modifier.padding(top = 8.dp).clip(CellShape).clickable { links.openUri("https://open-meteo.com/") }.padding(vertical = 6.dp),
            style = type.labelMedium, color = colors.onSurfaceVariant)
    }
}

/** An original snowball character. It reacts to the day but never blocks or sends anything. */
@Composable
internal fun PetCard(highlight: Highlight?, late: Int, motion: Boolean) {
    var pats by remember { mutableIntStateOf(0) }
    val bounce = if (motion) {
        val move = rememberInfiniteTransition(label = "pet")
        move.animateFloat(0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "bounce").value
    } else 0f
    val words = when {
        pats > 0 && pats % 3 == 0 -> "再摸就要化啦！"
        pats > 0 -> "嘿嘿，谢谢你。"
        late > 0 -> "还有 $late 项待办逾期了，先做一项吧。"
        highlight == null -> "今天没有别的安排了，好好休息。"
        highlight.active -> "嘘，${highlight.plan.title}正在进行。"
        else -> "接下来是${highlight.plan.title}，别忘了带东西。"
    }
    Panel(onClick = { pats++ }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val scarf = colors.primary
            Canvas(Modifier.size(64.dp).semantics { contentDescription = "雪团，点一下可以摸摸它" }) {
                val u = size.width / 64
                val lift = bounce * 3 * u
                drawCircle(Color(0xffd3dfec), 20 * u, Offset(32 * u, 43 * u - lift / 2))
                drawCircle(Color.White, 18.5f * u, Offset(32 * u, 43 * u - lift / 2))
                drawCircle(Color(0xffd3dfec), 14.5f * u, Offset(32 * u, 21 * u - lift))
                drawCircle(Color.White, 13.3f * u, Offset(32 * u, 21 * u - lift))
                for (x in listOf(27f, 37f)) drawCircle(Color(0xff16213a), 1.8f * u, Offset(x * u, 19 * u - lift))
                drawLine(Color(0xffff8a3d), Offset(32 * u, 23 * u - lift), Offset(38 * u, 24.5f * u - lift), 3 * u, StrokeCap.Round)
                drawRoundRect(scarf, Offset(20 * u, 30 * u - lift), Size(24 * u, 5 * u), CornerRadius(3 * u))
                drawRoundRect(scarf, Offset(37 * u, 31 * u - lift), Size(5 * u, 13 * u), CornerRadius(2 * u))
            }
            Text(words, Modifier.weight(1f), style = type.bodyLarge)
        }
    }
}
