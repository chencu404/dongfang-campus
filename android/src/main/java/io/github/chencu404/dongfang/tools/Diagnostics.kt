package io.github.chencu404.dongfang.tools

import io.github.chencu404.dongfang.data.AccountView
import io.github.chencu404.dongfang.data.syncHealth
import io.github.chencu404.dongfang.model.beijing
import java.time.Instant
import java.time.format.DateTimeFormatter

/** Contains fixed status codes and times only. The user reads the same text before sharing it. */
internal fun diagnosticReport(account: AccountView, version: String, android: Int): String {
    val time = DateTimeFormatter.ofPattern("MM-dd HH:mm")
    fun at(value: Long) = if (value <= 0) "从未" else Instant.ofEpochMilli(value).atZone(beijing).format(time)
    return buildString {
        appendLine("东方课表诊断报告")
        appendLine("应用版本 $version，Android API $android")
        appendLine(account.syncHealth())
        appendLine("自动同步 ${if (account.periodic) "开启" else "关闭"}，保持登录 ${if (account.kept) "开启" else "关闭"}，课表更新于 ${at(account.updated)}")
        appendLine("最近同步（北京时间）")
        if (account.log.isEmpty()) appendLine("暂无记录")
        for (event in account.log) {
            appendLine("${at(event.at)} ${if (event.background) "后台" else "前台"} ${event.problem?.name ?: "OK"}")
        }
    }.trimEnd()
}
