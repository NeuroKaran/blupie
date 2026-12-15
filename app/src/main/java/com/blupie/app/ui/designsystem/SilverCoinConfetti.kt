package com.blupie.app.ui.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class ConfettiParticle(
    val isCoin: Boolean,
    val startXFraction: Float,
    val startYFraction: Float,
    val vxNorm: Float,
    val vyNorm: Float,
    val gravityNorm: Float,
    val radiusDp: Float,
    val spinSpeed: Float,
    val wobbleAmpNorm: Float,
    val wobbleFreq: Float,
    val phase: Float,
    val tiltDeg: Float,
    val sparkleColor: Color,
)

/**
 * Full-screen procedural silver rupee coin & sparkle confetti shower rendered on Canvas.
 */
@Composable
fun SilverCoinConfettiOverlay(
    modifier: Modifier = Modifier,
) {
    val colors = BlupieTheme.colors
    val reducedMotion = rememberReducedMotionEnabled()

    val particles = remember(colors) {
        val rng = Random(42)
        val sparklePalette = listOf(
            colors.coinHighlight,
            colors.coinLightSilver,
            colors.cobaltSoft,
            Color.White,
        )
        List(44) { index ->
            val isCoin = index < 20
            val angle = -PI.toFloat() * (0.15f + rng.nextFloat() * 0.70f)
            val speed = if (isCoin) {
                0.38f + rng.nextFloat() * 0.52f
            } else {
                0.42f + rng.nextFloat() * 0.62f
            }
            ConfettiParticle(
                isCoin = isCoin,
                startXFraction = 0.50f + (rng.nextFloat() - 0.5f) * 0.24f,
                startYFraction = 0.34f + (rng.nextFloat() - 0.5f) * 0.08f,
                vxNorm = cos(angle) * speed * 0.75f,
                vyNorm = sin(angle) * speed - 0.12f,
                gravityNorm = if (isCoin) 0.68f + rng.nextFloat() * 0.25f else 0.45f + rng.nextFloat() * 0.22f,
                radiusDp = if (isCoin) 10f + rng.nextFloat() * 8f else 4f + rng.nextFloat() * 4f,
                spinSpeed = (if (rng.nextBoolean()) 1f else -1f) * (3.5f + rng.nextFloat() * 5.0f),
                wobbleAmpNorm = 0.018f + rng.nextFloat() * 0.028f,
                wobbleFreq = 2.0f + rng.nextFloat() * 2.5f,
                phase = rng.nextFloat() * (2f * PI.toFloat()),
                tiltDeg = (rng.nextFloat() - 0.5f) * 50f,
                sparkleColor = sparklePalette[index % sparklePalette.size],
            )
        }
    }

    var elapsedSec by remember { mutableFloatStateOf(if (reducedMotion) 0.55f else 0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        var startNanos = 0L
        while (elapsedSec < 3.6f) {
            val now = withFrameNanos { it }
            if (startNanos == 0L) startNanos = now
            elapsedSec = (now - startNanos) / 1_000_000_000f
        }
    }

    if (elapsedSec >= 3.6f && !reducedMotion) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val t = elapsedSec
        val globalAlpha = when {
            reducedMotion -> 0.85f
            t < 0.12f -> (t / 0.12f).coerceIn(0f, 1f)
            t > 2.6f -> (1f - (t - 2.6f) / 1.0f).coerceIn(0f, 1f)
            else -> 1f
        }
        if (globalAlpha <= 0f) return@Canvas

        particles.forEach { p ->
            val drag = 1f - 0.16f * t.coerceAtMost(1.8f)
            val px = w * (
                p.startXFraction +
                    p.vxNorm * t * drag +
                    sin(t * p.wobbleFreq + p.phase) * p.wobbleAmpNorm
                )
            val py = h * (
                p.startYFraction +
                    p.vyNorm * t +
                    0.5f * p.gravityNorm * t * t
                )

            if (py < -60f || py > h + 60f) return@forEach

            val radiusPx = p.radiusDp.dp.toPx()
            val spin = t * p.spinSpeed + p.phase

            if (p.isCoin) {
                drawMiniSilverCoin(
                    center = Offset(px, py),
                    radius = radiusPx,
                    spinAngle = spin,
                    tiltDeg = p.tiltDeg,
                    alpha = globalAlpha,
                    highlight = colors.coinHighlight,
                    lightSilver = colors.coinLightSilver,
                    midSilver = colors.coinMidSilver,
                    darkRim = colors.coinDarkRim,
                )
            } else {
                val scaleX = abs(cos(spin)).coerceIn(0.22f, 1f)
                rotate(degrees = p.tiltDeg + t * 140f, pivot = Offset(px, py)) {
                    drawRect(
                        color = p.sparkleColor.copy(alpha = 0.88f * globalAlpha),
                        topLeft = Offset(px - radiusPx * scaleX, py - radiusPx * 0.55f),
                        size = Size(radiusPx * 2f * scaleX, radiusPx * 1.1f),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawMiniSilverCoin(
    center: Offset,
    radius: Float,
    spinAngle: Float,
    tiltDeg: Float,
    alpha: Float,
    highlight: Color,
    lightSilver: Color,
    midSilver: Color,
    darkRim: Color,
) {
    val foreshorten = abs(cos(spinAngle)).coerceIn(0.22f, 1f)
    val rx = radius * foreshorten
    val ry = radius

    rotate(degrees = tiltDeg, pivot = center) {
        // Metallic edge thickness cue
        val edgeShift = (1f - foreshorten) * radius * 0.28f
        if (edgeShift > 0.6f) {
            drawOval(
                color = darkRim.copy(alpha = 0.85f * alpha),
                topLeft = Offset(center.x - rx + edgeShift, center.y - ry),
                size = Size(rx * 2f, ry * 2f),
            )
        }

        // Brushed silver coin face
        drawOval(
            brush = Brush.linearGradient(
                colors = listOf(
                    highlight.copy(alpha = alpha),
                    lightSilver.copy(alpha = alpha),
                    midSilver.copy(alpha = alpha),
                    highlight.copy(alpha = alpha),
                ),
                start = Offset(center.x - rx, center.y - ry),
                end = Offset(center.x + rx, center.y + ry),
            ),
            topLeft = Offset(center.x - rx, center.y - ry),
            size = Size(rx * 2f, ry * 2f),
        )

        // Outer specular rim
        drawOval(
            color = Color.White.copy(alpha = 0.72f * alpha),
            topLeft = Offset(center.x - rx, center.y - ry),
            size = Size(rx * 2f, ry * 2f),
            style = Stroke(width = 1.dp.toPx()),
        )

        // Subtle miniature ₹ mark when coin faces viewer
        if (foreshorten > 0.42f) {
            val s = radius * 0.42f
            val rupeePath = Path().apply {
                moveTo(center.x - s * 0.65f * foreshorten, center.y - s * 0.75f)
                lineTo(center.x + s * 0.70f * foreshorten, center.y - s * 0.75f)
                moveTo(center.x - s * 0.65f * foreshorten, center.y - s * 0.25f)
                lineTo(center.x + s * 0.70f * foreshorten, center.y - s * 0.25f)
                moveTo(center.x - s * 0.15f * foreshorten, center.y - s * 0.75f)
                quadraticTo(
                    center.x + s * 0.55f * foreshorten,
                    center.y - s * 0.35f,
                    center.x - s * 0.45f * foreshorten,
                    center.y + s * 0.15f,
                )
                lineTo(center.x + s * 0.50f * foreshorten, center.y + s * 0.85f)
            }
            drawPath(
                path = rupeePath,
                color = darkRim.copy(alpha = 0.78f * alpha),
                style = Stroke(width = (radius * 0.14f).coerceAtLeast(1.2f)),
            )
        }
    }
}

