package io.github.chencu404.dongfang.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private val ink = SolidColor(Color.Black)

private fun circle(x: Double, y: Double, r: Double) = "M${x - r},${y}a$r,$r 0 1,0 ${2 * r},0a$r,$r 0 1,0 ${-2 * r},0z"

private fun box(x: Double, y: Double, w: Double, h: Double, r: Double) =
    "M${x + r},${y}h${w - 2 * r}a$r,$r 0 0,1 $r,${r}v${h - 2 * r}a$r,$r 0 0,1 ${-r},${r}h${2 * r - w}a$r,$r 0 0,1 ${-r},${-r}v${2 * r - h}a$r,$r 0 0,1 $r,${-r}z"

/** One line weight on a 24-unit grid. [tint] areas are filled lightly, [solid] ones fully. */
private fun glyph(name: String, vararg lines: String, tint: String? = null, solid: String? = null) =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        if (tint != null) addPath(addPathNodes(tint), fill = ink, fillAlpha = .22f)
        for (line in lines) addPath(addPathNodes(line), stroke = ink, strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        if (solid != null) addPath(addPathNodes(solid), fill = ink)
    }.build()

/** The app's own icons, drawn for this project so that every screen shares one style. */
internal object Glyphs {
    private const val SUN = "M7,17.5a5,5 0 0,1 10,0"
    private const val RAYS = "M12,5v2.6M4.9,9.1l1.8,1.8M19.1,9.1l-1.8,1.8M3,17.5h18M8,21h8"
    private val sheet = box(3.5, 4.8, 17.0, 15.7, 3.4)
    private const val RINGS = "M3.5,9.8h17M8,2.9v3.7M16,2.9v3.7"
    private const val DAYS = "M8,13.5h2.4M13.6,13.5h2.4M8,17h2.4"
    private val medal = circle(12.0, 8.8, 5.6)
    private const val RIBBON = "M8.4,13.4L7.3,21l4.7,-2.7L16.7,21l-1.1,-7.6"
    private const val PAPER = "M19,10V6.6A3.1,3.1 0 0,0 15.9,3.5H8.1A3.1,3.1 0 0,0 5,6.6v10.8a3.1,3.1 0 0,0 3.1,3.1H11"
    private const val PEN = "M14.2,20.6l0.7,-2.9 4.7,-4.7a1.55,1.55 0 0,1 2.2,2.2l-4.7,4.7zM8.8,8.3h6.2M8.8,12.2h3.2"
    private val head = circle(12.0, 8.2, 4.1)
    private const val SHOULDERS = "M4.3,20.5a7.7,7.7 0 0,1 15.4,0"

    val Today = glyph("today", SUN, RAYS)
    val TodayOn = glyph("todayOn", SUN, RAYS, tint = "${SUN}z")
    val Week = glyph("week", sheet, RINGS, DAYS)
    val WeekOn = glyph("weekOn", sheet, RINGS, DAYS, tint = sheet)
    val Grades = glyph("grades", medal, RIBBON)
    val GradesOn = glyph("gradesOn", medal, RIBBON, tint = medal)
    val Exams = glyph("exams", PAPER, PEN)
    val ExamsOn = glyph("examsOn", PAPER, PEN, tint = "M19,10V6.6A3.1,3.1 0 0,0 15.9,3.5H8.1A3.1,3.1 0 0,0 5,6.6v10.8a3.1,3.1 0 0,0 3.1,3.1H11z")
    val Mine = glyph("mine", head, SHOULDERS)
    val MineOn = glyph("mineOn", head, SHOULDERS, tint = head + SHOULDERS + "z")

    val Search = glyph("search", circle(11.0, 11.0, 6.6), "M16,16l4.6,4.6")
    val Add = glyph("add", "M12,5v14M5,12h14")
    val Back = glyph("back", "M14.8,5.2L8,12l6.8,6.8")
    val Next = glyph("next", "M9.2,5.2L16,12l-6.8,6.8")
    val Down = glyph("down", "M6,9.3l6,6 6,-6")
    val Up = glyph("up", "M6,14.7l6,-6 6,6")
    val Close = glyph("close", "M6.2,6.2l11.6,11.6M17.8,6.2L6.2,17.8")
    val Check = glyph("check", "M5,12.6l4.6,4.6L19.2,7.4")
    val Sync = glyph("sync", "M19.8,12a7.8,7.8 0 1,1 -2.5,-5.7", "M20,3.4v4.2h-4.2")
    val Eye = glyph("eye", "M2.6,12S6,5.6 12,5.6 21.4,12 21.4,12 18,18.4 12,18.4 2.6,12 2.6,12z", circle(12.0, 12.0, 2.8))
    val EyeOff = glyph("eyeOff", "M2.6,12S6,5.6 12,5.6 21.4,12 21.4,12 18,18.4 12,18.4 2.6,12 2.6,12z", "M4.5,4.5l15,15")
    val Place = glyph("place", "M12,21s7,-6.2 7,-11.4a7,7 0 0,0 -14,0C5,14.8 12,21 12,21z", circle(12.0, 9.6, 2.4))
    val Clock = glyph("clock", circle(12.0, 12.0, 8.6), "M12,7.2v5l3.3,2")
    val Edit = glyph("edit", "M4.5,19.5l1,-4L16.7,4.3a1.95,1.95 0 0,1 2.8,0l0.2,0.2a1.95,1.95 0 0,1 0,2.8L8.5,18.5z", "M14.6,6.4l3,3")
    val Swap = glyph("swap", "M4,8h14.5M14.7,4.2L18.5,8l-3.8,3.8", "M20,16H5.5M9.3,12.2L5.5,16l3.8,3.8")
    val Tasks = glyph("tasks", box(4.0, 3.5, 16.0, 17.0, 3.2), "M7.8,9l1.5,1.5 2.5,-2.8M14.3,9.4h2.3M7.8,15l1.5,1.5 2.5,-2.8M14.3,15.4h2.3")
    val Code = glyph("code", "M8.3,7.6L3.9,12l4.4,4.4", "M15.7,7.6L20.1,12l-4.4,4.4", "M13.5,5.4l-3,13.2")
    val Bolt = glyph("bolt", "M13.4,3L5.6,13.4h5.6L10.4,21l8,-10.6h-5.7z")
    val Trash = glyph("trash", "M4.5,7h15M9.5,7V4.9a1.4,1.4 0 0,1 1.4,-1.4h2.2a1.4,1.4 0 0,1 1.4,1.4V7",
        "M6.4,7l0.8,11.1a2.5,2.5 0 0,0 2.5,2.4h4.6a2.5,2.5 0 0,0 2.5,-2.4L17.6,7M10.3,11v5.4M13.7,11v5.4")
    val Drag = glyph("drag", "M6,9.4h12M6,14.6h12")
    val Image = glyph("image", box(3.5, 4.5, 17.0, 15.0, 3.2), circle(8.6, 9.5, 1.5), "M4,17l4.8,-4.5a1.5,1.5 0 0,1 2,0L15,16.4l1.5,-1.4a1.5,1.5 0 0,1 2,0l2,1.8")
    val File = glyph("file", "M13.5,3.5H8A2.6,2.6 0 0,0 5.4,6.1v11.8A2.6,2.6 0 0,0 8,20.5h8a2.6,2.6 0 0,0 2.6,-2.6V8.6zM13.5,3.5v5.1h5.1")
    val Share = glyph("share", "M12,14.6V3.6M7.9,7.4L12,3.6l4.1,3.8", "M5,12.4v5.4a2.7,2.7 0 0,0 2.7,2.7h8.6a2.7,2.7 0 0,0 2.7,-2.7v-5.4")
    val Save = glyph("save", "M12,3.6v11M7.9,10.8L12,14.6l4.1,-3.8", "M5,12.4v5.4a2.7,2.7 0 0,0 2.7,2.7h8.6a2.7,2.7 0 0,0 2.7,-2.7v-5.4")
    val Lock = glyph("lock", box(5.0, 10.4, 14.0, 10.1, 2.7), "M8,10.4V8a4,4 0 0,1 8,0v2.4")
    val Info = glyph("info", circle(12.0, 12.0, 8.6), "M12,11.2v5", solid = circle(12.0, 7.9, 1.05))
    val Warning = glyph("warning", "M10.6,4.6L3.2,17.6a1.6,1.6 0 0,0 1.4,2.4h14.8a1.6,1.6 0 0,0 1.4,-2.4L13.4,4.6a1.6,1.6 0 0,0 -2.8,0z", "M12,9.5v4.6", solid = circle(12.0, 16.9, 1.05))
    val Leave = glyph("leave", "M10,20.5H7.1a2.6,2.6 0 0,1 -2.6,-2.6V6.1a2.6,2.6 0 0,1 2.6,-2.6H10", "M15,8l4,4 -4,4M19,12H9.5")
    val Door = glyph("door", "M6,20.5V6.1a2.6,2.6 0 0,1 2.6,-2.6h6.8A2.6,2.6 0 0,1 18,6.1v14.4M3.4,20.5h17.2", solid = circle(14.4, 12.4, 1.1))
    val Friends = glyph("friends", circle(9.0, 8.6, 3.5), "M2.7,19.6a6.3,6.3 0 0,1 12.6,0", "M15.6,5.3a3.5,3.5 0 0,1 0,6.6M17.6,14a6.3,6.3 0 0,1 3.7,5.6")
    val Palette = glyph("palette", "M12,3.5a8.5,8.5 0 0,0 0,17c1.4,0 2.1,-0.9 2.1,-1.9 0,-1.3 -1,-1.6 -1,-2.7 0,-1 0.8,-1.7 1.9,-1.7h2c2,0 3.5,-1.5 3.5,-3.6 0,-4.1 -3.8,-7.1 -8.5,-7.1z",
        solid = circle(8.0, 12.2, 1.15) + circle(9.6, 8.0, 1.15) + circle(14.2, 7.6, 1.15))
    val Stats = glyph("stats", "M5.5,20v-7M12,20V4.5M18.5,20v-10.5")
    val Calendar = glyph("calendar", sheet, RINGS, "M8.6,14.9l2.4,2.3 4.4,-4.2")
    val Widgets = glyph("widgets", box(4.0, 4.0, 6.8, 6.8, 2.0), box(13.2, 4.0, 6.8, 6.8, 2.0), box(4.0, 13.2, 6.8, 6.8, 2.0), "M16.6,13.6v6M13.6,16.6h6")
    val Archive = glyph("archive", box(3.5, 4.0, 17.0, 5.0, 1.6), "M5.2,9v8.4A2.6,2.6 0 0,0 7.8,20h8.4a2.6,2.6 0 0,0 2.6,-2.6V9M10,13h4")
    val Drive = glyph("drive", box(3.5, 12.8, 17.0, 7.2, 2.6), "M4.2,14l2.5,-8A2.7,2.7 0 0,1 9.3,4h5.4a2.7,2.7 0 0,1 2.6,2l2.5,8M11.6,16.4h5", solid = circle(7.6, 16.4, 1.05))
    val Pulse = glyph("pulse", "M3,12.6h4l2.6,-7.2 4.6,13.2 2.6,-6H21")
    val Help = glyph("help", circle(12.0, 12.0, 8.6), "M9.5,9.6a2.55,2.55 0 1,1 3.7,2.3c-0.8,0.4 -1.2,0.9 -1.2,1.9", solid = circle(12.0, 16.6, 1.05))
    val Shield = glyph("shield", "M12,3.5l7,2.5v5.4c0,4.4 -2.8,7.5 -7,9.1 -4.2,-1.6 -7,-4.7 -7,-9.1V6z", "M9,12l2.2,2.2 3.9,-4.2")
    val Book = glyph("book", "M5,18.4V6A2.5,2.5 0 0,1 7.5,3.5H19v13H7a2,2 0 0,0 0,4h12v-4", "M12,7v6M9,10h6")
    val Attach = glyph("attach", "M19.4,11.4l-7.4,7.4a4.6,4.6 0 0,1 -6.5,-6.5l7.8,-7.8a3.1,3.1 0 0,1 4.4,4.4l-7.7,7.7a1.55,1.55 0 0,1 -2.2,-2.2l6.8,-6.8")
    val More = glyph("more", solid = circle(5.5, 12.0, 1.5) + circle(12.0, 12.0, 1.5) + circle(18.5, 12.0, 1.5))
    private const val STAR = "M12,3.6l2.6,5.3 5.8,0.8 -4.2,4.1 1,5.8L12,16.9l-5.2,2.7 1,-5.8 -4.2,-4.1 5.8,-0.8z"
    val Star = glyph("star", STAR)
    val StarOn = glyph("starOn", STAR, solid = STAR)
}
