package io.github.chencu404.dongfang.ui

import android.graphics.BitmapFactory
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.CampusViewModel
import io.github.chencu404.dongfang.data.AccountView
import io.github.chencu404.dongfang.data.Stage
import io.github.chencu404.dongfang.portal.SCHOOL_LOGIN

@Composable
internal fun LoginScreen(vm: CampusViewModel, account: AccountView) {
    val dark = isSystemInDarkTheme()
    val window = LocalActivity.current?.window
    val focus = LocalFocusManager.current
    val relogin = account.masked != null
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
                !student.trim().matches(Regex("""[a-zA-Z0-9_-]{3,32}""")) -> "请输入本人学号。"
                password.isEmpty() -> "请输入教务系统密码。"
                vm.challenge != null && code.isBlank() -> "请填写图片中的验证码。"
                else -> null
            }
            if (inputError == null) {
                focus.clearFocus()
                vm.login(student, password.toCharArray(), code, automatic)
                showPassword = false
                password = ""
                code = ""
            }
        }
    }
    val sky = if (dark) listOf(Color(0xff192831), Color(0xff263d48), colors.background)
        else listOf(Color(0xfffff7e9), Color(0xffffe1bd), colors.background)
    Box(Modifier.fillMaxSize().background(colors.background)) {
        Box(Modifier.fillMaxWidth().height(365.dp).background(Brush.verticalGradient(sky)))
        Column(Modifier.align(Alignment.TopCenter).widthIn(max = 520.dp).fillMaxHeight()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
            .imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 23.dp, end = 14.dp, top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                if (relogin) {
                    TextButton(onClick = { vm.cancelLogin() }, enabled = !busy) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, Modifier.size(18.dp))
                        Text(" 返回课表")
                    }
                } else Brand()
                TextButton(onClick = { help = true }) {
                    Icon(Icons.Outlined.Info, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("登录帮助", fontSize = 13.sp)
                }
            }
            CampusScene(Modifier.fillMaxWidth().aspectRatio(390f / 172f))
            Surface(Modifier.fillMaxWidth().padding(horizontal = 17.dp), shape = RoundedCornerShape(26.dp),
                color = colors.surface, shadowElevation = 1.dp) {
                Column(Modifier.padding(horizontal = 21.dp, vertical = 22.dp)) {
                    Text(if (relogin) "重新登录" else "教务登录",
                        fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(5.dp))
                    Text(if (relogin) "使用原账号 ${account.masked} 继续同步" else "同步个人课表、成绩与考试安排",
                        fontSize = 14.sp, color = colors.onSurfaceVariant, lineHeight = 21.sp)
                    Spacer(Modifier.height(18.dp))
                    val boxColors = OutlinedTextFieldDefaults.colors(
                        unfocusedBorderColor = colors.outlineVariant, focusedBorderColor = colors.primary,
                        unfocusedContainerColor = colors.surfaceVariant, focusedContainerColor = colors.surface,
                        unfocusedPlaceholderColor = colors.onSurfaceVariant)
                    OutlinedTextField(
                        student, { if (it.length <= 32) student = it.trim(); inputError = null },
                        Modifier.fillMaxWidth().testTag("student"), singleLine = true, enabled = !busy,
                        placeholder = { Text("学号") }, leadingIcon = { Icon(Icons.Outlined.Person, "学号") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii,
                            autoCorrectEnabled = false, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
                        shape = ButtonShape, colors = boxColors
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        password, { if (it.length <= 128) password = it; inputError = null },
                        Modifier.fillMaxWidth().testTag("password"), singleLine = true, enabled = !busy,
                        placeholder = { Text("教务密码") }, leadingIcon = { Icon(Icons.Outlined.Lock, "教务密码") },
                        trailingIcon = {
                            TextButton(onClick = { showPassword = !showPassword }, enabled = !busy) {
                                Text(if (showPassword) "隐藏" else "显示", fontSize = 13.sp)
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
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(code, { code = it.take(16) }, Modifier.weight(1f).testTag("captcha"),
                                enabled = !busy, singleLine = true, shape = ButtonShape, colors = boxColors,
                                placeholder = { Text("验证码") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii,
                                    autoCorrectEnabled = false, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { submit() }))
                            val bitmap = remember(image) {
                                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                BitmapFactory.decodeByteArray(image, 0, image.size, bounds)
                                if (bounds.outWidth in 1..1500 && bounds.outHeight in 1..600)
                                    BitmapFactory.decodeByteArray(image, 0, image.size)?.asImageBitmap() else null
                            }
                            Column(Modifier.clickable(enabled = !busy, onClick = vm::refreshCode),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                if (bitmap != null) Image(bitmap, "学校验证码", Modifier.size(110.dp, 44.dp))
                                Text("换一张", fontSize = 12.sp, color = colors.primary)
                            }
                        }
                    }
                    val problem = inputError ?: vm.loginError?.message
                    if (!problem.isNullOrBlank() && !vm.sending) {
                        Spacer(Modifier.height(12.dp))
                        Notice(problem, error = true)
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("自动同步教务数据", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("登录有效时定期更新", color = colors.onSurfaceVariant, fontSize = 12.sp)
                        }
                        Switch(checked = automatic, onCheckedChange = { automatic = it },
                            enabled = !busy, modifier = Modifier.testTag("automatic"))
                    }
                    Button(onClick = submit,
                        Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("submit"),
                        enabled = !busy, shape = ButtonShape) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(when {
                            account.stage == Stage.SYNC -> "  正在获取课表…"
                            account.stage == Stage.GRADES -> "  正在查询成绩…"
                            account.stage == Stage.EXAMS -> "  正在查询考试…"
                            vm.updatingCode -> "  更新验证码…"
                            vm.sending -> "  正在登录…"
                            else -> "登录并同步"
                        }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        if (!busy) {
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(19.dp))
                        }
                    }
                    Spacer(Modifier.height(15.dp))
                    Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, null, Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                        Spacer(Modifier.width(5.dp))
                        Text("直连学校教务系统 · 不保存密码", fontSize = 12.sp, color = colors.onSurfaceVariant)
                    }
                }
            }
            if (!relogin) {
                TextButton(onClick = { vm.cancelLogin(preview = true) }, enabled = !busy,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 12.dp)
                        .testTag("preview")) {
                    Icon(Icons.Outlined.DateRange, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("先看示例课表", fontWeight = FontWeight.Medium)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
    if (help) LoginHelp { help = false }
}

@Composable
internal fun LoginHelp(close: () -> Unit) {
    val handler = LocalUriHandler.current
    var error by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = close, title = { Text("登录帮助") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("使用黑龙江东方学院教务系统的学号和密码。忘记密码、需要短信确认或账号受限时，请在学校官方入口处理。")
            Text("东方课表是独立第三方应用。登录信息通过 HTTPS 直接发送至 jw.hljeu.edu.cn，不会保存密码。课表、成绩、考试与会话加密存放在本机，退出后清除。")
            Text("登录成功后立即同步课表和本学期成绩、考试安排。开启自动同步后，每隔约 6 小时尝试更新，实际时间由系统安排。登录过期时可继续离线查看已同步数据。")
            if (error) Text("未找到浏览器，请手动访问 jw.hljeu.edu.cn。", color = colors.error)
        }
    }, confirmButton = { TextButton(onClick = close) { Text("知道了") } },
        dismissButton = { TextButton(onClick = {
            runCatching { handler.openUri(SCHOOL_LOGIN) }.onFailure { error = true }
        }) { Text("学校教务入口") } })
}
