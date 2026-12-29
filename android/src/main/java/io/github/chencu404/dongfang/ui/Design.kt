package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.view.WindowCompat
import io.github.chencu404.dongfang.model.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.R

private val Day = lightColorScheme(
    primary = Color(0xffc9481c), onPrimary = Color.White,
    primaryContainer = Color(0xffffeadc), onPrimaryContainer = Color(0xff923817),
    secondary = Color(0xff257267), secondaryContainer = Color(0xffe1f4ed),
    onSecondaryContainer = Color(0xff21594f),
    background = Color(0xfffaf8f4), onBackground = Color(0xff282925),
    surface = Color.White, onSurface = Color(0xff282925),
    surfaceContainerHigh = Color.White, // Dialog background
    surfaceVariant = Color(0xfff5f4f0), onSurfaceVariant = Color(0xff686963),
    outline = Color(0xffa9a7a0), outlineVariant = Color(0xffebe8e1),
    errorContainer = Color(0xffffebe8), onErrorContainer = Color(0xff922923)
)
private val Night = darkColorScheme(
    primary = Color(0xffffa981), onPrimary = Color(0xff471800),
    primaryContainer = Color(0xff522919), onPrimaryContainer = Color(0xffffceae),
    secondary = Color(0xff89dac9), secondaryContainer = Color(0xff183e38),
    onSecondaryContainer = Color(0xffadf3df),
    background = Color(0xff161716), onBackground = Color(0xfff4efe9),
    surface = Color(0xff222422), onSurface = Color(0xfff4efe9),
    surfaceContainerHigh = Color(0xff292b29),
    surfaceVariant = Color(0xff30322f), onSurfaceVariant = Color(0xffc4c3bc),
    outline = Color(0xff848680), outlineVariant = Color(0xff383b36),
    errorContainer = Color(0xff551e1b), onErrorContainer = Color(0xffffc5bd)
)
internal val colors: ColorScheme @Composable get() = MaterialTheme.colorScheme
internal val CardShape = RoundedCornerShape(24.dp)
internal val ButtonShape = RoundedCornerShape(16.dp)

internal val LocalDark = staticCompositionLocalOf { false }

/** Primary, primary container and its text, in light and dark. The sunset values are the original palette. */
internal fun Accent.tones(dark: Boolean): List<Color> = when (this) {
    Accent.SUNSET -> if (dark) listOf(Color(0xffffa981), Color(0xff471800), Color(0xff522919), Color(0xffffceae))
        else listOf(Color(0xffc9481c), Color.White, Color(0xffffeadc), Color(0xff923817))
    Accent.LAKE -> if (dark) listOf(Color(0xff9ecbff), Color(0xff00325a), Color(0xff1c3a57), Color(0xffd0e4ff))
        else listOf(Color(0xff1f66a8), Color.White, Color(0xffe0eefc), Color(0xff174b7c))
    Accent.PINE -> if (dark) listOf(Color(0xff8fd8b5), Color(0xff00391f), Color(0xff1c4433), Color(0xffbdeed3))
        else listOf(Color(0xff1f7352), Color.White, Color(0xffdff3e8), Color(0xff17553d))
    Accent.PLUM -> if (dark) listOf(Color(0xffe5b6e8), Color(0xff43194a), Color(0xff4c2f51), Color(0xfff7d8f8))
        else listOf(Color(0xff8a3f8f), Color.White, Color(0xfff8e6f8), Color(0xff69306d))
}

@Composable
internal fun DongfangTheme(settings: Settings = Settings(), content: @Composable () -> Unit) {
    val dark = when (settings.mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val (main, onMain, soft, onSoft) = settings.accent.tones(dark)
    val scheme = (if (dark) Night else Day).copy(primary = main, onPrimary = onMain,
        primaryContainer = soft, onPrimaryContainer = onSoft)
    val window = LocalActivity.current?.window
    if (window != null) SideEffect {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    CompositionLocalProvider(LocalDark provides dark) { MaterialTheme(colorScheme = scheme, content = content) }
}

private val palettes = listOf(
    Color(0xffe5efff) to Color(0xff25588e), Color(0xffffead9) to Color(0xffaa411d),
    Color(0xffeeebff) to Color(0xff644798), Color(0xffddf3ea) to Color(0xff17634d),
    Color(0xfffff2d1) to Color(0xff835714), Color(0xffffe3ea) to Color(0xffa03355)
)

internal fun tones(index: Int, dark: Boolean): Pair<Color, Color> {
    val pair = palettes[Math.floorMod(index, palettes.size)]
    return if (dark) pair.second.copy(alpha = .52f) to pair.first else pair
}

/** The sixth colour is only used when chosen by hand, so automatic colours stay as they were. */
internal fun lessonTones(lesson: Lesson, dark: Boolean) =
    tones(lesson.color ?: Math.floorMod(lesson.course.name.hashCode(), 5), dark)

@Composable
internal fun palette() = palettes.indices.map { tones(it, LocalDark.current) }

@Composable
internal fun Brand(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Image(painterResource(R.drawable.mark), null, Modifier.size(39.dp).clip(RoundedCornerShape(13.dp)))
        Column {
            Text("东方课表", fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 24.sp)
            Text("黑龙江东方学院 · 非官方", color = colors.onSurfaceVariant, fontSize = 11.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = CardShape, color = colors.surface) {
        Column(Modifier.padding(18.dp), content = content)
    }
}

@Composable
internal fun Notice(message: String, error: Boolean = false, action: String? = null, onClick: () -> Unit = {}) {
    val ink = if (error) colors.onErrorContainer else colors.onPrimaryContainer
    Surface(shape = ButtonShape, color = if (error) colors.errorContainer else colors.primaryContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = ink)
            Text(message, Modifier.weight(1f), color = ink, fontSize = 13.sp, lineHeight = 20.sp)
            if (action != null) TextButton(onClick, contentPadding = PaddingValues(2.dp)) {
                Text(action, color = ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
}

/** Original winter campus illustration, drawn directly by Compose at the current display density. */
@Composable
internal fun CampusScene(modifier: Modifier = Modifier) {
    val night = LocalDark.current
    Canvas(modifier) {
        val k = minOf(size.width / 390f, size.height / 178f)
        val sky = if (night) 0.65f else 1f
        withTransform({
            translate((size.width - 390 * k) / 2, size.height - 178 * k)
            scale(k, k, Offset.Zero)
        }) {
            fun tint(value: Long) = Color(value).copy(alpha = sky)
            fun rectangle(x: Float, y: Float, width: Float, height: Float, color: Color) {
                drawRect(color, Offset(x, y), Size(width, height))
            }
            fun poly(color: Color, vararg coords: Float) {
                val p = Path().apply {
                    moveTo(coords[0], coords[1])
                    for (i in 2 until coords.size step 2) lineTo(coords[i], coords[i+1])
                    close()
                }
                drawPath(p, color)
            }
            val snow = tint(if (night) 0xffb6cbd8 else 0xfffff9ee)
            val cream = tint(0xffffe3ad)
            val brick = tint(0xffba5135)
            val rust = tint(0xff85392f)
            val slate = tint(0xff4f5952)
            val pine = tint(0xff245852)
            val green = tint(0xff4c8071)
            val sun = if (night) listOf(Color(0xffffecbc), Color(0xffeea051))
                else listOf(Color(0xffffc967), Color(0xffff8643))
            drawCircle(Brush.verticalGradient(sun, 17f, 140f), 65f, Offset(211f, 85f))
            fun cloud(x: Float, y: Float, s: Float) {
                val c = snow.copy(alpha = if (night) .22f else .86f)
                drawPath(Path().apply {
                    moveTo(x, y)
                    quadraticTo(x + s * 7, y - 9 * s, x + 18 * s, y - 8 * s)
                    cubicTo(x + 31 * s, y - 28 * s, x + 53 * s, y - 24 * s, x + 61 * s, y - 7 * s)
                    quadraticTo(x + 75 * s, y - 9 * s, x + 84 * s, y)
                    close()
                }, c)
            }
            cloud(34f, 72f, 1.2f)
            cloud(259f, 51f, .84f)
            cloud(314f, 87f, .52f)
            for ((x,y) in listOf(118f to 25f, 142f to 37f, 290f to 15f)) {
                drawPath(Path().apply {
                    moveTo(x, y)
                    quadraticTo(x + 6, y + 1, x + 8, y + 5)
                    quadraticTo(x + 11, y - 1, x + 18, y - 2)
                }, if (night) snow else rust, style = Stroke(1.9f, cap = StrokeCap.Round))
            }
            poly(tint(0xffffce97), 0f, 162f, 0f, 124f, 38f, 95f, 66f, 114f, 102f, 93f,
                280f, 119f, 332f, 90f, 390f, 119f, 390f, 172f)
            fun tree(x: Float, base: Float, height: Float) {
                rectangle(x - 1.7f, base - height * .6f, 3.4f, height * .6f, rust)
                for (i in 2 downTo 0) {
                    val top = base - height * (1f - i * .225f)
                    val w = height * (.134f + i * .052f)
                    val bottom = top + height * .42f
                    poly(pine, x, top, x + w, bottom, x, bottom - 2f, x - w, bottom)
                    poly(green, x, top, x - w, bottom, x, bottom - 2f)
                    poly(snow, x, top, x - w * .65f, top + height * .27f,
                        x, top + height * .21f, x + w * .54f, top + height * .23f)
                }
            }
            tree(29f, 165f, 74f)
            tree(360f, 160f, 87f)
            fun windows(x: Float, y: Float, across: Int, down: Int, step: Float) {
                for (i in 0 until across) for (j in 0 until down) {
                    val wx = x + i * step
                    val wy = y + j * 16
                    rectangle(wx, wy, 6.5f, 10.8f, if (night) cream else slate)
                    rectangle(wx, wy, 6.5f, 4.6f, tint(0xfff7bd7c))
                    rectangle(wx - 1, wy + 10.4f, 8.5f, 1.7f, cream)
                }
            }
            for (origin in listOf(67f, 240f)) {
                rectangle(origin, 101f, 85f, 56f, brick)
                rectangle(origin, 97f, 85f, 6f, rust)
                rectangle(origin-3, 94f, 91f, 5f, snow)
                windows(origin+5, 106f, 7, 3, 11.4f)
                for (x in listOf(origin, origin+36, origin+80)) rectangle(x, 103f, 3f, 52f, cream)
            }
            rectangle(138f, 83f, 116f, 75f, rust)
            rectangle(143f, 88f, 106f, 67f, tint(0xffe47b4d))
            windows(149f, 93f, 8, 4, 12.3f)
            rectangle(137f, 82f, 118f, 5f, snow)
            rectangle(172f, 59f, 48f, 96f, brick)
            poly(rust, 165f, 62f, 196f, 39f, 227f, 62f)
            poly(snow, 164f, 59f, 196f, 35f, 228f, 59f, 225f, 62f, 196f, 42f, 167f, 62f)
            drawCircle(cream, 16f, Offset(196f, 69f))
            drawCircle(snow, 12.3f, Offset(196f, 69f))
            drawLine(rust, Offset(196f,62f), Offset(196f,69f), 2f, StrokeCap.Round)
            drawLine(rust, Offset(196f,69f), Offset(201f,72f), 2f, StrokeCap.Round)
            rectangle(169f, 87f, 54f, 65f, cream)
            rectangle(166f, 85f, 60f, 5f, snow)
            drawRoundRect(rust, Offset(178f, 98f), Size(36f, 72f), CornerRadius(18f))
            drawRoundRect(slate, Offset(183f, 104f), Size(26f, 66f), CornerRadius(13f))
            rectangle(195f, 105f, 2f, 46f, brick)
            rectangle(182f, 122f, 28f, 3f, brick)
            for (i in 0..2) rectangle(164f-i*5, 149f+i*4, 64f+i*10, 4f, if (i == 1) cream else snow)
            tree(81f, 162f, 82f)
            tree(54f, 170f, 53f)
            tree(125f, 159f, 42f)
            tree(302f, 160f, 65f)
            tree(338f, 165f, 95f)
            tree(378f, 174f, 54f)
            val bank = if (night) Color(0xff45504e) else Color(0xfffff9f1)
            drawPath(Path().apply {
                moveTo(0f, 142f)
                cubicTo(98f, 161f, 149f, 148f, 197f, 158f)
                quadraticTo(268f, 171f, 390f, 143f)
                lineTo(390f, 178f)
                lineTo(0f, 178f)
                close()
            }, bank)
            drawPath(Path().apply {
                moveTo(160f, 178f)
                quadraticTo(260f, 162f, 390f, 162f)
                lineTo(390f,178f)
                close()
            }, tint(0xffffd5b3))
        }
    }
}
