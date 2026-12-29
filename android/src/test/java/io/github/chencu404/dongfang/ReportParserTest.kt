package io.github.chencu404.dongfang

import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.portal.ReportParser
import io.github.chencu404.dongfang.portal.StudentRoutes
import io.github.chencu404.dongfang.portal.GradePage
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class ReportParserTest {
    private val term = StudyTerm(2026, 1)
    private fun grades(raw: String, page: Int = 1) =
        ReportParser.parse(raw, ReportKind.GRADES, term, "fixture", page)
    private fun exams(raw: String) = ReportParser.parse(raw, ReportKind.EXAMS, term, "fixture", 1)

    @Test fun gradesPreserveLevelsMissingMarksAndRepeatedAttempts() {
        val parsed = grades("""{"currentPage":1,"totalPage":"1","totalResult":"4","items":[
            {"xh":"fixture","xnm":"2026","xqm":3,"kcmc":"代数","cj":0,"ksxz":"缺考","xf":"2.5","jd":0},
            {"kcmc":"代数","cj":"<span>合格</span>","ksxz":"补考"},
            {"kcmc":"英语","cj":"优秀","kch":"E-10","jsxm":"测试教师","kcxzmc":"必修"},
            {"kcmc":"听力","cj":null,"jd":null}
        ]}""")
        assertEquals(4, parsed.count)
        assertEquals(listOf("0","合格","优秀",""), parsed.grades.map { it.score })
        assertEquals("0", parsed.grades[0].point)
        assertEquals("2.5", parsed.grades[0].credit)
        assertEquals("补考", parsed.grades[1].assessment)
        assertEquals("E-10", parsed.grades[2].code)
        assertEquals(3, parsed.grades.count { it.published })
        assertFalse(parsed.toString().contains("代数"))
        assertTrue(grades("""{"items":[],"totalResult":0,"totalPage":0}""").grades.isEmpty())
    }

    @Test fun examFieldsAndUnknownTimeRoundTrip() {
        val rows = exams("""{"data":{"rows":[
            {"kcmc":"测试课程","ksrq":"2026-12-31","kssj":"08:30-10:00","cdmc":"主楼 202","zwh":"06","ksfs":"闭卷"},
            {"kcmc":"测试课程","kssj":"另行通知","ksmc":"补考","ksdd":"机房","kszwh":15}
        ],"page":1,"total":1,"records":2}}""").exams
        assertEquals(2, rows.size)
        assertEquals("06", rows.first().seat)
        assertEquals("主楼 202", rows.first().room)
        assertEquals("闭卷", rows.first().mode)
        assertEquals("15", rows.last().seat)
        assertEquals("另行通知", rows.last().rawTime)
        assertNull(rows.last().slot.date)
        assertEquals(LocalTime.of(10, 0), rows.first().slot.end)
    }

    @Test fun parseChineseRangeAndDoNotInventTimings() {
        val slot = ExamSlot.parse("2026年12月30日（星期三） 8：30～10：30")
        assertEquals(LocalDate.of(2026, 12, 30), slot.date)
        assertEquals(LocalTime.of(8, 30), slot.start)
        val start = LocalDateTime.of(2026, 12, 30, 8, 30)
        assertEquals("明天", slot.relative(start.minusDays(1)))
        assertEquals(ExamPhase.UPCOMING, slot.phase(start.minusMinutes(1)))
        assertEquals(ExamPhase.ONGOING, slot.phase(start))
        assertEquals(ExamPhase.PAST, slot.phase(start.plusHours(2)))
        assertNull(ExamSlot.parse("2026-02-29 08:30-09:30").date)
        assertNull(ExamSlot.parse("2026-12-30 至 2027-01-03").date)
        assertNull(ExamSlot.parse("2026-12-30 08:00").end)
        assertNull(ExamSlot.parse("2026/12/30 10:00-09:30").end)
        val repeated = ExamSlot.parse("2026-12-30 08:30:00 至 2026-12-30 10:30:00")
        assertEquals(slot, repeated)
    }

    @Test fun rejectMismatchAtAnyLevelAndDoNotAcceptIncompleteResponses() {
        val marks = mapOf(
            """{"xh":"other","data":{"items":[]}}""" to Problem.ACCOUNT,
            """{"items":[{"xh":"other","kcmc":"A","cj":"80"}]}""" to Problem.ACCOUNT,
            """{"items":[{"xnm":2025,"kcmc":"A","cj":"80"}]}""" to Problem.TERM_MISMATCH,
            """{"xqm":12,"items":[]}""" to Problem.TERM_MISMATCH,
            """{"totalResult":3,"items":[]}""" to Problem.GRADE_FORMAT,
            """{"currentPage":2,"items":[]}""" to Problem.GRADE_FORMAT,
            """{"totalPage":999,"items":[]}""" to Problem.GRADE_FORMAT,
            """{"items":[{"kcmc":"A","cj":"80"},{}]}""" to Problem.GRADE_FORMAT,
            """{"items":[{"kcmc":"A","kssj":"2027-01-01"}]}""" to Problem.GRADE_FORMAT,
            """{"success":false,"items":[]}""" to Problem.GRADE_FORMAT,
            """{"msg":"请先完成评教","items":[]}""" to Problem.RESTRICTED,
            """{"sessionTimeout":true}""" to Problem.EXPIRED,
            "<html><input id='yhm'></html>" to Problem.EXPIRED,
            "<h1>维护</h1>" to Problem.GRADE_FORMAT,
            "null" to Problem.GRADE_FORMAT
        )
        for ((payload, problem) in marks) {
            assertEquals(payload, problem, assertThrows(CampusException::class.java) { grades(payload) }.problem)
        }
        assertEquals(Problem.EXAM_FORMAT, assertThrows(CampusException::class.java) {
            exams("""{"items":[{"kcmc":"A","cj":86}]}""")
        }.problem)
    }

    @Test fun usesOnlyRecognizedPersonalMenuRoutesAndFixedTermCodes() {
        val routes = StudentRoutes.fromPage("""<a id="N305999" data-url="/jwglxt/cjcx/cjcx_cxDgXscj.html">成绩</a>
            <a id="N358999" data-url="/jwglxt/kwgl/kscx_cxXsksxxIndex.html">考试</a>""")!!
        assertEquals(GradePage.INDIVIDUAL, routes.gradePage)
        assertEquals("N305999", routes.gradeMenu)
        assertEquals("N358999", routes.examMenu)
        assertNull(StudentRoutes.fromPage("<script>window.location='https://example.invalid'</script>"))
        assertEquals(StudyTerm(2025, 2), term.previous())
        assertEquals("12", term.previous().code)
        assertEquals("3", term.code)
        assertEquals(12, term.choices().size)
    }
}
