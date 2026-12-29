package io.github.chencu404.dongfang.portal

import io.github.chencu404.dongfang.model.CampusException
import io.github.chencu404.dongfang.model.Course
import io.github.chencu404.dongfang.model.Problem
import io.github.chencu404.dongfang.model.StudyTerm
import io.github.chencu404.dongfang.model.Term
import io.github.chencu404.dongfang.model.Timetable
import io.github.chencu404.dongfang.model.reject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.time.LocalDate

internal fun JsonObject.field(vararg names: String): String? =
    names.firstNotNullOfOrNull { (get(it) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotBlank) }

internal data class Selection(val term: Term, val semesterCode: String, val queryPath: String)

internal object ScheduleParser {
    private val weekPart = Regex("""(\d{1,2})(?:[-－~～至—–](\d{1,2}))?([单双]?)""")
    private val sections = Regex("""^第?0*(\d{1,2})(?:[-－~～至—–]0*(\d{1,2}))?节?$""")
    private val weekdays = Regex("""^(?:星期|周)([一二三四五六日天])$""")
    private val calendar = Regex(
        """(20\d\d)\s*[-–]\s*20\d\d\s*学年\s*第?\s*([12一二])\s*学期\s*[（(]\s*(20\d\d-\d\d-\d\d)\s*至\s*(20\d\d-\d\d-\d\d)"""
    )
    private val otherBuilding = Regex("""^(?:主校区\s*)?(?:[一二12]教|第[一二12]教学楼)""")
    private val publishedPath = Regex("""(?:kbcx/)?(xskbcx_cx(?:XsKb|Xsgrkb)\.html)""")

    fun weeks(raw: String): List<Int> {
        if (raw.length > 256) reject(Problem.TABLE_FORMAT)
        val cleaned = raw.replace(Regex("""[\s第周（）()]"""), "")
        val values = sortedSetOf<Int>()
        for (part in cleaned.split(',', '，', '、', ';', '；')) {
            val match = weekPart.matchEntire(part) ?: reject(Problem.TABLE_FORMAT)
            val first = match.groupValues[1].toInt()
            val last = match.groupValues[2].toIntOrNull() ?: first
            if (first !in 1..30 || last !in first..30) reject(Problem.TABLE_FORMAT)
            val parity = match.groupValues[3]
            val included = (first..last).filter { parity.isEmpty() || parity == if (it % 2 == 0) "双" else "单" }
            if (included.isEmpty()) reject(Problem.TABLE_FORMAT)
            values.addAll(included)
        }
        return values.toList()
    }

    fun calendarTerm(page: Document): Term? {
        val match = calendar.find(page.text()) ?: return null
        val (year, term, start, end) = match.destructured
        return runCatching {
            val first = LocalDate.parse(start)
            val last = LocalDate.parse(end)
            require(last > first && last <= first.plusWeeks(30))
            Term.fromSchool(year.toInt(), if (term == "1" || term == "一") 1 else 2, first, last)
        }.getOrNull()
    }

    private fun selected(doc: Document, name: String): String? {
        val select = doc.selectFirst("select#$name,select[name=$name]")
        val option = select?.selectFirst("option[selected]")
            ?: select?.select("option")?.singleOrNull()
        return (option?.attr("value") ?: doc.selectFirst("input#$name,input[name=$name]")?.attr("value"))
            ?.trim()?.ifEmpty { null }
    }

    fun selection(index: Document, homeTerm: Term?): Selection {
        if (index.selectFirst("input[name=yhm],#hidMm") != null) reject(Problem.EXPIRED)
        val yearText = selected(index, "xnm")
        val code = selected(index, "xqm")
        if (index.selectFirst("#xnm,[name=xnm],#xqm,[name=xqm],#kbgrid_table_0,#search_go") == null) {
            reject(Problem.TABLE_FORMAT)
        }
        val year = yearText?.toIntOrNull() ?: homeTerm?.year ?: reject(Problem.CALENDAR)
        val semester = when (code) {
            "3", "1" -> 1
            "12", "2" -> 2
            null -> homeTerm?.semester ?: reject(Problem.CALENDAR)
            else -> reject(Problem.CALENDAR)
        }
        if (year !in 2000..2099 || (yearText != null && year.toString() != yearText)) reject(Problem.CALENDAR)
        val term = calendarTerm(index)?.takeIf { it.year == year && it.semester == semester }
            ?: homeTerm?.takeIf { it.year == year && it.semester == semester }
            ?: Term.defaultFor(year, semester)
        // Never follow arbitrary links from HTML. Only the personal timetable query is permitted.
        val query = publishedPath.find(index.html())?.groupValues?.get(1) ?: "xskbcx_cxXsKb.html"
        return Selection(term, code ?: if (semester == 1) "3" else "12", "kbcx/$query")
    }

    fun parse(raw: String, selection: Selection, account: String): Timetable {
        val text = raw.removePrefix("\uFEFF").trim()
        if (text.startsWith("<")) {
            val page = Jsoup.parse(text)
            if (page.selectFirst("#yhm, #hidMm, #csrftoken") != null ||
                text.contains("login_slogin.html") || text.contains("重新登录")) reject(Problem.EXPIRED)
            reject(Problem.TABLE_FORMAT)
        }
        try {
            val obj = Json.parseToJsonElement(text) as? JsonObject ?: reject(Problem.TABLE_FORMAT)
            val hint = obj.field("message", "msg", "error", "errorMessage").orEmpty()
            if (hint.contains("登录") || hint.contains("会话") || obj.field("status", "code") == "401" ||
                obj.field("sessionTimeout") == "true") reject(Problem.EXPIRED)
            if (obj.field("success") == "false" || obj.field("error")?.let { it != "false" && it != "0" } == true) {
                reject(Problem.TABLE_FORMAT)
            }
            val body = obj["data"] as? JsonObject ?: obj
            fun verifyOwner(payload: JsonObject) {
                val student = payload["xsxx"] as? JsonObject
                if (listOfNotNull(student?.field("XH", "xh"), payload.field("xh", "XH"))
                        .any { !it.equals(account, ignoreCase = true) }) reject(Problem.ACCOUNT)
                verifyTerm(payload, selection)
            }
            if (body !== obj) verifyOwner(obj)
            verifyOwner(body)
            val list = body["kbList"] as? JsonArray ?: reject(Problem.TABLE_FORMAT)
            if (list.size > 1000) reject(Problem.TABLE_FORMAT)
            // Do not silently replace a previously complete timetable with a partial parse.
            val courses = list.map { item ->
                val row = item as? JsonObject ?: reject(Problem.TABLE_FORMAT)
                verifyTerm(row, selection)
                val name = row.field("kcmc") ?: reject(Problem.TABLE_FORMAT)
                val day = parseDay(row)
                val match = listOfNotNull(row.field("jcs"), row.field("jc")).firstNotNullOfOrNull {
                    sections.matchEntire(it.replace(" ", ""))
                } ?: reject(Problem.TABLE_FORMAT)
                val first = match.groupValues[1].toInt()
                val last = match.groupValues[2].toIntOrNull() ?: first
                val span = weeks(row.field("zcd") ?: reject(Problem.TABLE_FORMAT))
                val room = row.field("cdmc", "cdmc_js") ?: ""
                val building = row.field("jxlmc", "jxl") ?: room
                Course(name, day, first, last, span, room, row.field("xm", "jsxm") ?: "",
                    otherBuilding.containsMatchIn(building) || otherBuilding.containsMatchIn(room))
            }.distinct()
            return Timetable(selection.term, courses)
        } catch (e: CampusException) {
            throw e
        } catch (_: IllegalArgumentException) {
            reject(Problem.TABLE_FORMAT)
        }
    }

    /** The year and semester must both be stated, either for the student or on every course. */
    fun confirmsTerm(raw: String, term: StudyTerm): Boolean {
        val obj = Json.parseToJsonElement(raw.removePrefix("\uFEFF").trim()) as? JsonObject ?: return false
        val body = obj["data"] as? JsonObject ?: obj
        fun states(item: JsonObject?) = item != null &&
            item.field("xnm", "XNM") == term.year.toString() &&
            item.field("xqm", "XQM") in listOf(term.code, term.semester.toString())
        val rows = (body["kbList"] as? JsonArray).orEmpty()
        return states(body) || states(body["xsxx"] as? JsonObject) ||
            rows.isNotEmpty() && rows.all { states(it as? JsonObject) }
    }

    private fun parseDay(row: JsonObject): Int {
        val raw = row.field("xqj", "xqjmc") ?: reject(Problem.TABLE_FORMAT)
        raw.toIntOrNull()?.let { return it }
        val day = weekdays.matchEntire(raw)?.groupValues?.get(1) ?: reject(Problem.TABLE_FORMAT)
        return if (day == "天") 7 else "一二三四五六日".indexOf(day) + 1
    }

    private fun verifyTerm(obj: JsonObject, selection: Selection) {
        val year = obj.field("xnm")
        val number = obj.field("xqm")
        if (year != null && year != selection.term.year.toString()) reject(Problem.CALENDAR)
        if (number != null && number != selection.semesterCode && number != selection.term.semester.toString()) {
            reject(Problem.CALENDAR)
        }
    }
}
