package io.github.chencu404.dongfang.ui

import android.animation.ValueAnimator
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.model.*

// Snow, ink and the two blues of the school emblem. The orange of the rising sun marks "now" and nothing else.
private val Day = lightColorScheme(
    primary = Color(0xff0b318f), onPrimary = Color.White,
    primaryContainer = Color(0xffdbe8fb), onPrimaryContainer = Color(0xff0b318f),
    secondary = Color(0xff0e78ad), onSecondary = Color.White,
    secondaryContainer = Color(0xffd6effc), onSecondaryContainer = Color(0xff0b4a6e),
    tertiary = Color(0xffb5480b), onTertiary = Color.White,
    tertiaryContainer = Color(0xffffe7d6), onTertiaryContainer = Color(0xff8a3606),
    background = Color(0xfff3f6fb), onBackground = Color(0xff16213a),
    surface = Color.White, onSurface = Color(0xff16213a),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xffe8edf5),
    surfaceVariant = Color(0xffe8edf5), onSurfaceVariant = Color(0xff56637b),
    inverseSurface = Color(0xff16213a), inverseOnSurface = Color(0xfff3f6fb), inversePrimary = Color(0xffa3c5ff),
    outline = Color(0xff8b98ae), outlineVariant = Color(0xffdce3ee),
    error = Color(0xffbf2f26), errorContainer = Color(0xfffde8e5), onErrorContainer = Color(0xff8f211a)
)
private val Night = darkColorScheme(
    primary = Color(0xffa3c5ff), onPrimary = Color(0xff0a2560),
    primaryContainer = Color(0xff21407f), onPrimaryContainer = Color(0xffd7e5ff),
    secondary = Color(0xff86d3f6), onSecondary = Color(0xff06344d),
    secondaryContainer = Color(0xff133f5c), onSecondaryContainer = Color(0xffbfe6fb),
    tertiary = Color(0xffffb27d), onTertiary = Color(0xff4a1f04),
    tertiaryContainer = Color(0xff4a2a17), onTertiaryContainer = Color(0xffffd9bf),
    background = Color(0xff101829), onBackground = Color(0xffeaf0fa),
    surface = Color(0xff1a2438), onSurface = Color(0xffeaf0fa),
    surfaceContainerLowest = Color(0xff101829), surfaceContainerLow = Color(0xff1a2438), surfaceContainer = Color(0xff212d44),
    surfaceContainerHigh = Color(0xff212d44), surfaceContainerHighest = Color(0xff2b3853),
    surfaceVariant = Color(0xff25314a), onSurfaceVariant = Color(0xffadbad0),
    inverseSurface = Color(0xffeaf0fa), inverseOnSurface = Color(0xff16213a), inversePrimary = Color(0xff0b318f),
    outline = Color(0xff7584a0), outlineVariant = Color(0xff303d57),
    error = Color(0xffffb4a9), errorContainer = Color(0xff551f1b), onErrorContainer = Color(0xffffd9d3)
)

/** Page, card, text, quiet text and empty cell, for pictures and widgets that are drawn without a theme. */
internal class Paper(val page: Color, val card: Color, val text: Color, val soft: Color, val empty: Color)
internal fun paper(dark: Boolean) = (if (dark) Night else Day).run {
    Paper(background, surface, onSurface, onSurfaceVariant, if (dark) surfaceVariant else background)
}

internal val colors: ColorScheme @Composable get() = MaterialTheme.colorScheme
internal val type: Typography @Composable get() = MaterialTheme.typography

internal val CardShape = RoundedCornerShape(20.dp)
internal val ButtonShape = RoundedCornerShape(14.dp)
internal val CellShape = RoundedCornerShape(9.dp)

// Every line takes exactly its height, so digits and Chinese characters side by side stay level.
private val EvenLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp, lineHeightStyle = EvenLines)

// Chinese text needs no extra letter spacing, which the Material defaults add for Latin.
private val scale = Typography(
    displaySmall = text(28, 36, FontWeight.Bold), headlineMedium = text(26, 34, FontWeight.Bold),
    headlineSmall = text(19, 27, FontWeight.Bold), titleLarge = text(20, 28, FontWeight.Bold),
    titleMedium = text(17, 24, FontWeight.SemiBold), titleSmall = text(15, 22, FontWeight.SemiBold),
    bodyLarge = text(15, 22), bodyMedium = text(14, 21), bodySmall = text(13, 19),
    labelLarge = text(14, 20, FontWeight.Medium), labelMedium = text(12, 17, FontWeight.Medium),
    labelSmall = text(11, 15, FontWeight.Medium)
)
/** Digits of equal width, so that times line up in columns. */
internal const val DIGITS = "tnum"

internal val LocalDark = staticCompositionLocalOf { false }
internal val LocalMotion = staticCompositionLocalOf { true }

/** Quick at first, then a long soft stop. */
internal val Arriving = CubicBezierEasing(.05f, .7f, .1f, 1f)

/** How things settle after a tap, or at once where animations are switched off. */
@Composable
internal fun <T> settle(): FiniteAnimationSpec<T> =
    if (LocalMotion.current) spring(dampingRatio = .82f, stiffness = Spring.StiffnessMediumLow) else snap()

/** Set while a dark picture reaches behind the status bar. */
private val LocalLightIcons = staticCompositionLocalOf<MutableState<Boolean>?> { null }

@Composable
internal fun LightStatusIcons(light: Boolean) {
    val state = LocalLightIcons.current ?: return
    DisposableEffect(light) {
        state.value = light
        onDispose { state.value = false }
    }
}

/** Primary, its text, primary container and its text, in light and dark. */
internal fun Accent.tones(dark: Boolean): List<Color> = when (this) {
    Accent.EMBLEM -> (if (dark) Night else Day).run { listOf(primary, onPrimary, primaryContainer, onPrimaryContainer) }
    Accent.SUNSET -> if (dark) listOf(Color(0xffffa981), Color(0xff471800), Color(0xff522919), Color(0xffffceae))
        else listOf(Color(0xffc2430f), Color.White, Color(0xffffeadc), Color(0xff923817))
    Accent.LAKE -> if (dark) listOf(Color(0xff9ecbff), Color(0xff00325a), Color(0xff1c3a57), Color(0xffd0e4ff))
        else listOf(Color(0xff1f66a8), Color.White, Color(0xffe0eefc), Color(0xff174b7c))
    Accent.PINE -> if (dark) listOf(Color(0xff8fd8b5), Color(0xff00391f), Color(0xff1c4433), Color(0xffbdeed3))
        else listOf(Color(0xff1f7352), Color.White, Color(0xffdff3e8), Color(0xff17553d))
    Accent.PLUM -> if (dark) listOf(Color(0xffe5b6e8), Color(0xff43194a), Color(0xff4c2f51), Color(0xfff7d8f8))
        else listOf(Color(0xff8a3f8f), Color.White, Color(0xfff8e6f8), Color(0xff69306d))
}

private const val CLEAR = android.graphics.Color.TRANSPARENT
/** The pages reach behind both bars and bring their own background. */
private fun bar(dark: Boolean) = if (dark) SystemBarStyle.dark(CLEAR) else SystemBarStyle.light(CLEAR, CLEAR)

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
    val lightIcons = remember { mutableStateOf(false) }
    val activity = LocalActivity.current as? ComponentActivity
    if (activity != null) {
        val picture = lightIcons.value
        // The app can be dark while the system is not, so the icons of both bars follow the app.
        DisposableEffect(activity, dark, picture) {
            activity.enableEdgeToEdge(bar(dark || picture), bar(dark))
            onDispose { }
        }
    }
    CompositionLocalProvider(LocalDark provides dark, LocalMotion provides (settings.motion && ValueAnimator.areAnimatorsEnabled()), LocalLightIcons provides lightIcons) {
        MaterialTheme(colorScheme = scheme, typography = scale, content = content)
    }
}

/** As many as [TINTS]. */
private val palettes = listOf(
    Color(0xffe0ecff) to Color(0xff24548c), Color(0xffffe6d5) to Color(0xffa33d1a),
    Color(0xffeae6ff) to Color(0xff5d4396), Color(0xffd8f2e7) to Color(0xff166049),
    Color(0xffffefc6) to Color(0xff7b5212), Color(0xffffe0e8) to Color(0xff9b3152)
)

internal fun tones(index: Int, dark: Boolean): Pair<Color, Color> {
    val pair = palettes[Math.floorMod(index, palettes.size)]
    return if (dark) pair.second.copy(alpha = .52f) to pair.first else pair
}

internal fun lessonTones(lesson: Lesson, dark: Boolean) = tones(lesson.color, dark)

@Composable
internal fun palette() = palettes.indices.map { tones(it, LocalDark.current) }

/** Background and text of any plan, the same on every screen. */
@Composable
internal fun planTones(plan: Plan): Pair<Color, Color> = when (plan) {
    is Lesson -> lessonTones(plan, LocalDark.current)
    is Sitting -> colors.primary to colors.onPrimary
    is Event -> plan.entry.color?.let { tones(it, LocalDark.current) } ?: (colors.secondaryContainer to colors.onSecondaryContainer)
}
