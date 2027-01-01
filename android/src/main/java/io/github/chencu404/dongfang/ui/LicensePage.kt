package io.github.chencu404.dongfang.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.chencu404.dongfang.R

internal enum class License(val title: String, val text: Int) {
    GPL("GNU GPL 3.0", R.raw.license_gpl),
    APACHE("Apache License 2.0", R.raw.license_apache),
    MIT("MIT License（jsoup）", R.raw.license_mit_jsoup)
}

private const val SOURCE = "https://github.com/chencu404/dongfang-campus"
/** Everything inside the installed package, as listed in NOTICE.md. */
private val parts = listOf(
    Triple("AndroidX 与 Jetpack Compose", "The Android Open Source Project", License.APACHE),
    Triple("Kotlin 与 kotlinx", "JetBrains s.r.o. 及贡献者", License.APACHE),
    Triple("OkHttp 与 Okio", "Square, Inc.", License.APACHE),
    Triple("ZXing Core", "ZXing authors", License.APACHE),
    Triple("Guava ListenableFuture", "The Guava Authors", License.APACHE),
    Triple("JSpecify", "The JSpecify Authors", License.APACHE),
    Triple("jsoup", "Jonathan Hedley", License.MIT))

/** License texts come with fixed line breaks for 80 columns. A phone needs its own. */
internal fun paragraphs(text: String): List<String> = text.replace("\r\n", "\n").split(Regex("\n\\s*\n"))
    .map { block -> block.lines().joinToString(" ") { it.trim() }.trim() }.filter { it.isNotEmpty() }

@Composable
internal fun LicensePage(nav: Nav) {
    var shown by rememberSaveable { mutableStateOf<License?>(null) }
    val license = shown
    if (license != null) {
        BackHandler { shown = null }
        val context = LocalContext.current
        val text = remember(license) { paragraphs(context.resources.openRawResource(license.text).bufferedReader().use { it.readText() }) }
        return Frame(license.title, { shown = null }, scroll = null) {
            LazyColumn(Modifier.align(Alignment.CenterHorizontally).widthIn(max = PageWidth).testTag("licenseText"),
                contentPadding = PaddingValues(20.dp, 6.dp, 20.dp, 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(text) { Text(it, style = type.bodyMedium) }
            }
        }
    }
    val links = LocalUriHandler.current
    Frame(Page.LICENSES.title, nav.back) {
        Group("东方晓课 Eastlight") {
            Caption("Copyright (C) 2026–2027 chencu404。程序代码以 GNU GPL 3.0 发布，可以使用、学习、修改和分发，分发时需要同样提供源码。程序按现状提供，不附带任何担保。",
                Modifier.padding(16.dp, 12.dp))
            Line()
            ListRow("许可证全文", value = License.GPL.title, tag = "licenseGPL", onClick = { shown = License.GPL })
            Line()
            ListRow("查看源代码", "github.com/chencu404/dongfang-campus", onClick = { runCatching { links.openUri(SOURCE) } })
        }
        Remark("应用形象、图标和校园背景不随代码授权。学校名称和校徽的权利属于学校。")
        Group("使用的开源组件") {
            for ((name, owner, terms) in parts) {
                ListRow(name, owner, value = if (terms == License.MIT) "MIT" else "Apache-2.0", tag = "license$name", onClick = { shown = terms })
                Line()
            }
            ListRow("Public Suffix List", "Mozilla 及贡献者，随 OkHttp 附带", value = "MPL-2.0",
                onClick = { runCatching { links.openUri("https://publicsuffix.org/") } })
        }
    }
}
