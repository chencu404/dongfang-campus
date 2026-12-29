package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.chencu404.dongfang.model.Sun
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** The upper two stops stay dark enough for white text at any hour. */
private class Tint(val top: Color, val middle: Color, val low: Color) {
    fun to(other: Tint, part: Float) = Tint(lerp(top, other.top, part), lerp(middle, other.middle, part), lerp(low, other.low, part))
}
private val noon = Tint(Color(0xff1b57ac), Color(0xff2a74c0), Color(0xffa6dcf6))
private val dawn = Tint(Color(0xff27418c), Color(0xff6a5a9c), Color(0xffffb98a))
private val dusk = Tint(Color(0xff22357d), Color(0xff7a4f8f), Color(0xffff9c66))
private val midnight = Tint(Color(0xff0a1638), Color(0xff16295c), Color(0xff31528f))
private val shadow = Tint(Color(0xff0a1222), Color(0xff0d1830), Color(0xff152442))

/** Everything about the sky that depends on the clock. */
private class Sky(now: LocalDateTime, dark: Boolean) {
    val height = Sun.height(now).toFloat()
    private val twilight = if (now.toLocalTime() < Sun.day(now.toLocalDate()).let { (rise, set) ->
            rise.plusMinutes(ChronoUnit.MINUTES.between(rise, set) / 2) }) dawn else dusk
    /** 0 in daylight, 1 once the last light is gone. */
    val night = ((-1f - height) / 9f).coerceIn(0f, 1f)
    val day = ((height - 3f) / 10f).coerceIn(0f, 1f)
    val tint = (if (height > 0) twilight.to(noon, day) else twilight.to(midnight, night)).let {
        if (dark) it.to(shadow, .38f) else it
    }
    val dim = (night * .62f).coerceAtLeast(if (dark) .34f else 0f)
    val hour = now.hour % 12 + now.minute / 60f
    val minute = now.minute
}

private val nightInk = Color(0xff14234a)
private val specks = listOf(.06f to .30f, .13f to .12f, .21f to .42f, .30f to .20f, .38f to .08f, .45f to .33f, .53f to .16f,
    .58f to .44f, .63f to .27f, .71f to .13f, .76f to .38f, .90f to .30f, .95f to .16f, .68f to .52f, .97f to .47f, .34f to .50f)

/**
 * The campus at this very minute: the sky follows the sun over Harbin, windows light up after dark and the tower
 * clock is right. Its snow has the colour of the page, so whatever comes below appears to stand on it.
 * The sun stays below [top], where a page may put its buttons. With [company] somebody stands in front of the tower,
 * and sun, moon and clouds are left out because only slices of them would show. [aside] is covered at the right.
 */
@Composable
internal fun CampusScene(now: LocalDateTime, modifier: Modifier = Modifier, top: Dp = 0.dp, company: Boolean = false, aside: Dp = 0.dp) {
    val dark = LocalDark.current
    val minute = now.truncatedTo(ChronoUnit.MINUTES)
    val sky = remember(minute, dark) { Sky(minute, dark) }
    val ground = colors.background
    Canvas(modifier) {
        drawSky(sky, top.toPx(), company)
        drawHills(sky)
        val k = if (size.width > 600.dp.toPx()) 1f.dp.toPx() else .8f.dp.toPx()
        val base = size.height - 16.dp.toPx()
        val left = size.width - aside.toPx() - 140 * k - 196 * k
        withTransform({
            translate(left, base - 160 * k)
            scale(k, k, Offset.Zero)
        }) { drawCampus(sky) }
        drawSnow(ground, sky)
    }
}

/**
 * The campus behind a whole lock screen. The sky above stays dark enough for a white clock, and the buildings keep to
 * the lowest [room] pixels.
 */
internal fun paintCampus(canvas: android.graphics.Canvas, width: Int, height: Int, room: Float, dark: Boolean) {
    val sky = Sky(LocalDateTime.of(2026, 1, 1, if (dark) 22 else 10, 10), dark)
    val u = width / 411f
    CanvasDrawScope().draw(Density(u), LayoutDirection.Ltr, Canvas(canvas), Size(width.toFloat(), height.toFloat())) {
        drawSky(sky, 0f, true)
        drawHills(sky)
        val k = ((room - 24 * u) / 125).coerceIn(.4f * u, .9f * u)
        withTransform({
            translate(size.width / 2 - 196 * k, size.height - 16 * u - 160 * k)
            scale(k, k, Offset.Zero)
        }) { drawCampus(sky) }
        drawSnow(paper(dark).page, sky)
    }
}

private fun DrawScope.drawSky(sky: Sky, top: Float, company: Boolean) {
    val u = 1.dp.toPx()
    drawRect(Brush.verticalGradient(0f to sky.tint.top, (1 - 132 * u / size.height).coerceAtLeast(.3f) to sky.tint.middle,
        (1 - 50 * u / size.height).coerceAtLeast(.6f) to sky.tint.low))
    // Darker towards the left, where the text stands.
    drawRect(Brush.horizontalGradient(0f to sky.tint.top.copy(alpha = .5f), .72f to sky.tint.top.copy(alpha = 0f)))
    if (sky.night > 0f) {
        specks.forEachIndexed { i, (x, y) ->
            drawCircle(Color.White.copy(alpha = sky.night * (.35f + i % 4 * .13f)), (.7f + i % 3 * .3f) * u,
                Offset(size.width * x, size.height * y))
        }
    }
    if (company) return
    if (sky.night > 0f) {
        val moon = Offset(size.width - 66 * u, size.height * .43f)
        val disc = Path().apply { addOval(Rect(moon, 14 * u)) }
        val bite = Path().apply { addOval(Rect(moon + Offset(7.5f * u, -5 * u), 12.5f * u)) }
        drawPath(Path.combine(PathOperation.Difference, disc, bite), Color(0xfffff0c4).copy(alpha = sky.night))
    }
    val horizon = size.height - 58 * u
    val room = (horizon - top - 34 * u).coerceAtLeast(20 * u)
    if (sky.height > -5) {
        // The square root spreads out the low winter sun, which never climbs above 21°.
        val lift = if (sky.height > 0) (sky.height / 68).pow(.55f) * room else sky.height * 7 * u
        // To the right of the tower, clear of the text even on a narrow screen.
        val center = Offset(size.width - (76 - 14 * (sky.height / 68).coerceIn(0f, 1f)) * u, horizon - lift)
        val disc = lerp(Color(0xffff8d4f), Color(0xffffe39a), sky.day)
        drawCircle(disc.copy(alpha = .22f), 40 * u, center)
        drawCircle(disc, 27 * u, center)
    }
    fun cloud(right: Float, y: Float, s: Float) {
        val x = size.width - right * u
        drawPath(Path().apply {
            moveTo(x, y)
            quadraticTo(x + s * 7, y - 9 * s, x + 18 * s, y - 8 * s)
            cubicTo(x + 31 * s, y - 28 * s, x + 53 * s, y - 24 * s, x + 61 * s, y - 7 * s)
            quadraticTo(x + 75 * s, y - 9 * s, x + 84 * s, y)
            close()
        }, lerp(Color.White, sky.tint.low, .25f).copy(alpha = .16f + .6f * (1 - sky.night)))
    }
    cloud(104f, size.height * .5f, .72f * u)
    cloud(40f, size.height * .62f, .5f * u)
}

private fun DrawScope.drawHills(sky: Sky) {
    val u = 1.dp.toPx()
    val w = size.width
    val h = size.height
    drawPath(Path().apply {
        moveTo(0f, h)
        lineTo(0f, h - 50 * u)
        quadraticTo(w * .16f, h - 66 * u, w * .34f, h - 50 * u)
        quadraticTo(w * .52f, h - 72 * u, w * .74f, h - 54 * u)
        quadraticTo(w * .9f, h - 68 * u, w, h - 56 * u)
        lineTo(w, h)
        close()
    }, lerp(lerp(Color.White, sky.tint.low, .55f), nightInk, sky.dim * .8f))
}

private fun DrawScope.drawSnow(ground: Color, sky: Sky) {
    val u = 1.dp.toPx()
    val w = size.width
    val h = size.height
    for ((lift, color) in listOf(9f to lerp(ground, sky.tint.low, .34f), 0f to ground)) drawPath(Path().apply {
        moveTo(0f, h)
        lineTo(0f, h - (30 + lift) * u)
        cubicTo(w * .22f, h - (14 + lift) * u, w * .42f, h - (32 + lift * .6f) * u, w * .62f, h - (19 + lift * .3f) * u)
        quadraticTo(w * .82f, h - (9 + lift * .5f) * u, w, h - (24 + lift) * u)
        lineTo(w, h)
        close()
    }, color)
}

/** Snow in the foreground, in the colour of the page, for something that stands in it. */
@Composable
internal fun SnowBank(modifier: Modifier) {
    val ground = colors.background
    val shade = lerp(ground, colors.secondary, .16f)
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        for ((lift, color) in listOf(.17f to shade, 0f to ground)) drawPath(Path().apply {
            moveTo(0f, h)
            lineTo(0f, h * (.98f - lift))
            cubicTo(w * .3f, h * (.98f - lift), w * .44f, h * (.46f - lift), w * .62f, h * (.34f - lift))
            cubicTo(w * .76f, h * (.24f - lift), w * .86f, h * (.52f - lift), w, h * (.36f - lift))
            lineTo(w, h)
            close()
        }, color)
    }
}

/** Drawn on a 390 × 178 grid, with the tower at x = 196 and the ground at y = 160. */
private fun DrawScope.drawCampus(sky: Sky) {
    fun tint(value: Long) = lerp(Color(value), nightInk, sky.dim)
    fun rectangle(x: Float, y: Float, width: Float, height: Float, color: Color) = drawRect(color, Offset(x, y), Size(width, height))
    fun poly(color: Color, vararg coords: Float) = drawPath(Path().apply {
        moveTo(coords[0], coords[1])
        for (i in 2 until coords.size step 2) lineTo(coords[i], coords[i + 1])
        close()
    }, color)
    val snow = lerp(Color(0xfffafcff), nightInk, sky.dim * .55f)
    val cream = tint(0xffffe3ad)
    val brick = tint(0xffba5135)
    val rust = tint(0xff85392f)
    val slate = tint(0xff3f5571)
    val pine = tint(0xff245852)
    val green = tint(0xff4c8071)
    val glass = lerp(slate, Color(0xffffd88c), (1 - sky.day).coerceAtLeast(sky.night))
    fun tree(x: Float, base: Float, height: Float) {
        rectangle(x - 1.7f, base - height * .6f, 3.4f, height * .6f, rust)
        for (i in 2 downTo 0) {
            val top = base - height * (1f - i * .225f)
            val w = height * (.134f + i * .052f)
            val bottom = top + height * .42f
            poly(pine, x, top, x + w, bottom, x, bottom - 2f, x - w, bottom)
            poly(green, x, top, x - w, bottom, x, bottom - 2f)
            poly(snow, x, top, x - w * .65f, top + height * .27f, x, top + height * .21f, x + w * .54f, top + height * .23f)
        }
    }
    fun windows(x: Float, y: Float, across: Int, down: Int, step: Float) {
        for (i in 0 until across) for (j in 0 until down) {
            val wx = x + i * step
            val wy = y + j * 16
            // A few rooms stay dark, as in any real building.
            rectangle(wx, wy, 6.5f, 10.8f, if ((i * 5 + j * 3) % 7 == 2) slate else glass)
            rectangle(wx - 1, wy + 10.4f, 8.5f, 1.7f, cream)
        }
    }
    tree(-20f, 158f, 44f)
    tree(29f, 162f, 50f)
    tree(360f, 158f, 84f)
    for (origin in listOf(67f, 240f)) {
        rectangle(origin, 101f, 85f, 62f, brick)
        rectangle(origin, 97f, 85f, 6f, rust)
        rectangle(origin - 3, 94f, 91f, 5f, snow)
        windows(origin + 5, 106f, 7, 3, 11.4f)
        for (x in listOf(origin, origin + 36, origin + 80)) rectangle(x, 103f, 3f, 60f, cream)
    }
    rectangle(138f, 83f, 116f, 80f, rust)
    rectangle(143f, 88f, 106f, 75f, tint(0xffe47b4d))
    windows(149f, 93f, 8, 4, 12.3f)
    rectangle(137f, 82f, 118f, 5f, snow)
    rectangle(172f, 59f, 48f, 104f, brick)
    poly(rust, 165f, 62f, 196f, 39f, 227f, 62f)
    poly(snow, 164f, 59f, 196f, 35f, 228f, 59f, 225f, 62f, 196f, 42f, 167f, 62f)
    drawCircle(cream, 16f, Offset(196f, 69f))
    drawCircle(lerp(snow, Color(0xffffe9b5), sky.night), 12.3f, Offset(196f, 69f))
    fun hand(turn: Float, length: Float, width: Float) {
        val angle = turn * 2 * PI.toFloat()
        drawLine(rust, Offset(196f, 69f), Offset(196f + length * sin(angle), 69f - length * cos(angle)), width, StrokeCap.Round)
    }
    hand(sky.minute / 60f, 9f, 1.5f)
    hand(sky.hour / 12f, 6f, 2.2f)
    rectangle(169f, 87f, 54f, 76f, cream)
    rectangle(166f, 85f, 60f, 5f, snow)
    drawRoundRect(rust, Offset(178f, 98f), Size(36f, 72f), CornerRadius(18f))
    drawRoundRect(glass, Offset(183f, 104f), Size(26f, 66f), CornerRadius(13f))
    rectangle(195f, 105f, 2f, 58f, brick)
    rectangle(182f, 122f, 28f, 3f, brick)
    tree(84f, 164f, 54f)
    tree(54f, 166f, 40f)
    tree(126f, 162f, 40f)
    tree(302f, 162f, 60f)
    tree(334f, 166f, 88f)
}
