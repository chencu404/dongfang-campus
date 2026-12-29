package io.github.chencu404.dongfang.data

import io.github.chencu404.dongfang.model.Report
import io.github.chencu404.dongfang.model.ReportKind

// Only fixed status names from this app. Never include a raw exception or a data model here.
internal fun AccountView.syncHealth(): String {
    fun state(report: Report?): String = when {
        report == null -> "PENDING"
        report.issue != null -> report.issue.name
        report.updated <= 0L -> "PENDING"
        report.empty -> "EMPTY"
        else -> "OK"
    }
    val lifecycle = when {
        !loaded -> "LOADING"
        locked -> "LOCKED"
        busy -> "BUSY"
        !connected -> "OFFLINE"
        else -> "READY"
    }
    val schedule = issue?.name ?: if (pending != null) "REDUCED" else if (updated > 0L) "OK" else "PENDING"
    val grades = state(report(ReportKind.GRADES))
    val exams = state(report(ReportKind.EXAMS))
    return "CampusSync $lifecycle timetable=$schedule grades=$grades exams=$exams"
}
