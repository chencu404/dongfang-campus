package io.github.chencu404.dongfang

import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.portal.ScheduleParser
import io.github.chencu404.dongfang.portal.Selection
import java.time.LocalDate
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test

class ScheduleParserTest {
    private val term = Term.defaultFor(2026, 1)
    private val selection = Selection(term, "3", "")
    private val row = """{"kcmc":"线性代数","xqj":"1","jc":"第3-4节","zcd":"1-5周(单),8周","cdmc":"一教 301","xm":"甲老师"}"""
    private fun parse(raw: String) = ScheduleParser.parse(raw, selection, "fixture")

    @Test fun selectedCalendarAndWeekBoundaries() {
        val home = ScheduleParser.calendarTerm(Jsoup.parse(
            "<table><tr><td>2026-2027学年1学期(2026-08-24至2027-01-03)</td></tr></table>"
        ))!!
        assertEquals(19, home.duration)
        assertEquals(0, home.week(LocalDate.parse("2026-08-23")))
        assertEquals(1, home.week(LocalDate.parse("2026-08-24")))
        assertEquals(19, home.week(LocalDate.parse("2027-01-03")))
        assertEquals(LocalDate.parse("2027-01-03"), home.date(19, 7))
        val page = Jsoup.parse("""<select id="xnm"><option selected value="2026">2026-2027</option></select>
            <select id="xqm"><option value="3">1</option><option value="12" selected>2</option></select>""")
        val spring = ScheduleParser.selection(page, home)
        assertEquals(2, spring.term.semester)
        assertEquals("12", spring.semesterCode)
        assertEquals(CalendarSource.ESTIMATE, spring.term.source)
        assertEquals(2027, spring.term.monday.year)
    }

    @Test fun segmentedWeeksAndBothTimeTables() {
        val second = row.replace("一教", "主楼").replace("第3-4节", "03-04")
        val table = parse("""{"xsxx":{"XH":"fixture"},"kbList":[$row,$second,$row]}""")
        assertEquals(2, table.courses.size)
        val first = table.on(term.monday)
        assertEquals(listOf("09:50 – 11:25", "10:00 – 11:35"), first.map { it.time })
        assertTrue(first[0].overlaps(first[1]))
        assertTrue(table.on(term.date(2, 1)).isEmpty())
        assertEquals(listOf(1, 3, 5, 8), first[0].weeks)
        assertEquals(2, table.on(term.date(8, 1)).size)
        assertEquals(term.date(8, 1), table.focus(term.date(19, 2)))
        assertEquals(listOf(2, 4, 6, 12, 13, 14), ScheduleParser.weeks("第1-6周（双）、12~14周"))
    }

    @Test fun badRowsNeverPartiallyReplaceGoodRows() {
        for (invalid in listOf("0", "32", "4-2周", "1-99", "双", "未定", "2周单")) {
            val other = row.replace("1-5周(单),8周", invalid)
            val e = assertThrows(CampusException::class.java) { parse("""{"kbList":[$row,$other]}""") }
            assertEquals(Problem.TABLE_FORMAT, e.problem)
        }
        for (bad in listOf("", "null", "{}", "[]", "<h1>维护中</h1>", """{"kbList":[{}]}""",
                """{"success":false,"kbList":[]}""", """{"kbList":[${row.replace("3-4节", "1-12节")}]}""")) {
            assertThrows(CampusException::class.java) { parse(bad) }
        }
    }

    @Test fun wrongAccountOrTermAndLoggedOutResponses() {
        val cases = mapOf(
            """{"xsxx":{"xh":"another"},"kbList":[]}""" to Problem.ACCOUNT,
            """{"xqm":"12","kbList":[]}""" to Problem.CALENDAR,
            "<html><input id='yhm'></html>" to Problem.EXPIRED,
            """{"msg":"请重新登录"}""" to Problem.EXPIRED
        )
        cases.forEach { (sample, problem) ->
            assertEquals(problem, assertThrows(CampusException::class.java) { parse(sample) }.problem)
        }
        assertTrue(parse("""{"kbList":[]}""").courses.isEmpty())
    }

    @Test fun alternateDayAndSectionLabelsStillRequireConsistentIdentity() {
        val mixed = """{"kcmc":"计算机网络","xqjmc":"星期日","jcs":"03,04","jc":"第 3～4 节","zcd":"1-6周","jxl":"B","cdmc":"二教 B208"}"""
        val nested = """{"data":{"xsxx":{"xh":"fixture"},"kbList":[$mixed]}}"""
        val c = parse(nested).courses.single()
        assertEquals(7, c.day)
        assertEquals("10:00 – 11:35", c.time)
        for (other in listOf(
                nested.replace("{\"data\"", "{\"xh\":\"other\",\"data\""),
                nested.replace("\"xsxx\"", "\"xh\":\"other\",\"xsxx\"")
        )) {
            assertEquals(Problem.ACCOUNT, assertThrows(CampusException::class.java) { parse(other) }.problem)
        }
    }

    @Test fun calendarOnSchedulePageOverridesGuessesAndAnOlderHomeCalendar() {
        val page = Jsoup.parse("""<input name=xnm value=2027><input name=xqm value=3>
            <div>2027–2028 学年 第一学期（2027-08-23 至 2028-01-02）</div>""")
        val selected = ScheduleParser.selection(page, term)
        assertEquals(CalendarSource.SCHOOL, selected.term.source)
        assertEquals("2027-08-23", selected.term.firstDay)
    }

    @Test fun preserveOnlySameSemesterCalibration() {
        val changed = Timetable(term.manual(term.date(2, 1)), emptyList())
        val same = Timetable(term, emptyList())
        assertEquals(changed.term, same.preservingCalendar(changed).term)
        val different = Timetable(Term.defaultFor(2026, 2), emptyList())
        assertEquals(different, different.preservingCalendar(changed))
        for (i in 0L..6L) {
            val date = term.monday.plusDays(i)
            assertEquals(3, example(date).on(date).size)
        }
    }
}
