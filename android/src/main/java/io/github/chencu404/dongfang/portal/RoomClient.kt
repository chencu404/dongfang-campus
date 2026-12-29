package io.github.chencu404.dongfang.portal

import io.github.chencu404.dongfang.model.*
import kotlinx.serialization.json.*
import okhttp3.FormBody
import org.jsoup.Jsoup

/** Read-only query of free rooms. It never opens or submits the room booking form. */
internal class RoomClient(private val wire: Transport) {
    suspend fun fetch(query: RoomQuery): RoomResult {
        val index = "$PATH?gnmkdm=$MENU&layout=default"
        val page = wire.request(index, forbidden = Problem.RESTRICTED)
        if (page.url.encodedPath.endsWith("/xtgl/login_slogin.html")) reject(Problem.EXPIRED)
        val doc = Jsoup.parse(page.text)
        val select = doc.selectFirst("select#xqh_id,select[name=xqh_id]")
            ?: ReportParser.checkPage(page.text, Problem.RESTRICTED).let { reject(Problem.RESTRICTED) }
        val campuses = select.select("option").filter { it.attr("value").isNotBlank() }
            .map { Campus(it.attr("value").trim(), it.text().trim()) }
        val campus = query.campus.ifBlank {
            select.selectFirst("option[selected]")?.attr("value")?.ifBlank { null } ?: campuses.firstOrNull()?.id
        } ?: reject(Problem.ROOM_FORMAT)
        if (campuses.none { it.id == campus }) reject(Problem.ROOM_FORMAT)

        val rooms = mutableListOf<Room>()
        var current = 1
        while (true) {
            if (current > MAX_PAGES) reject(Problem.ROOM_FORMAT)
            val form = FormBody.Builder()
            for ((name, value) in listOf(
                "fwzt" to "cx", "xnm" to query.term.year.toString(), "xqm" to query.term.code, "xqh_id" to campus,
                "cdlb_id" to "", "cdejlb_id" to "", "qszws" to "", "jszws" to "", "cdmc" to "", "lh" to "",
                "jyfs" to "0", "cdjylx" to "", "zcd" to query.weekMask.toString(), "xqj" to query.day.toString(),
                "jcd" to query.sectionMask.toString(), "_search" to "false",
                "nd" to System.currentTimeMillis().toString(), "queryModel.showCount" to "100",
                "queryModel.currentPage" to current.toString(), "queryModel.sortName" to "cdbh",
                "queryModel.sortOrder" to "asc", "time" to (current - 1).toString()
            )) form.add(name, value)
            val reply = wire.request("$PATH?doType=query&gnmkdm=$MENU", form.build(), index, ajax = true,
                forbidden = Problem.RESTRICTED)
            if (reply.url.encodedPath.endsWith("/xtgl/login_slogin.html")) reject(Problem.EXPIRED)
            val (items, total) = parse(reply.text)
            rooms += items
            if (rooms.size >= total) break
            if (items.isEmpty()) reject(Problem.ROOM_FORMAT)
            current++
        }
        return RoomResult(rooms.distinct(), campuses)
    }

    companion object {
        private const val PATH = "cdjy/cdjy_cxKxcdlb.html"
        private const val MENU = "N2155"
        private const val MAX_PAGES = 20

        fun parse(raw: String): Pair<List<Room>, Int> {
            val text = raw.removePrefix("\uFEFF").trim()
            if (text.startsWith("<")) ReportParser.checkPage(text, Problem.ROOM_FORMAT)
            val root = try {
                Json.parseToJsonElement(text) as? JsonObject
            } catch (_: IllegalArgumentException) { null } ?: reject(Problem.ROOM_FORMAT)
            val items = root["items"] as? JsonArray ?: reject(Problem.ROOM_FORMAT)
            val total = root.field("totalResult", "totalCount")?.toIntOrNull() ?: items.size
            if (total !in items.size..2000) reject(Problem.ROOM_FORMAT)
            return items.map { item ->
                val row = item as? JsonObject ?: reject(Problem.ROOM_FORMAT)
                Room(row.field("cdmc") ?: reject(Problem.ROOM_FORMAT), row.field("jxlmc", "lhmc", "lh").orEmpty(),
                    row.field("lch", "lc").orEmpty(), row.field("zws")?.toIntOrNull(), row.field("cdlbmc").orEmpty())
            } to total
        }
    }
}
