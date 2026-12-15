package com.blupie.app.ui.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interactive 3D brushed-silver rupee (₹) coin composable rendered purely with Compose Canvas
 * using real-time 3D perspective projection, a milled/reeded cylindrical edge, obverse (₹)
 * and reverse (Rangoli lotus crest) faces, dynamic specular lighting, and drag-to-spin / tap-to-flip physics.
 */
@Composable
fun SilverRupeeCoin(
    modifier: Modifier = Modifier,
    size: Dp = 140.dp,
    animateFloatTilt: Boolean = true,
    baseTiltY: Float = -12f,
    baseTiltX: Float = 8f,
    interactive: Boolean = size >= 40.dp,
) {
    val colors = BlupieTheme.colors
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var rotY by remember { mutableFloatStateOf(baseTiltY) }
    var rotX by remember { mutableFloatStateOf(baseTiltX) }
    var velY by remember { mutableFloatStateOf(if (animateFloatTilt) 38f else 0f) }
    var velX by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }

    val flipBounce = remember { Animatable(1f) }

    // Physics loop for smooth continuous idle spin, fling momentum, and X-tilt settling
    LaunchedEffect(interactive, animateFloatTilt) {
        if (!interactive && !animateFloatTilt) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        val idleSpinSpeed = if (animateFloatTilt) 38f else 0f
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastNanos = now

            if (!isDragging && dt > 0f) {
                if (animateFloatTilt) {
                    velY += (idleSpinSpeed - velY) * (1f - exp(-2.4f * dt))
                    rotY += velY * dt
                } else if (abs(velY) > 0.5f) {
                    rotY += velY * dt
                    velY *= exp(-2.8f * dt)
                } else {
                    velY = 0f
                }

                if (abs(velX) > 0.5f) {
                    rotX = (rotX + velX * dt).coerceIn(-52f, 52f)
                    velX *= exp(-4.5f * dt)
                } else {
                    velX = 0f
                    // Gently ease X-tilt back toward resting angle
                    val diffX = baseTiltX - rotX
                    if (abs(diffX) > 0.05f) {
                        rotX += diffX * (1f - exp(-3.5f * dt))
                    }
                }
            }
        }
    }

    val gestureModifier = if (interactive) {
        Modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        velY += 1080f
                        velX += 140f
                        scope.launch {
                            flipBounce.snapTo(1.12f)
                            flipBounce.animateTo(
                                targetValue = 1f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium,
                                ),
                            )
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                val velocityTracker = VelocityTracker()
                detectDragGestures(
                    onDragStart = {
                        isDragging = true
                        velY = 0f
                        velX = 0f
                        velocityTracker.resetTracking()
                    },
                    onDragEnd = {
                        isDragging = false
                        val v = velocityTracker.calculateVelocity()
                        val w = this.size.width.coerceAtLeast(1)
                        val h = this.size.height.coerceAtLeast(1)
                        velY = ((v.x / w) * 190f).coerceIn(-2400f, 2400f)
                        velX = ((-v.y / h) * 140f).coerceIn(-900f, 900f)
                    },
                    onDragCancel = {
                        isDragging = false
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val w = this.size.width.coerceAtLeast(1)
                        val h = this.size.height.coerceAtLeast(1)
                        rotY += (dragAmount.x / w) * 190f
                        rotX = (rotX - (dragAmount.y / h) * 140f).coerceIn(-52f, 52f)
                    },
                )
            }
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .size(size)
            .then(gestureModifier),
    ) {
        val baseRadius = min(this.size.width, this.size.height) * 0.44f
        if (baseRadius <= 0f) return@Canvas
        val r = baseRadius * flipBounce.value
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f

        val ay = rotY * (PI / 180.0).toFloat()
        val ax = rotX * (PI / 180.0).toFloat()
        val cosY = cos(ay)
        val sinY = sin(ay)
        val cosX = cos(ax)
        val sinX = sin(ax)

        // Normalized camera and coin thickness
        val camZ = 5.4f
        val halfThickness = 0.088f

        fun transformPoint(x: Float, y: Float, z: Float): Vec3 {
            // Rotate around Y
            val x1 = x * cosY + z * sinY
            val z1 = -x * sinY + z * cosY
            // Rotate around X
            val y2 = y * cosX - z1 * sinX
            val z2 = y * sinX + z1 * cosX
            return Vec3(x1, y2, z2)
        }

        fun project(v: Vec3): Offset {
            val persp = camZ / (camZ - v.z)
            return Offset(
                x = cx + v.x * r * persp,
                y = cy + v.y * r * persp,
            )
        }

        fun projectLocal(x: Float, y: Float, z: Float): Offset =
            project(transformPoint(x, y, z))

        // Face normal of front (+Z) face in view space
        val faceNormal = transformPoint(0f, 0f, 1f)
        val isFrontVisible = faceNormal.z >= 0f
        val activeFaceZ = if (isFrontVisible) halfThickness else -halfThickness
        val activeNormal = if (isFrontVisible) faceNormal else Vec3(-faceNormal.x, -faceNormal.y, -faceNormal.z)

        // World-space light direction (top-left-front)
        val lightLen = sqrt(0.45f * 0.45f + 0.58f * 0.58f + 0.68f * 0.68f)
        val lx = -0.45f / lightLen
        val ly = -0.58f / lightLen
        val lz = 0.68f / lightLen

        // 1. Soft cool-blue atmospheric shadow beneath the coin (scales with face projection)
        val shadowRx = r * (0.35f + 0.78f * abs(faceNormal.z))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0x4D122B59),
                    Color(0x1C122B59),
                    Color.Transparent,
                ),
                center = Offset(cx + r * 0.06f, cy + r * 0.16f),
                radius = max(shadowRx, r * 0.65f),
            ),
            radius = max(shadowRx, r * 0.65f),
            center = Offset(cx + r * 0.06f, cy + r * 0.16f),
        )

        // 2. 3D Milled / Reeded Cylindrical Edge
        val segments = if (size >= 40.dp) 64 else 36
        val sideQuads = ArrayList<SideQuad>(segments)
        val twoPi = (2.0 * PI).toFloat()

        for (i in 0 until segments) {
            val t0 = twoPi * i / segments
            val t1 = twoPi * (i + 1) / segments
            val tMid = (t0 + t1) * 0.5f

            val nxLocal = cos(tMid)
            val nyLocal = sin(tMid)
            val nView = transformPoint(nxLocal, nyLocal, 0f)

            if (nView.z > -0.08f) {
                val c0 = cos(t0)
                val s0 = sin(t0)
                val c1 = cos(t1)
                val s1 = sin(t1)

                val p0f = transformPoint(c0, s0, halfThickness)
                val p1f = transformPoint(c1, s1, halfThickness)
                val p1b = transformPoint(c1, s1, -halfThickness)
                val p0b = transformPoint(c0, s0, -halfThickness)

                val avgZ = (p0f.z + p1f.z + p1b.z + p0b.z) * 0.25f

                // Diffuse + Blinn-Phong specular on the metallic edge
                val diffuse = max(0f, nView.x * lx + nView.y * ly + nView.z * lz)
                val hx = lx
                val hy = ly
                val hz = lz + 1f
                val hLen = sqrt(hx * hx + hy * hy + hz * hz)
                val spec = max(0f, (nView.x * hx + nView.y * hy + nView.z * hz) / hLen).pow(16f)

                // Alternating milled reeding contrast
                val reedBoost = if (i % 2 == 0) 0.07f else -0.06f
                val shade = (0.22f + diffuse * 0.58f + spec * 0.42f + reedBoost).coerceIn(0f, 1f)

                val edgeColor = when {
                    shade < 0.45f -> lerp(Color(0xFF3A4E68), colors.coinDarkRim, shade / 0.45f)
                    shade < 0.78f -> lerp(colors.coinDarkRim, colors.coinLightSilver, (shade - 0.45f) / 0.33f)
                    else -> lerp(colors.coinLightSilver, colors.coinHighlight, (shade - 0.78f) / 0.22f)
                }

                sideQuads.add(
                    SideQuad(
                        p0 = project(p0f),
                        p1 = project(p1f),
                        p2 = project(p1b),
                        p3 = project(p0b),
                        avgZ = avgZ,
                        color = edgeColor,
                    ),
                )
            }
        }

        sideQuads.sortBy { it.avgZ }
        for (q in sideQuads) {
            val path = Path().apply {
                moveTo(q.p0.x, q.p0.y)
                lineTo(q.p1.x, q.p1.y)
                lineTo(q.p2.x, q.p2.y)
                lineTo(q.p3.x, q.p3.y)
                close()
            }
            drawPath(path = path, color = q.color)
        }

        // 3. Visible Coin Face (Obverse or Reverse) in true 3D perspective
        val outerPath = buildProjectedCirclePath(
            segments = segments,
            radius = 1f,
            z = activeFaceZ,
            project = ::projectLocal,
        )

        // Dynamic metallic sheen direction driven by current face normal
        val sheenShiftX = activeNormal.x * r * 0.85f
        val sheenShiftY = activeNormal.y * r * 0.85f
        val gradStart = Offset(cx - r * 0.85f + sheenShiftX, cy - r * 0.85f + sheenShiftY)
        val gradEnd = Offset(cx + r * 0.85f + sheenShiftX, cy + r * 0.85f + sheenShiftY)

        // Outer raised brushed-silver rim
        drawPath(
            path = outerPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    colors.coinHighlight,
                    colors.coinLightSilver,
                    colors.coinMidSilver,
                    colors.coinHighlight,
                    colors.coinDarkRim,
                ),
                start = gradStart,
                end = gradEnd,
            ),
        )

        // Outer crisp specular rim edge
        val outerRimStroke = if (size >= 20.dp) 1.2.dp.toPx() else (r * 0.08f).coerceAtLeast(0.4.dp.toPx())
        drawPath(
            path = outerPath,
            color = Color.White.copy(alpha = 0.70f),
            style = Stroke(width = outerRimStroke),
        )

        // 4. Inner recessed coin dish
        val dishRadiusNorm = 0.79f
        val dishPath = buildProjectedCirclePath(
            segments = segments,
            radius = dishRadiusNorm,
            z = activeFaceZ,
            project = ::projectLocal,
        )

        drawPath(
            path = dishPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    colors.coinMidSilver,
                    colors.coinLightSilver,
                    colors.coinHighlight,
                    colors.coinLightSilver,
                ),
                start = gradStart,
                end = gradEnd,
            ),
        )

        // Inner bevel shadow ring
        val innerBevelStroke = if (size >= 20.dp) {
            (r * 0.042f).coerceAtLeast(1.dp.toPx())
        } else {
            (r * 0.055f).coerceAtLeast(0.4.dp.toPx())
        }
        drawPath(
            path = dishPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    colors.coinDarkRim.copy(alpha = 0.78f),
                    Color.White.copy(alpha = 0.80f),
                ),
                start = gradStart,
                end = gradEnd,
            ),
            style = Stroke(width = innerBevelStroke),
        )

        // 5. Face Emblem: Obverse (₹) or Reverse (Rangoli Lotus Crest)
        val foreshorten = abs(activeNormal.z).coerceIn(0.18f, 1f)
        if (isFrontVisible) {
            drawProjectedRupeeGlyph(
                r = r,
                z = activeFaceZ,
                foreshorten = foreshorten,
                gradStart = gradStart,
                gradEnd = gradEnd,
                project = ::projectLocal,
            )
        } else {
            drawProjectedReverseCrest(
                r = r,
                z = activeFaceZ,
                foreshorten = foreshorten,
                gradStart = gradStart,
                gradEnd = gradEnd,
                darkRim = colors.coinDarkRim,
                project = ::projectLocal,
            )
        }
    }
}

private data class Vec3(val x: Float, val y: Float, val z: Float)

private data class SideQuad(
    val p0: Offset,
    val p1: Offset,
    val p2: Offset,
    val p3: Offset,
    val avgZ: Float,
    val color: Color,
)

private fun buildProjectedCirclePath(
    segments: Int,
    radius: Float,
    z: Float,
    project: (Float, Float, Float) -> Offset,
): Path {
    val twoPi = (2.0 * PI).toFloat()
    return Path().apply {
        for (i in 0 until segments) {
            val angle = twoPi * i / segments
            val pt = project(cos(angle) * radius, sin(angle) * radius, z)
            if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
        }
        close()
    }
}

private fun DrawScope.drawProjectedRupeeGlyph(
    r: Float,
    z: Float,
    foreshorten: Float,
    gradStart: Offset,
    gradEnd: Offset,
    project: (Float, Float, Float) -> Offset,
) {
    val gScale = 0.44f
    val left = -0.62f * gScale
    val right = 0.66f * gScale
    val top = -0.88f * gScale
    val midBarY = -0.36f * gScale
    val curveMidX = 0.40f * gScale
    val curveBottomY = 0.12f * gScale
    val tailEndX = 0.46f * gScale
    val tailEndY = 0.92f * gScale
    val bowlStartX = -0.12f * gScale
    val bowlEndX = left + 0.05f * gScale

    fun buildOffsetPath(dx: Float, dy: Float): Path {
        return Path().apply {
            // Top bar
            val t0 = project(left + dx, top + dy, z)
            val t1 = project(right + dx, top + dy, z)
            moveTo(t0.x, t0.y)
            lineTo(t1.x, t1.y)

            // Second bar
            val m0 = project(left + dx, midBarY + dy, z)
            val m1 = project(right + dx, midBarY + dy, z)
            moveTo(m0.x, m0.y)
            lineTo(m1.x, m1.y)

            // Bowl cubic curve sampled in 3D space
            val steps = 16
            for (s in 0..steps) {
                val u = s / steps.toFloat()
                val inv = 1f - u
                val bx = inv * inv * inv * bowlStartX +
                    3f * inv * inv * u * curveMidX +
                    3f * inv * u * u * curveMidX +
                    u * u * u * bowlEndX
                val by = inv * inv * inv * top +
                    3f * inv * inv * u * top +
                    3f * inv * u * u * curveBottomY +
                    u * u * u * curveBottomY
                val pt = project(bx + dx, by + dy, z)
                if (s == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
            }

            // Diagonal leg
            val tail = project(tailEndX + dx, tailEndY + dy, z)
            lineTo(tail.x, tail.y)
        }
    }

    val strokeWidth = (r * 0.125f * (0.55f + 0.45f * foreshorten)).coerceAtLeast(1.8.dp.toPx())
    val glyphStroke = Stroke(
        width = strokeWidth,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
    )

    // Relief drop shadow
    drawPath(
        path = buildOffsetPath(dx = 0.025f, dy = 0.032f),
        color = Color(0x70344863),
        style = glyphStroke,
    )

    // Top-left bright specular edge
    drawPath(
        path = buildOffsetPath(dx = -0.014f, dy = -0.014f),
        color = Color.White.copy(alpha = 0.85f),
        style = glyphStroke,
    )

    // Brushed metallic ₹ body
    drawPath(
        path = buildOffsetPath(dx = 0f, dy = 0f),
        brush = Brush.linearGradient(
            colors = listOf(
                Color(0xFFE7EFF9),
                Color(0xFFA7BACF),
                Color(0xFF7D92AD),
            ),
            start = gradStart,
            end = gradEnd,
        ),
        style = glyphStroke,
    )
}

private fun DrawScope.drawProjectedReverseCrest(
    r: Float,
    z: Float,
    foreshorten: Float,
    gradStart: Offset,
    gradEnd: Offset,
    darkRim: Color,
    project: (Float, Float, Float) -> Offset,
) {
    // 8-petal Rangoli Lotus Crest on the reverse side of the coin
    val petals = 8
    val twoPi = (2.0 * PI).toFloat()

    // Inner beaded ring
    val beadCount = 16
    val beadRadius = (r * 0.028f * (0.5f + 0.5f * foreshorten)).coerceAtLeast(1.dp.toPx())
    for (i in 0 until beadCount) {
        val a = twoPi * i / beadCount
        val center = project(cos(a) * 0.62f, sin(a) * 0.62f, z)
        drawCircle(
            color = darkRim.copy(alpha = 0.55f),
            radius = beadRadius,
            center = center,
        )
    }

    // 8-petal geometric lotus
    val crestPath = Path().apply {
        for (i in 0 until petals) {
            val a0 = twoPi * i / petals
            val aMid = a0 + twoPi / (petals * 2f)
            val a1 = twoPi * (i + 1) / petals

            val inner0 = project(cos(a0) * 0.14f, sin(a0) * 0.14f, z)
            val tip = project(cos(aMid) * 0.46f, sin(aMid) * 0.46f, z)
            val inner1 = project(cos(a1) * 0.14f, sin(a1) * 0.14f, z)

            moveTo(inner0.x, inner0.y)
            lineTo(tip.x, tip.y)
            lineTo(inner1.x, inner1.y)
        }
    }

    val strokeWidth = (r * 0.065f * (0.55f + 0.45f * foreshorten)).coerceAtLeast(1.2.dp.toPx())
    val crestStroke = Stroke(
        width = strokeWidth,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
    )

    drawPath(
        path = crestPath,
        color = Color(0x66344863),
        style = crestStroke,
    )
    drawPath(
        path = crestPath,
        brush = Brush.linearGradient(
            colors = listOf(
                Color(0xFFE7EFF9),
                Color(0xFFA7BACF),
                Color(0xFF7D92AD),
            ),
            start = gradStart,
            end = gradEnd,
        ),
        style = crestStroke,
    )

    // Center jewel dot
    val centerPt = project(0f, 0f, z)
    drawCircle(
        color = Color.White.copy(alpha = 0.85f),
        radius = (r * 0.08f * (0.5f + 0.5f * foreshorten)).coerceAtLeast(1.5.dp.toPx()),
        center = centerPt,
    )
}
