package io.github.chencu404.dongfang.ui

import android.graphics.BitmapFactory
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.chencu404.dongfang.CampusViewModel
import io.github.chencu404.dongfang.data.AccountView
import io.github.chencu404.dongfang.data.Stage
import io.github.chencu404.dongfang.model.Problem
import io.github.chencu404.dongfang.model.beijing
import io.github.chencu404.dongfang.portal.SCHOOL_LOGIN
import java.time.LocalDateTime

@Composable
internal fun LoginScreen(vm: CampusViewModel, account: AccountView) {
    val window = LocalActivity.current?.window
    val focus = LocalFocusManager.current
    val relogin = account.masked != null
    // With a saved password only the code is missing, unless the student prefers to type everything again.
    var typing by remember { mutableStateOf(vm.keepWanted) }
    val saved = relogin && account.kept && !typing
    var keep by remember { mutableStateOf(vm.keepWanted || account.kept || account.issue == Problem.SAVED_LOGIN) }
    var student by remember { mutableStateOf("") }
    // In-memory composable state only. Passwords and codes must not survive process recreation.
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var code by remember(vm.challenge) { mutableStateOf("") }
    var automatic by remember { mutableStateOf(account.automatic) }
    var help by remember { mutableStateOf(false) }
    var inputError by remember { mutableStateOf<String?>(null) }
    val protected = student.isNotEmpty() || password.isNotEmpty() || code.isNotEmpty() || vm.sending
    DisposableEffect(window, protected) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val added = protected && window != null && window.attributes.flags and flag == 0
        if (added) window?.addFlags(flag)
        onDispose { if (added) window?.clearFlags(flag) }
    }
    val busy = vm.sending || vm.updatingCode
    BackHandler(relogin || busy) { if (!busy) vm.cancelLogin() }
    val submit = {
        if (!busy) {
            inputError = when {
                saved -> if (vm.challenge != null && code.isBlank()) "请填写图片中的验证码。" else null
                !student.trim().matches(Regex("""[a-zA-Z0-9_-]{3,32}""")) -> "请输入本人学号。"
                password.isEmpty() -> "请输入教务系统密码。"
                vm.challenge != null && code.isBlank() -> "请填写图片中的验证码。"
                else -> null
            }
            if (inputError == null) {
                focus.clearFocus()
                if (saved) vm.loginSaved(code) else vm.login(student, password.toCharArray(), code, automatic, keep)
                showPassword = false
                password = ""
                code = ""
            }
        }
    }
    val scroll = rememberScrollState()
    val space = windowSize()
    // A window on its side shows the campus and the form next to each other, so that the button needs no scrolling.
    val split = space.width >= 640.dp && space.width > space.height
    val low = !split && space.height < 480.dp
    val now = remember { LocalDateTime.now(beijing) }
    LightStatusIcons(split || !low && scroll.value < 200)

    @Composable
    fun Greeting(modifier: Modifier, figure: Dp) = CompositionLocalProvider(LocalContentColor provides if (low) colors.onBackground else Color.White) {
        Column(modifier) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                if (relogin) IconButton({ vm.cancelLogin() }, enabled = !busy) { Icon(Glyphs.Back, "返回课表") }
                Spacer(Modifier.weight(1f))
                TextButton({ help = true }, colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)) { Text("登录帮助") }
            }
            if (low) Heading("东方课表", Modifier.padding(start = 24.dp, bottom = 6.dp))
            else Row(Modifier.padding(start = 24.dp).then(if (split) Modifier.weight(1f) else Modifier.heightIn(min = 244.dp).height(IntrinsicSize.Min))) {
                // The space below keeps the white text off the snow.
                Column(Modifier.weight(1f).padding(top = 4.dp, bottom = 70.dp)) {
                    Text("东方课表", style = type.displaySmall, maxLines = 1, softWrap = false)
                    Text("黑龙江东方学院\n课表、成绩和考试", Modifier.padding(top = 4.dp), style = type.bodyMedium)
                }
                // The character stands in the snow, in front of the campus.
                Greeter(figure, Modifier.align(Alignment.Bottom).padding(end = 10.dp))
            }
        }
    }

    @Composable
    fun Form(modifier: Modifier, arrangement: Arrangement.Vertical = Arrangement.Top) = Column(modifier, arrangement) {
        Text(if (relogin) "重新登录" else "用教务账号登录", style = type.titleLarge)
        Text(when {
            saved -> "使用 ${account.masked} 和已保存的密码"
            vm.keepWanted -> "使用原账号 ${account.masked}，输入一次密码即可"
            relogin -> "使用原账号 ${account.masked} 继续同步"
            keep -> "密码只发给学校教务系统，并加密存在本机。"
            else -> "密码只发给学校教务系统，不会保存。"
        }, Modifier.padding(top = 3.dp),
            style = type.bodyMedium, color = colors.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        val boxColors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = colors.outlineVariant, focusedBorderColor = colors.primary,
            unfocusedContainerColor = colors.surface, focusedContainerColor = colors.surface, disabledContainerColor = colors.surface,
            unfocusedLabelColor = colors.onSurfaceVariant)
        if (!saved) OutlinedTextField(
            student, { if (it.length <= 32) student = it.trim(); inputError = null },
            Modifier.fillMaxWidth().testTag("student"), singleLine = true, enabled = !busy,
            label = { Text("学号") }, leadingIcon = { Icon(Glyphs.Mine, null) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii,
                autoCorrectEnabled = false, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
            shape = ButtonShape, colors = boxColors
        )
        if (!saved) Spacer(Modifier.height(8.dp))
        if (!saved) OutlinedTextField(
            password, { if (it.length <= 128) password = it; inputError = null },
            Modifier.fillMaxWidth().testTag("password"), singleLine = true, enabled = !busy,
            label = { Text("教务密码") }, leadingIcon = { Icon(Glyphs.Lock, null) },
            trailingIcon = {
                IconButton({ showPassword = !showPassword }, enabled = !busy) {
                    Icon(if (showPassword) Glyphs.Eye else Glyphs.EyeOff, if (showPassword) "隐藏密码" else "显示密码")
                }
            },
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false,
                imeAction = if (vm.challenge == null) ImeAction.Done else ImeAction.Next),
            keyboardActions = KeyboardActions(
                onDone = { submit() }, onNext = { focus.moveFocus(FocusDirection.Down) }),
            shape = ButtonShape, colors = boxColors
        )
        vm.challenge?.let { image ->
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(code, { code = it.take(16) }, Modifier.weight(1f).testTag("captcha"),
                    enabled = !busy, singleLine = true, shape = ButtonShape, colors = boxColors,
                    label = { Text("验证码") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii,
                        autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }))
                val bitmap = remember(image) {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(image, 0, image.size, bounds)
                    if (bounds.outWidth in 1..1500 && bounds.outHeight in 1..600)
                        BitmapFactory.decodeByteArray(image, 0, image.size)?.asImageBitmap() else null
                }
                Column(Modifier.clip(CellShape).clickable(enabled = !busy, onClick = vm::refreshCode).padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if (bitmap != null) Image(bitmap, "学校验证码", Modifier.size(110.dp, 44.dp))
                    Text("换一张", style = type.labelMedium, color = colors.primary)
                }
            }
        }
        val problem = inputError ?: vm.loginError?.message
        if (!problem.isNullOrBlank() && !vm.sending) {
            Spacer(Modifier.height(12.dp))
            Notice(problem, error = true)
        }
        if (!saved) {
            SwitchRow("保持登录", keep, "登录过期后自动重新登录，密码加密存在本机", "keep", enabled = !busy) { keep = it }
            SwitchRow("自动同步", automatic, "约每 6 小时更新一次", "automatic", enabled = !busy) { automatic = it }
        } else Spacer(Modifier.height(12.dp))
        Button(submit, Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 54.dp).testTag("submit"), !busy, ButtonShape) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(18.dp), LocalContentColor.current, 2.dp)
                Spacer(Modifier.width(10.dp))
            }
            Text(when {
                account.stage == Stage.SYNC -> "正在获取课表…"
                account.stage == Stage.GRADES -> "正在查询成绩…"
                account.stage == Stage.EXAMS -> "正在查询考试…"
                vm.updatingCode -> "正在更新验证码…"
                vm.sending -> "正在登录…"
                else -> "登录并同步"
            }, style = type.titleMedium)
        }
        if (saved) TextButton({ typing = true }, Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 48.dp).testTag("retype"), !busy) {
            Text("重新输入学号和密码", style = type.titleSmall)
        }
        if (!relogin) TextButton({ vm.cancelLogin(preview = true) }, Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 48.dp).testTag("preview"), !busy) {
            Text("先看示例课表", style = type.titleSmall)
        }
        Caption("独立开发，不是学校官方应用。", Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp))
    }

    if (split) Box(Modifier.fillMaxSize()) {
        val panel = minOf(space.width * .5f, 440.dp)
        CampusScene(now, Modifier.matchParentSize().bottomInset(), company = true, aside = panel)
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight().bottomInset()) {
                Greeting(Modifier.fillMaxSize().edges(WindowInsetsSides.Start + WindowInsetsSides.Top),
                    minOf(space.height * .62f, (space.width - panel) * .62f, 420.dp))
                SnowBank(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(22.dp))
            }
            // Below the status bar, whose icons are white because of the sky.
            Surface(Modifier.width(panel).fillMaxHeight().statusBarsPadding(), RoundedCornerShape(topStart = 28.dp), colors.background) {
                Form(Modifier.fillMaxSize().edges(WindowInsetsSides.End).imePadding().verticalScroll(scroll).navigationBarsPadding()
                    .padding(horizontal = 28.dp, vertical = 16.dp), Arrangement.Center)
            }
        }
    } else Column(Modifier.fillMaxSize().edges().imePadding().verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth()) {
            if (!low) CampusScene(now, Modifier.matchParentSize(), company = true)
            Greeting(Modifier.align(Alignment.TopCenter).widthIn(max = 520.dp).fillMaxWidth().edges(WindowInsetsSides.Top), 232.dp)
            if (!low) SnowBank(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(22.dp))
        }
        Form(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 18.dp))
    }
    if (help) LoginHelp { help = false }
}

@Composable
internal fun LoginHelp(close: () -> Unit) {
    val handler = LocalUriHandler.current
    var error by remember { mutableStateOf(false) }
    Sheet("登录帮助", close, bottom = {
        Button({ runCatching { handler.openUri(SCHOOL_LOGIN) }.onFailure { error = true } }, Modifier.fillMaxWidth().heightIn(min = 50.dp),
            shape = ButtonShape) { Text("打开学校教务入口") }
    }) {
        IconLine(Glyphs.Mine, "使用教务系统的学号和密码", "忘记密码、需要短信确认或账号受限时，请在学校官方入口处理。")
        IconLine(Glyphs.Lock, "密码默认不保存", "东方课表是独立第三方应用。登录信息通过 HTTPS 直接发送至 jw.hljeu.edu.cn。打开“保持登录”后，密码会加密存放在本机。课表、成绩、考试与会话加密存放在本机，退出后清除。")
        IconLine(Glyphs.Sync, "登录后立即同步", "开启自动同步后每隔约 6 小时尝试更新，实际时间由系统安排。登录过期时可继续离线查看已同步的数据。打开“保持登录”后会自动重新登录，遇到验证码时仍需要你填写。")
        if (error) Notice("未找到浏览器，请手动访问 jw.hljeu.edu.cn。", error = true)
    }
}
