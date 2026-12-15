package com.blupie.app.ui.designsystem

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Motion choreography tokens:
 * - Decisive ease-out curves with zero bounce/overshoot slop
 * - GPU-only transforms (translationY, scale, alpha)
 * - Automatic reduced-motion support respecting system Animator Duration Scale
 */
object BlupieMotion {
    val EaseUi = CubicBezierEasing(0.20f, 0.80f, 0.20f, 1.0f)
    val EaseEnter = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

    const val DurationPressMs = 90
    const val DurationReleaseMs = 130
    const val DurationUiMs = 200
    const val DurationEnterMs = 540
    const val DurationDigitRollMs = 460
    const val StaggerStepMs = 55L
    const val PressScale = 0.985f
}

@Volatile
private var cachedReducedMotion: Boolean? = null

@Composable
fun rememberReducedMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember {
        cachedReducedMotion ?: runCatching {
            Settings.Global.getFloat(
                context.applicationContext.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false).also { cachedReducedMotion = it }
    }
}

/**
 * One-shot entrance choreography for above-the-fold hero and primary sections.
 * Never re-triggers on scroll or recomposition; respects reduced-motion settings.
 */
fun Modifier.blupieEntrance(
    index: Int = 0,
    riseDistance: Dp = 14.dp,
): Modifier = composed {
    val reducedMotion = rememberReducedMotionEnabled()
    var visible by rememberSaveable { mutableStateOf(reducedMotion) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            visible = true
        } else if (!visible) {
            val delayMs = (index.coerceIn(0, 6) * BlupieMotion.StaggerStepMs)
            if (delayMs > 0L) delay(delayMs)
            visible = true
        }
    }

    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (reducedMotion) 0 else BlupieMotion.DurationEnterMs,
            easing = BlupieMotion.EaseEnter,
        ),
        label = "entranceProgress_$index",
    )

    graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * riseDistance.toPx()
    }
}

/**
 * Restrained tactile press micro-interaction (0.985x scale sink, zero overshoot).
 */
fun Modifier.blupieTactilePress(
    enabled: Boolean = true,
    pressedScale: Float = BlupieMotion.PressScale,
): Modifier = composed {
    val reducedMotion = rememberReducedMotionEnabled()
    var isPressed by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !reducedMotion) pressedScale else 1f,
        animationSpec = tween(
            durationMillis = if (isPressed) BlupieMotion.DurationPressMs else BlupieMotion.DurationReleaseMs,
            easing = BlupieMotion.EaseUi,
        ),
        label = "tactilePress",
    )

    this
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            detectTapGestures(
                onPress = {
                    isPressed = true
                    tryAwaitRelease()
                    isPressed = false
                },
            )
        }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
}

/**
 * Slot-machine rolling currency readout.
 * When digits change, each digit reel spins through intermediate digits and locks in with
 * staggered deceleration, while currency symbols and punctuation stay anchored.
 */
@Composable
fun RollingRupeeText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    slotSpin: Boolean = true,
) {
    val reducedMotion = rememberReducedMotionEnabled()
    if (reducedMotion) {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = 1,
            modifier = modifier,
        )
        return
    }

    var lastText by remember { mutableStateOf(text) }
    var spinGeneration by remember { mutableIntStateOf(0) }
    if (text != lastText) {
        spinGeneration += 1
        lastText = text
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        text.forEachIndexed { index, ch ->
            val reverseIndex = text.length - 1 - index
            if (ch.isDigit()) {
                key("digit_$reverseIndex") {
                    SlotMachineDigit(
                        targetChar = ch,
                        slotIndex = index,
                        spinGeneration = spinGeneration,
                        style = style,
                        color = color,
                        slotSpin = slotSpin,
                    )
                }
            } else {
                key("sep_$reverseIndex") {
                    Text(
                        text = ch.toString(),
                        style = style,
                        color = color,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SlotMachineDigit(
    targetChar: Char,
    slotIndex: Int,
    spinGeneration: Int,
    style: TextStyle,
    color: Color,
    slotSpin: Boolean = true,
) {
    val targetDigit = targetChar.digitToIntOrNull() ?: 0
    // Newly appearing digits during a spin start from 0 so they roll into their target digit
    var previousDigit by remember { mutableIntStateOf(if (slotSpin && spinGeneration > 0) 0 else targetDigit) }
    var lineHeightPx by remember { mutableIntStateOf(0) }
    val spinProgress = remember { Animatable(1f) }

    val delta = (targetDigit - previousDigit + 10) % 10
    val steps = when {
        spinGeneration == 0 -> 0
        slotSpin -> 10 + delta // Full 10-digit reel rotation + delta on every digit (including after decimal)
        else -> delta
    }

    LaunchedEffect(spinGeneration, targetDigit) {
        if (steps > 0) {
            spinProgress.snapTo(0f)
            spinProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = if (slotSpin) {
                        1050 + (slotIndex * 90).coerceAtMost(810)
                    } else {
                        220
                    },
                    easing = CubicBezierEasing(0.24f, 0.88f, 0.26f, 1f),
                ),
            )
            previousDigit = targetDigit
        } else {
            previousDigit = targetDigit
        }
    }
    val isSpinning = steps > 0 && spinProgress.value < 0.999f && lineHeightPx > 0
    val floatStep = spinProgress.value * steps
    val currentStep = floatStep.toInt()
    val fraction = floatStep - currentStep
    val visibleDigit = (previousDigit + currentStep) % 10
    val nextDigit = (visibleDigit + 1) % 10

    Box(
        modifier = Modifier
            .clipToBounds()
            .onSizeChanged { size ->
                if (size.height > 0) lineHeightPx = size.height
            },
        contentAlignment = Alignment.Center,
    ) {
        // Anchors exact tabular width & height
        Text(
            text = targetChar.toString(),
            style = style,
            color = color,
            maxLines = 1,
            modifier = Modifier.alpha(if (isSpinning) 0f else 1f),
        )

        if (isSpinning) {
            Text(
                text = visibleDigit.toString(),
                style = style,
                color = color,
                maxLines = 1,
                modifier = Modifier
                    .alpha(1f - fraction * 0.35f)
                    .offset {
                        IntOffset(0, -(fraction * lineHeightPx).roundToInt())
                    },
            )
            Text(
                text = nextDigit.toString(),
                style = style,
                color = color,
                maxLines = 1,
                modifier = Modifier
                    .alpha(0.65f + fraction * 0.35f)
                    .offset {
                        IntOffset(0, ((1f - fraction) * lineHeightPx).roundToInt())
                    },
            )
        }
    }
}

