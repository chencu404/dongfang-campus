package io.github.chencu404.dongfang.tools

import io.github.chencu404.dongfang.model.*
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

internal data class IcsOptions(val teacher: Boolean = true, val exams: Boolean = true, val personal: Boolean = false)

/** One event per real session, so odd weeks, holidays and single moves need no recurrence rules. */
internal fun Timetable.toIcs(exams: List<Sitting>, personal: Personal, options: IcsOptions, now: LocalDateTime): String {
    val stamp = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
    fun utc(time: LocalDateTime) = time.atZone(beijing).withZoneSameInstant(ZoneOffset.UTC).format(stamp)
    val lines = mutableListOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//DongfangCampus//CN", "CALSCALE:GREGORIAN",
        "X-WR-CALNAME:东方课表", "X-WR-TIMEZONE:Asia/Shanghai")
    fun event(title: String, date: LocalDate, begin: LocalTime, end: LocalTime, place: String, note: String) {
        val id = MessageDigest.getInstance("SHA-256").digest("$title|$date|$begin|$end|$place".toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }
        lines += listOf("BEGIN:VEVENT", "UID:$id@dongfang-campus", "DTSTAMP:${utc(now)}",
            "DTSTART:${utc(date.atTime(begin))}", "DTEND:${utc(date.atTime(end))}", "SUMMARY:${escape(title)}")
        if (place.isNotBlank()) lines += "LOCATION:${escape(place)}"
        if (note.isNotBlank()) lines += "DESCRIPTION:${escape(note)}"
        lines += "END:VEVENT"
    }
    val range = span(exams.map { it.date } + personal.days())
    var day = term.date(range.first, 1)
    val last = term.date(range.last, 7)
    while (day <= last) {
        for (plan in agenda(day, if (options.exams) exams else emptyList(), personal)) when (plan) {
            is Lesson -> if (plan.entry == null || options.personal) event(plan.title, day, plan.begin, plan.end,
                plan.course.room, if (options.teacher) plan.course.teacher else "")
            is Event -> if (options.personal) event(plan.title, day, plan.begin, plan.end, plan.entry.place, "")
            // The seat number is left out. An exam without a full time cannot become a calendar event.
            is Sitting -> if (plan.begin != null && plan.end != null)
                event("考试：${plan.title}", day, plan.begin, plan.end, plan.exam.room, "")
        }
        day = day.plusDays(1)
    }
    lines += "END:VCALENDAR"
    return lines.joinToString("") { fold(it) + "\r\n" }
}

private fun escape(text: String) = text.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
    .replace("\r\n", "\\n").replace("\n", "\\n")

/** RFC 5545 limits a line to 75 octets, and a multi-byte character must not be split. */
private fun fold(line: String): String {
    val out = StringBuilder()
    var size = 0
    var i = 0
    while (i < line.length) {
        val point = line.codePointAt(i)
        val text = String(Character.toChars(point))
        val bytes = text.toByteArray().size
        if (size + bytes > 75) { out.append("\r\n "); size = 1 }
        out.append(text)
        size += bytes
        i += text.length
    }
    return out.toString()
}
