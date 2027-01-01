package io.github.chencu404.dongfang.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import io.github.chencu404.dongfang.R
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

// Where the moving parts belong, as shares of the whole picture.
private val girlHand = Rect(.025f, .5611f, .2612f, .8192f)
private val girlBlink = Rect(.3075f, .3754f, .7013f, .4966f)
private val bustBlink = Rect(.2906f, .4625f, .6828f, .6172f)

/** Draws one part of a picture that fills the whole area. */
private fun DrawScope.part(image: ImageBitmap, place: Rect) = drawImage(image,
    dstOffset = IntOffset((place.left * size.width).roundToInt(), (place.top * size.height).roundToInt()),
    dstSize = IntSize((place.width * size.width).roundToInt(), (place.height * size.height).roundToInt()), filterQuality = FilterQuality.Medium)

/** True for the moment in which the eyes are shut. The pauses differ, as they do in people. */
@Composable
private fun blinking(): State<Boolean> {
    val shut = remember { mutableStateOf(false) }
    val motion = LocalMotion.current
    LaunchedEffect(motion) {
        shut.value = false
        if (!motion) return@LaunchedEffect
        var turn = 0
        while (true) {
            // Waiting for a frame first keeps this still while the app is in the background.
            withInfiniteAnimationFrameNanos { }
            delay(longArrayOf(2600, 4300, 3400, 240)[turn++ % 4])
            shut.value = true
            delay(130)
            shut.value = false
        }
    }
    return shut
}

/** The character of the app icon. The sky blue behind it is the second colour of the school emblem. */
@Composable
internal fun Mascot(size: Dp) {
    val shut by blinking()
    val blink = ImageBitmap.imageResource(R.drawable.mascot_blink)
    Box(Modifier.size(size).clip(RoundedCornerShape(size * .32f)).background(if (LocalDark.current) Color(0xff2c5f86) else Color(0xffa9dcf6))) {
        Image(painterResource(R.drawable.mascot), null, Modifier.matchParentSize())
        Canvas(Modifier.matchParentSize()) { if (shut) part(blink, bustBlink) }
    }
}

/** The same character down to the waist. She waves on arrival and whenever she is tapped, and breathes in between. */
@Composable
internal fun Greeter(height: Dp, modifier: Modifier = Modifier) {
    val motion = LocalMotion.current
    val shut by blinking()
    val body = ImageBitmap.imageResource(R.drawable.girl)
    val hand = ImageBitmap.imageResource(R.drawable.girl_hand)
    val blink = ImageBitmap.imageResource(R.drawable.girl_blink)
    var taps by remember { mutableIntStateOf(0) }
    val turn = remember { Animatable(0f) }
    val rise = remember { Animatable(if (motion) 0f else 1f) }
    val breath = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(motion) {
        if (!motion) { rise.snapTo(1f); breath.floatValue = 0f; return@LaunchedEffect }
        rise.animateTo(1f, spring(dampingRatio = .72f, stiffness = Spring.StiffnessLow))
        val start = withInfiniteAnimationFrameNanos { it }
        while (true) breath.floatValue = sin((withInfiniteAnimationFrameNanos { it } - start) / 1e9f * 2 * PI.toFloat() / 4.2f)
    }
    LaunchedEffect(motion, taps) {
        if (!motion) { turn.snapTo(0f); return@LaunchedEffect }
        if (taps == 0) delay(350)
        for (angle in floatArrayOf(-7f, 6f, -7f, 6f, 0f)) turn.animateTo(angle, tween(190))
    }
    Canvas(modifier.height(height).aspectRatio(800f / 1023f).pointerInput(Unit) { detectTapGestures { taps++ } }.graphicsLayer {
        transformOrigin = TransformOrigin(.5f, 1f)
        translationY = (1 - rise.value) * size.height * .3f
        alpha = (rise.value * 1.6f).coerceIn(0f, 1f)
        scaleY = 1 + .004f * breath.floatValue
    }) {
        // The hand turns in the cuff, which belongs to the body and covers the wrist.
        rotate(turn.value, Offset(size.width * .25f, size.height * .775f)) { part(hand, girlHand) }
        part(body, Rect(0f, 0f, 1f, 1f))
        if (shut) part(blink, girlBlink)
    }
}
