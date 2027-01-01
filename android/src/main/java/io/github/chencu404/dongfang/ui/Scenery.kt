package io.github.chencu404.dongfang.ui

import android.content.res.Resources
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.chencu404.dongfang.R
import io.github.chencu404.dongfang.model.Sun
import java.lang.ref.SoftReference
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.pow
import kotlin.math.roundToInt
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
    /** Lamps and windows come on while the sun goes down. */
    val lit = ((2f - height) / 7f).coerceIn(0f, 1f)
    /** What the light of the hour leaves of the colours of a clear morning. */
    val light = lerp(lerp(Color(0xffffdcd2), Color.White, day), Color(0xff5a70b4), night).let { if (dark) lerp(it, Color(0xff5a70b4), .5f) else it }
}

private val nightInk = Color(0xff14234a)
private val specks = listOf(.06f to .30f, .13f to .12f, .21f to .42f, .30f to .20f, .38f to .08f, .45f to .33f, .53f to .16f,
    .58f to .44f, .63f to .27f, .71f to .13f, .76f to .38f, .90f to .30f, .95f to .16f, .68f to .52f, .97f to .47f, .34f to .50f)

/**
 * The south gate and the main building in winter. The painting has no sky, so the live one shows behind it. Its lights
 * are a picture of their own. Both are kept as long as memory allows, because every visit to 今日 needs them.
 */
private object Painting {
    /** In its own pixels, without the strip at the left that only wide windows show. */
    const val WIDTH = 1536f
    private var day = SoftReference<ImageBitmap>(null)
    private var lights = SoftReference<ImageBitmap>(null)
    fun day(resources: Resources) = day.get() ?: ImageBitmap.imageResource(resources, R.drawable.campus).also { day = SoftReference(it) }
    fun lights(resources: Resources) = lights.get() ?: ImageBitmap.imageResource(resources, R.drawable.campus_lights).also { lights = SoftReference(it) }
}

/** Seconds of a flurry that starts whenever the app comes to the front, and then lets the screen rest. */
private const val FLURRY = 15f

@Composable
private fun flurry(): FloatState {
    val time = remember { mutableFloatStateOf(0f) }
    val front by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val play = LocalMotion.current && front == Lifecycle.State.RESUMED
    LaunchedEffect(play) {
        // Nothing may hang in the air while the scene stands still.
        time.floatValue = 0f
        if (!play) return@LaunchedEffect
        val start = withInfiniteAnimationFrameNanos { it }
        do time.floatValue = (withInfiniteAnimationFrameNanos { it } - start) / 1e9f while (time.floatValue < FLURRY)
    }
    return time
}

/**
 * The campus at this very minute: the sky follows the sun over Harbin, and windows and lamps light up after dark.
 * Its snow has the colour of the page, so whatever comes below appears to stand on it.
 * The sun stays below [top], where a page may put its buttons. With [company] somebody stands in front of the gate,
 * and sun, moon and clouds are left out because only slices of them would show. [aside] is covered at the right.
 * Sky and buildings follow the page more slowly than the snow in front, by the distance [scrolled].
 */
@Composable
internal fun CampusScene(now: LocalDateTime, modifier: Modifier = Modifier, top: Dp = 0.dp, company: Boolean = false, aside: Dp = 0.dp,
                         scrolled: () -> Int = { 0 }) {
    val dark = LocalDark.current
    val minute = now.truncatedTo(ChronoUnit.MINUTES)
    val sky = remember(minute, dark) { Sky(minute, dark) }
    val ground = colors.background
    val resources = LocalContext.current.resources
    val day = remember { Painting.day(resources) }
    val lights = remember(sky.lit > 0) { if (sky.lit > 0) Painting.lights(resources) else null }
    val time = flurry()
    Box(modifier.clipToBounds()) {
        Canvas(Modifier.matchParentSize().graphicsLayer { translationY = scrolled() * .5f }) { drawSky(sky, top.toPx(), company) }
        if (!company) Canvas(Modifier.matchParentSize().graphicsLayer {
            translationY = scrolled() * .42f
            val part = 1 - time.floatValue / FLURRY
            translationX = (part * part - .5f) * 26.dp.toPx()
        }) { drawClouds(sky) }
        Canvas(Modifier.matchParentSize().graphicsLayer { translationY = scrolled() * .2f }) {
            drawHills(sky)
            drawCampus(day, lights, sky, size.width - aside.toPx(), size.height - 13.dp.toPx(), if (aside > 0.dp) 660.dp.toPx() else spread())
        }
        Canvas(Modifier.matchParentSize()) { drawSnow(ground, sky) }
        Canvas(Modifier.matchParentSize()) { drawFlakes(time.floatValue) }
    }
}

/**
 * The campus behind a whole lock screen. The sky above stays dark enough for a white clock, and the buildings keep to
 * the lowest [room] pixels.
 */
internal fun paintCampus(canvas: android.graphics.Canvas, resources: Resources, width: Int, height: Int, room: Float, dark: Boolean) {
    val sky = Sky(LocalDateTime.of(2026, 1, 1, if (dark) 22 else 10, 10), dark)
    val u = width / 411f
    CanvasDrawScope().draw(Density(u), LayoutDirection.Ltr, Canvas(canvas), Size(width.toFloat(), height.toFloat())) {
        drawSky(sky, 0f, true)
        drawHills(sky)
        val day = Painting.day(resources)
        drawCampus(day, Painting.lights(resources).takeIf { sky.lit > 0 }, sky, size.width, size.height - 13 * u,
            minOf(size.width * .9f, (room - 20 * u) / day.height * Painting.WIDTH))
        drawSnow(paper(dark).page, sky)
    }
}

/** The width of the campus. On a tablet it keeps to the right, and low enough for the text on its left. */
private fun DrawScope.spread() = if (size.width > 600.dp.toPx()) 560.dp.toPx() else size.width * 1.02f

/** The painting with its lower right corner at [right] and [bottom], so large that its main part is [width] wide. */
private fun DrawScope.drawCampus(day: ImageBitmap, lights: ImageBitmap?, sky: Sky, right: Float, bottom: Float, width: Float) {
    val k = width / Painting.WIDTH
    val area = IntSize((day.width * k).roundToInt(), (day.height * k).roundToInt())
    val corner = IntOffset((right - area.width).roundToInt(), (bottom - area.height).roundToInt())
    drawImage(day, dstOffset = corner, dstSize = area, colorFilter = ColorFilter.tint(sky.light, BlendMode.Modulate), filterQuality = FilterQuality.Medium)
    if (lights != null) drawImage(lights, dstOffset = corner, dstSize = area, alpha = sky.lit, filterQuality = FilterQuality.Medium)
}

/** Each flake falls once. Near ones are larger and faster. */
private fun DrawScope.drawFlakes(time: Float) {
    if (time <= 0f || time >= FLURRY) return
    val u = 1.dp.toPx()
    for (i in 0 until 34) {
        val near = (i * 7 % 10) / 10f
        val length = 7.5f - 3 * near
        val part = (time - (i * 37 % 34) / 34f * (FLURRY - 7.5f)) / length
        if (part <= 0f || part >= 1f) continue
        val x = ((i * 61 % 100) / 100f + .05f * part) * size.width + sin(part * 7 + i) * (4 + 5 * near) * u
        drawCircle(Color.White.copy(alpha = (.45f + .4f * near) * (minOf(part, 1 - part) * 6).coerceAtMost(1f)), (.9f + 1.5f * near) * u,
            Offset(x, size.height * part))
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
    // Between the main building and the gate, clear of the text even on a narrow screen.
    val x = size.width - spread() * .305f
    if (sky.night > 0f) {
        val moon = Offset(x + 8 * u, maxOf(size.height * .4f, top + 22 * u))
        drawCircle(Brush.radialGradient(listOf(Color(0xffcfe0ff).copy(alpha = .3f * sky.night), Color.Transparent), moon, 46 * u), 46 * u, moon)
        val disc = Path().apply { addOval(Rect(moon, 13 * u)) }
        val bite = Path().apply { addOval(Rect(moon + Offset(7 * u, -4.5f * u), 11.5f * u)) }
        drawPath(Path.combine(PathOperation.Difference, disc, bite), Color(0xfffff0c4).copy(alpha = sky.night))
    }
    val horizon = size.height - 58 * u
    val room = (horizon - top - 24 * u).coerceAtLeast(20 * u)
    if (sky.height > -5) {
        // The square root spreads out the low winter sun, which never climbs above 21°.
        val lift = if (sky.height > 0) (sky.height / 68).pow(.55f) * room else sky.height * 7 * u
        val center = Offset(x, horizon - lift)
        val disc = lerp(Color(0xffff9a5c), Color(0xffffedb8), sky.day)
        drawCircle(Brush.radialGradient(listOf(disc.copy(alpha = .6f), disc.copy(alpha = .18f), Color.Transparent), center, 74 * u), 74 * u, center)
        drawCircle(disc, 19 * u, center)
    }
}

private fun DrawScope.drawClouds(sky: Sky) {
    val u = 1.dp.toPx()
    val color = lerp(Color.White, sky.tint.low, .2f)
    fun cloud(right: Float, y: Float, s: Float) {
        val x = size.width - right * u
        drawPath(Path().apply {
            moveTo(x, y)
            cubicTo(x + 2 * s, y - 8 * s, x + 12 * s, y - 11 * s, x + 20 * s, y - 9 * s)
            cubicTo(x + 24 * s, y - 25 * s, x + 46 * s, y - 29 * s, x + 56 * s, y - 15 * s)
            cubicTo(x + 68 * s, y - 21 * s, x + 82 * s, y - 14 * s, x + 82 * s, y - 6 * s)
            cubicTo(x + 90 * s, y - 7 * s, x + 98 * s, y - 4 * s, x + 100 * s, y)
            close()
        }, Brush.verticalGradient(listOf(color, color.copy(alpha = 0f)), y - 26 * s, y), .2f + .62f * (1 - sky.night))
    }
    cloud(86f, size.height * .37f, .78f * u)
    cloud(138f, size.height * .5f, .46f * u)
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
        // The shade only shows around the one who stands there, and fades away towards the open side.
        for ((lift, color) in listOf(.17f to Brush.horizontalGradient(.3f to shade.copy(alpha = 0f), .62f to shade), 0f to SolidColor(ground))) drawPath(Path().apply {
            moveTo(0f, h)
            lineTo(0f, h * (.98f - lift))
            cubicTo(w * .3f, h * (.98f - lift), w * .44f, h * (.46f - lift), w * .62f, h * (.34f - lift))
            cubicTo(w * .76f, h * (.24f - lift), w * .86f, h * (.52f - lift), w, h * (.36f - lift))
            lineTo(w, h)
            close()
        }, color)
    }
}
