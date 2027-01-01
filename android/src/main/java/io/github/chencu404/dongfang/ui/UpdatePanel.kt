package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.chencu404.dongfang.CampusViewModel
import io.github.chencu404.dongfang.tools.RELEASES

/** The newer version, or the answer that there is none. Downloading and installing is left to the browser and the system. */
@Composable
internal fun UpdateSheet(vm: CampusViewModel, automatic: Boolean, close: () -> Unit) {
    val state by vm.updates.state.collectAsStateWithLifecycle()
    val links = LocalUriHandler.current
    var browserMissing by remember { mutableStateOf(false) }
    val open = { link: String -> browserMissing = runCatching { links.openUri(link) }.isFailure }
    val release = state.available
    Sheet(if (release != null) "新版本 ${release.version}" else "检查更新", close, tag = "update", bottom = {
        if (release != null) {
            Button({ open(release.link) }, Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("download"), shape = ButtonShape) {
                Text(if (release.size > 0) "下载安装包（%.1f MB）".format(release.size / 1e6) else "打开下载页")
            }
            if (state.news != null) TextButton({ vm.updates.skip(release.version); close() },
                Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp).testTag("skip")) { Text("这个版本不再提醒") }
        } else if (vm.updateFailed) {
            Button({ vm.checkUpdate(true) }, Modifier.fillMaxWidth().heightIn(min = 50.dp), !vm.checkingUpdate, ButtonShape) { Text("重试") }
            TextButton({ open(RELEASES) }, Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp)) { Text("打开下载页") }
        }
    }) {
        when {
            release != null -> {
                Caption("当前版本 ${state.current}")
                for (note in release.notes) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("•", style = type.bodyLarge, color = colors.primary)
                    Text(note, style = type.bodyLarge)
                }
                if (release.notes.isEmpty()) Text("这次没有读到更新内容，可以在下载页查看。", style = type.bodyLarge)
                IconLine(Glyphs.Save, "下载后打开安装包，直接覆盖安装", "课表、待办和登录状态都会保留。请只安装从发布页下载的文件。")
            }
            vm.checkingUpdate -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text("正在检查…", style = type.bodyLarge)
            }
            vm.updateFailed -> Notice("暂时连不上 GitHub，请换个网络或稍后再试。", error = true)
            else -> IconLine(Glyphs.Check, "已是最新版本", "当前版本 ${state.current}")
        }
        if (browserMissing) Notice("没有找到浏览器，请手动访问 github.com/chencu404/dongfang-campus。", error = true)
        HorizontalDivider(color = colors.outlineVariant)
        SwitchRow("自动检查更新", automatic, "打开应用时检查，每天最多一次。只访问 GitHub，不发送学号和教务数据", "autoUpdate") { on ->
            vm.configure { it.copy(updates = on) }
        }
    }
}
