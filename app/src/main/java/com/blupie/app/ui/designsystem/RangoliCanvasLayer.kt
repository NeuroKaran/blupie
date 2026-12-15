package com.blupie.app.ui.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 100% original procedural Indian Rangoli / Kolam mandala drawn via polar-symmetric vector paths.
 * Infinitely sharp at any DPI with zero third-party image assets.
 */
@Composable
fun RangoliMandala(
    modifier: Modifier = Modifier,
    strokeColor: Color = BlupieTheme.colors.rangoliStroke,
    dotColor: Color = BlupieTheme.colors.rangoliDot,
    alpha: Float = 1f,
    rotationDegrees: Float = 0f,
    petalCount: Int = 12,
) {
    Canvas(modifier = modifier) {
        val radius = min(size.width, size.height) * 0.48f
        if (radius <= 0f) return@Canvas
        val cx = size.width / 2f
        val cy = size.height / 2f
        val center = Offset(cx, cy)

        val thinStroke = Stroke(width = 1.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val mediumStroke = Stroke(width = 1.75.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val activeStroke = strokeColor.copy(alpha = strokeColor.alpha * alpha)
        val activeFill = strokeColor.copy(alpha = strokeColor.alpha * 0.22f * alpha)
        val activeDot = dotColor.copy(alpha = dotColor.alpha * alpha)

        rotate(degrees = rotationDegrees, pivot = center) {
            // Concentric structural rings
            drawCircle(color = activeStroke, radius = radius * 0.34f, center = center, style = thinStroke)
            drawCircle(color = activeStroke, radius = radius * 0.42f, center = center, style = thinStroke)
            drawCircle(color = activeStroke, radius = radius * 0.62f, center = center, style = thinStroke)
            drawCircle(color = activeStroke, radius = radius * 0.80f, center = center, style = thinStroke)

            val stepDeg = 360f / petalCount

            // Inner scalloped Kolam petals (r = 0.34..0.58)
            for (i in 0 until petalCount) {
                val angle = i * stepDeg
                rotate(degrees = angle, pivot = center) {
                    drawLotusPetal(
                        cx = cx,
                        cy = cy,
                        innerR = radius * 0.36f,
                        outerR = radius * 0.59f,
                        halfSpread = radius * 0.105f,
                        strokeColor = activeStroke,
                        fillColor = activeFill,
                        stroke = thinStroke,
                    )
                }
            }

            // Outer pointed Rangoli lotus petals offset by half step (r = 0.56..0.98)
            for (i in 0 until petalCount) {
                val angle = i * stepDeg + (stepDeg / 2f)
                rotate(degrees = angle, pivot = center) {
                    drawLotusPetal(
                        cx = cx,
                        cy = cy,
                        innerR = radius * 0.58f,
                        outerR = radius * 0.98f,
                        halfSpread = radius * 0.16f,
                        strokeColor = activeStroke,
                        fillColor = activeFill,
                        stroke = mediumStroke,
                    )

                    // Inner sub-arch inside each outer petal
                    drawLotusPetal(
                        cx = cx,
                        cy = cy,
                        innerR = radius * 0.62f,
                        outerR = radius * 0.85f,
                        halfSpread = radius * 0.085f,
                        strokeColor = activeStroke.copy(alpha = activeStroke.alpha * 0.8f),
                        fillColor = Color.Transparent,
                        stroke = thinStroke,
                    )
                }

                // Kolam dot accents at petal peaks and valleys
                val dotAngleRad = Math.toRadians((i * stepDeg + stepDeg / 2f).toDouble())
                val dotDist = radius * 0.75f
                drawCircle(
                    color = activeDot,
                    radius = 2.6.dp.toPx(),
                    center = Offset(
                        x = cx + (dotDist * sin(dotAngleRad)).toFloat(),
                        y = cy - (dotDist * cos(dotAngleRad)).toFloat(),
                    ),
                )

                val valleyAngleRad = Math.toRadians((i * stepDeg).toDouble())
                val valleyDist = radius * 0.49f
                drawCircle(
                    color = activeDot,
                    radius = 2.0.dp.toPx(),
                    center = Offset(
                        x = cx + (valleyDist * sin(valleyAngleRad)).toFloat(),
                        y = cy - (valleyDist * cos(valleyAngleRad)).toFloat(),
                    ),
                )
            }
        }
    }
}

private fun DrawScope.drawLotusPetal(
    cx: Float,
    cy: Float,
    innerR: Float,
    outerR: Float,
    halfSpread: Float,
    strokeColor: Color,
    fillColor: Color,
    stroke: Stroke,
) {
    val midR = innerR + (outerR - innerR) * 0.52f
    val path = Path().apply {
        moveTo(cx, cy - innerR)
        cubicTo(
            cx - halfSpread,
            cy - midR * 0.94f,
            cx - halfSpread * 0.85f,
            cy - outerR * 0.90f,
            cx,
            cy - outerR,
        )
        cubicTo(
            cx + halfSpread * 0.85f,
            cy - outerR * 0.90f,
            cx + halfSpread,
            cy - midR * 0.94f,
            cx,
            cy - innerR,
        )
        close()
    }
    if (fillColor != Color.Transparent) {
        drawPath(path = path, color = fillColor)
    }
    drawPath(path = path, color = strokeColor, style = stroke)
}

/**
 * Geometric braided Rangoli corner brackets for Screen 5 (QR Scanner viewfinder).
 */
@Composable
fun RangoliScannerFrame(
    modifier: Modifier = Modifier,
    frameColor: Color = Color.White.copy(alpha = 0.88f),
    accentColor: Color = Color(0xFFBBD7FF),
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val arm = min(w, h) * 0.19f
        val stroke = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val thin = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

        val corners = listOf(
            Triple(Offset(0f, 0f), 1f, 1f),
            Triple(Offset(w, 0f), -1f, 1f),
            Triple(Offset(0f, h), 1f, -1f),
            Triple(Offset(w, h), -1f, -1f),
        )

        corners.forEach { (origin, sx, sy) ->
            val bracket = Path().apply {
                moveTo(origin.x + sx * arm, origin.y)
                lineTo(origin.x + sx * 12.dp.toPx(), origin.y)
                quadraticTo(origin.x, origin.y, origin.x, origin.y + sy * 12.dp.toPx())
                lineTo(origin.x, origin.y + sy * arm)
            }
            drawPath(path = bracket, color = frameColor, style = stroke)

            // Braided Kolam corner diamond motif
            val knotCenter = Offset(origin.x + sx * 14.dp.toPx(), origin.y + sy * 14.dp.toPx())
            val d = 8.dp.toPx()
            val diamond = Path().apply {
                moveTo(knotCenter.x, knotCenter.y - sy * d)
                lineTo(knotCenter.x + sx * d, knotCenter.y)
                lineTo(knotCenter.x, knotCenter.y + sy * d)
                lineTo(knotCenter.x - sx * d, knotCenter.y)
                close()
            }
            drawPath(path = diamond, color = accentColor.copy(alpha = 0.75f), style = thin)
        }
    }
}

