package io.github.chencu404.dongfang

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.chencu404.dongfang.ui.*
import kotlinx.coroutines.flow.collectLatest
import io.github.chencu404.dongfang.data.syncHealth
import java.io.FileDescriptor
import java.io.PrintWriter

class MainActivity : ComponentActivity() {
    private val model: CampusViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { DongfangTheme { CampusRoot(model) } }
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
    LaunchedEffect(vm) { vm.notifications.collectLatest { snack.showSnackbar(it) } }
    LaunchedEffect(account.issue, account.masked) {
        if (account.issue != null || account.masked == null) snack.currentSnackbarData?.dismiss()
    }
    val inDashboard = account.loaded && !account.locked &&
        (vm.sample || !vm.loggingIn && account.masked != null)
    Box(Modifier.fillMaxSize()) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            when {
                !account.loaded -> Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                account.locked -> StorageError(vm)
                vm.sample -> Dashboard(vm, account, snack, sample = true)
                vm.loggingIn || account.masked == null -> LoginScreen(vm, account)
                else -> Dashboard(vm, account, snack, sample = false)
            }
        }
        if (!inDashboard) SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
            .padding(bottom = 84.dp).imePadding())
    }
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
