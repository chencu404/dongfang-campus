package io.github.chencu404.dongfang

import io.github.chencu404.dongfang.data.*
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.tools.*
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class InsightsTest {
    private val term = Term.defaultFor(2026, 1)
    private val algebra = Course("代数", 1, 1, 2, listOf(1, 3, 5), "主楼 101", "甲")
    private val evening = Course("物理", 2, 9, 10, listOf(1, 2), "主楼 102", "乙")
    private val table = Timetable(term, listOf(algebra, evening))
    private val now: LocalDateTime = term.date(3, 1).atTime(9, 0)

    @After fun reset() { Periods.custom = null }

    @Test fun statisticsFollowHolidaysAndHiddenCourses() {
        val stats = table.stats(Personal(), now)
        assertEquals(5, stats.total)
        assertEquals(3, stats.finished) // The class at 08:00 is still running at 09:00.
        assertEquals(CourseProgress("代数", 3, 1), stats.courses.first())
        assertEquals(3, stats.early)
        assertEquals(2, stats.evening)
        assertEquals(10, stats.hours)
        val off = Personal(rules = listOf(DayRule(term.date(5, 1).toString())), styles = mapOf("物理" to Style(hidden = true)))
        assertEquals(listOf(CourseProgress("代数", 2, 1)), table.stats(off, now).courses)
    }

    @Test fun briefingUpcomingAndRanges() {
        val today = now.toLocalDate()
        val exam = listOf(Exam("英语", "${today.plusDays(3)} 09:00-10:00")).sittings()
        val tasks = listOf(Task("a", "作业", due = "$today"), Task("b", "旧", due = "${today.minusDays(1)}"))
        assertEquals(listOf("今天 1 节课，08:00 开始，09:35 结束", "英语考试还有 3 天", "今天截止：作业", "有 1 项待办已逾期"),
            briefing(now, table.agenda(today, exam), exam, tasks))
        assertTrue(briefing(now, emptyList(), emptyList(), emptyList()).isEmpty())
        val next = upcoming(today, Personal(countdowns = listOf(Countdown("c", "回家", "${today.plusDays(1)}"))), exam, table)
        assertEquals(listOf("回家", "英语考试"), next.take(2).map { it.title })
        assertEquals("1–2、5 节", sectionRanges(listOf(1, 2, 5)))
        assertEquals("无", sectionRanges(emptyList()))
        assertEquals((3..10).toList(), commonFree(listOf(table), term.date(3, 1))[1])
        assertEquals((1..10).toList(), commonFree(listOf(table), term.date(3, 1))[2])
    }

    @Test fun publicHolidaysMatchTheNotice() {
        assertEquals(listOf(3, 9, 3, 5, 1, 1, 7), holidays.map { it.days.size })
        assertTrue(holidays.flatMap { it.workdays }.all { it.dayOfWeek.value >= 6 })
        assertEquals(5, holidays.sumOf { it.workdays.size })
    }

    @Test fun searchNeverReturnsScores() {
        val t = StudyTerm(2026, 1)
        val reports = listOf(Report(ReportKind.GRADES, t, grades = listOf(Grade("代数", "59"))),
            Report(ReportKind.EXAMS, t, exams = listOf(Exam("代数", "待定", "机房"))))
        val hits = search("代数", table, Personal(tasks = listOf(Task("t", "代数作业"))), reports, listOf("搜索" to "SEARCH"))
        assertEquals(setOf(HitKind.COURSE, HitKind.EXAM, HitKind.TASK, HitKind.GRADE), hits.map { it.kind }.toSet())
        assertTrue(hits.none { it.toString().contains("59") })
        assertEquals("物理", search("乙", table, Personal(), reports, emptyList()).single().title)
        assertTrue(search("  ", table, Personal(), reports, emptyList()).isEmpty())
    }

    @Test fun calendarFileUsesUtcRealSessionsAndFolding() {
        val exam = listOf(Exam("英语", "2027-01-05 08:30-10:30", "主楼, 201", "18"), Exam("化学", "2027-01-06")).sittings()
        val personal = Personal().with(Move("m", "代数", 1, 2, term.date(3, 1).toString(), term.date(3, 3).toString(), 5, 6))
        val ics = table.toIcs(exam, personal, IcsOptions(), now)
        assertEquals(6, Regex("BEGIN:VEVENT").findAll(ics).count())
        assertTrue(ics.contains("DTSTART:20260824T000000Z"))
        assertTrue(ics.contains("DTSTART:${term.date(3, 3).toString().replace("-", "")}T051000Z"))
        assertFalse(ics.contains("DTSTART:${term.date(3, 1).toString().replace("-", "")}T000000Z"))
        assertTrue(ics.contains("LOCATION:主楼\\, 201"))
        assertFalse(ics.contains("18\r\n"))
        assertFalse(table.toIcs(exam, personal, IcsOptions(teacher = false), now).contains("DESCRIPTION"))
        val long = Timetable(term, listOf(algebra.copy(name = "很长的课程名称".repeat(15))))
        val text = long.toIcs(emptyList(), Personal(), IcsOptions(), now)
        assertTrue(text.split("\r\n").all { it.toByteArray().size <= 75 })
        assertTrue(text.replace("\r\n ", "").contains("很长的课程名称".repeat(15)))
    }

    @Test fun sharedCodesHideChosenFieldsAndRejectDamage() {
        val code = ShareCode.encode("小明", table, ShareOptions(names = false, rooms = false))
        val friend = ShareCode.decode("来自好友：$code")!!
        assertEquals(setOf("有课"), friend.table.courses.map { it.name }.toSet())
        assertTrue(friend.table.courses.all { it.room.isEmpty() && it.teacher.isEmpty() })
        assertNull(ShareCode.decode(code.dropLast(12)))
        assertNull(ShareCode.decode("DFKB1:AAAA"))
        assertNull(ShareCode.decode("你好"))
        // A small file that expands enormously is refused.
        val bomb = java.io.ByteArrayOutputStream().also { out ->
            java.util.zip.GZIPOutputStream(out).use { it.write(ByteArray(5_000_000) { ' '.code.toByte() }) }
        }
        assertNull(ShareCode.decode("DFKB1:" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bomb.toByteArray())))
    }

    @Test fun backupsMergeWithoutLosingLocalItems() {
        val file = Attachment("f", "照片", "image/png")
        val local = Personal(tasks = listOf(Task("a", "旧标题", files = listOf(file)), Task("b", "本机")),
            friends = listOf(Friend("x", "小明", table)))
        val text = BackupCode.encode(Settings(accent = Accent.LAKE), local.copy(tasks = listOf(Task("a", "新标题", files = listOf(file)))))
        assertFalse(text.contains("小明") || text.contains("照片"))
        val backup = BackupCode.decode(text)!!
        assertEquals(Accent.LAKE, backup.settings!!.accent)
        val merged = BackupCode.merge(local, backup.personal!!)
        assertEquals(setOf("新标题", "本机"), merged.tasks.map { it.title }.toSet())
        assertEquals(listOf(file), merged.tasks.first { it.id == "a" }.files)
        assertEquals(1, merged.friends.size)
        assertNull(BackupCode.decode(BackupCode.encode(Settings(), null)).let { it!!.personal })
        for (bad in listOf("{}", "x", """{"version":2,"settings":{}}""", """{"version":1,"personal":{"entries":[{"id":"1"}]}}""")) {
            assertNull(bad, BackupCode.decode(bad))
        }
    }

    @Test fun settingsKeepNewModulesAndRejectBrokenTimes() {
        var saved: String? = """{"order":["AGENDA","HERO"],"accent":"NOT_YET_KNOWN","plan":"WINTER"}"""
        val repo = SettingsRepository({ saved }, { saved = it })
        assertEquals(Accent.EMBLEM, repo.state.value.accent)
        assertEquals(listOf(Module.AGENDA, Module.HERO, Module.CALENDAR), repo.state.value.modules.take(3))
        repo.edit { it.copy(winter = schoolTimes.map { t -> ClassTime("${t.start.plusMinutes(10)}", "${t.stop.plusMinutes(10)}") }) }
        assertEquals("08:10 – 09:45", algebra.time)
        repo.edit { it.copy(plan = PeriodPlan.SCHOOL) }
        assertEquals("08:00 – 09:35", algebra.time)
        assertFalse(Settings.valid(schoolTimes.reversed()))
        assertFalse(Settings.valid(schoolTimes.drop(1)))
        assertEquals(Module.HERO, Settings().move(Module.HERO, -1).order.first())
        saved = "damaged"
        assertEquals(Settings(), SettingsRepository({ saved }, {}).state.value)
    }

    @Test fun weatherSendsOnlyTheFixedAreaAndKeepsTheLastValue() = runBlocking {
        val server = MockWebServer()
        server.start()
        var clock = 10_000_000L
        val body = """{"current":{"temperature_2m":-17.7,"weather_code":1},"daily":{"temperature_2m_max":[-12.0,-10],
            "temperature_2m_min":[-22.5,-20],"weather_code":[73,3],"precipitation_probability_max":[60,null]}}"""
        server.enqueue(MockResponse().setBody(body).addHeader("Set-Cookie", "a=b"))
        server.enqueue(MockResponse().setResponseCode(500))
        var saved: String? = null
        val source = WeatherSource({ saved }, { saved = it }, server.url("/v1/forecast"), now = { clock })
        assertTrue(source.refresh())
        assertEquals("晴间多云", source.state.value!!.text)
        assertEquals("气温很低，注意防寒防滑，可能下雪，出门留足时间", source.state.value!!.advice(null))
        assertTrue(source.refresh())
        assertEquals(1, server.requestCount)
        clock += 3_600_001
        assertFalse(source.refresh())
        assertEquals(-17.7, WeatherSource({ saved }, {}).state.value!!.temperature, 0.0)
        val request = server.takeRequest()
        assertEquals("45.9", request.requestUrl!!.queryParameter("latitude"))
        assertNull(request.getHeader("Cookie"))
        assertNull(server.takeRequest().getHeader("Cookie"))
        server.shutdown()
    }

    @Test fun diagnosticsHoldOnlyCodesAndTimes() {
        val text = diagnosticReport(AccountView(loaded = true, masked = "•••• 1234", owner = "abc", table = table,
            log = listOf(SyncEvent(1_790_000_000_000, true, Problem.NETWORK))), "1.0.0", 35)
        assertTrue(text.contains("后台 NETWORK"))
        for (secret in listOf("1234", "abc", "代数", "主楼")) assertFalse(text.contains(secret))
    }

    @Test fun roomQueryUsesOneBitPerWeekAndSection() {
        val query = RoomQuery(StudyTerm(2026, 1), 5, 2, 5, 6)
        assertEquals(16L, query.weekMask)
        assertEquals(48L, query.sectionMask)
    }
}
