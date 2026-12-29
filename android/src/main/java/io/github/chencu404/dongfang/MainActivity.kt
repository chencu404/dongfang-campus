package io.github.chencu404.dongfang

import android.app.UiModeManager
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.chencu404.dongfang.model.Task
import io.github.chencu404.dongfang.model.ThemeMode
import io.github.chencu404.dongfang.model.newId
import io.github.chencu404.dongfang.tools.Files
import io.github.chencu404.dongfang.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.chencu404.dongfang.data.syncHealth
import java.io.FileDescriptor
import java.io.PrintWriter

class MainActivity : ComponentActivity() {
    private val model: CampusViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by model.settings.collectAsStateWithLifecycle()
            LaunchedEffect(settings.mode) { announce(settings.mode) }
            DongfangTheme(settings) { CampusRoot(model) }
        }
        // After a rotation the same intent is delivered again, but it was already handled.
        if (savedInstanceState == null) receive(intent)
    }

    /** The system draws the first picture before the app runs. It has to know which brightness was chosen here. */
    private fun announce(mode: ThemeMode) {
        if (Build.VERSION.SDK_INT >= 31) getSystemService(UiModeManager::class.java).setApplicationNightMode(when (mode) {
            ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
            ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    /** Shared text or one file becomes a draft. Nothing is saved until the user confirms it. */
    private fun receive(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty().trim()
        val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            // Never read a private file of this app on behalf of another one.
            ?.takeIf { it.scheme == "content" && it.authority?.startsWith(packageName) != true }
        if (text.isEmpty() && uri == null) return
        lifecycleScope.launch {
            val file = uri?.let { withContext(Dispatchers.IO) { Files.attach(applicationContext, it) } }
            if (text.isEmpty() && file == null) return@launch model.notify("无法读取分享的文件")
            val title = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()?.ifEmpty { null }
                ?: text.lineSequence().firstOrNull()?.ifBlank { null } ?: file!!.name
            model.draft = Task(newId(), title.take(200), note = text.take(4000), files = listOfNotNull(file))
        }
    }

    // Only a privileged platform diagnostic call with this explicit argument can request the
    // preview's status. No query, identifier, value, count, timestamp or server text is exposed.
    override fun dump(prefix: String, fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) {
        if (BuildConfig.BUILD_TYPE == "preview" && args?.contains("--sync-health") == true) {
            writer.println(prefix + model.account.value.syncHealth())
            return
        }
        super.dump(prefix, fd, writer, args)
    }

    override fun onStart() {
        super.onStart()
        model.resume()
    }
}

@Composable
internal fun CampusRoot(vm: CampusViewModel) {
    val account by vm.account.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm) {
        vm.notifications.collectLatest { message ->
            var undone = false
            try {
                undone = snack.showSnackbar(message.text, if (message.undo == null) null else "撤销",
                    duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed
                if (undone) message.undo?.invoke()
            } finally {
                if (!undone) message.settled()
            }
        }
    }
    LaunchedEffect(account.issue, account.masked) {
        if (account.issue != null || account.masked == null) snack.currentSnackbarData?.dismiss()
    }
    val inDashboard = account.loaded && !account.locked &&
        (vm.sample || !vm.loggingIn && account.masked != null)
    val settings by vm.settings.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        if (settings.background && inDashboard) Background()
        Surface(Modifier.fillMaxSize(), color = if (settings.background && inDashboard) colors.background.copy(alpha = .72f) else colors.background) {
            when {
                !account.loaded -> Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                account.locked -> StorageError(vm)
                vm.sample -> Dashboard(vm, account, snack, sample = true)
                vm.loggingIn || account.masked == null -> LoginScreen(vm, account)
                else -> Dashboard(vm, account, snack, sample = false)
            }
        }
        if (!inDashboard) {
            ButtonShade()
            Messages(snack, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun Background() {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(Files.background(context).path)?.asImageBitmap() }
    }
    image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

@Composable
private fun StorageError(vm: CampusViewModel) {
    var clear by remember { mutableStateOf(false) }
    Column(Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("暂时无法读取本机教务数据", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        Text("请先解锁设备，然后重试。如果设备密钥已失效，可以清除本机记录后重新登录。")
        Spacer(Modifier.height(16.dp))
        Button(onClick = vm::resume) { Text("重试") }
        TextButton(onClick = { clear = true }) { Text("清除本机记录") }
    }
    if (clear) SignOutDialog({ clear = false }, { vm.logout() })
}
