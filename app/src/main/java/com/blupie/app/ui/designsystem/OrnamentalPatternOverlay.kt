package com.blupie.app.ui.designsystem

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.util.concurrent.ConcurrentHashMap
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val ornamentalPatternCache = ConcurrentHashMap<Int, ImageBitmap>()

internal fun getOrCreateOrnamentalPatternTile(tilePx: Int): ImageBitmap {
    return ornamentalPatternCache.getOrPut(tilePx) {
        generateOrnamentalPatternTile(tilePx = tilePx)
    }
}

/**
 * Seamless procedural Indian Paisley, Radial Sunburst Flower, and Scroll-Ribbon wallpaper overlay
 * rendered in crisp tonal midnight-indigo linework over Blupie's high-contrast spotlight gradient.
 */
@Composable
fun OrnamentalPatternOverlay(
    modifier: Modifier = Modifier,
    intensity: Float = 1f,
) {
    val density = LocalDensity.current
    val targetTilePx = with(density) { 380.dp.toPx() }.roundToInt().coerceIn(560, 1024)

    val patternTile = remember(targetTilePx) {
        getOrCreateOrnamentalPatternTile(tilePx = targetTilePx)
    }
    val brush = remember(patternTile) {
        ShaderBrush(
            ImageShader(
                image = patternTile,
                tileModeX = TileMode.Repeated,
                tileModeY = TileMode.Repeated,
            ),
        )
    }

    Canvas(modifier = modifier) {
        drawRect(
            brush = brush,
            alpha = intensity.coerceIn(0f, 1f),
        )
    }
}

private class PatternBrushes(tilePx: Int) {
    private val unit = tilePx / 380f

    val strokeBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.0f * unit
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color(0xFF04102E).copy(alpha = 0.35f).toArgb()
    }

    val strokeMedium = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.30f * unit
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color(0xFF04102E).copy(alpha = 0.30f).toArgb()
    }

    val strokeFine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.95f * unit
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color(0xFF04102E).copy(alpha = 0.24f).toArgb()
    }

    val tonalFillSoft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color(0xFF04102E).copy(alpha = 0.06f).toArgb()
    }

    val tonalFillBand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color(0xFF04102E).copy(alpha = 0.095f).toArgb()
    }

    val dotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color(0xFF04102E).copy(alpha = 0.30f).toArgb()
    }

    val unitPx = unit
}

/**
 * Renders a non-overlapping, edge-to-edge interlocking paisley and floral brocade tile into a
 * transparent ARGB_8888 [ImageBitmap] with seamless wrap-around across all edges.
 */
internal fun generateOrnamentalPatternTile(tilePx: Int): ImageBitmap {
    val bitmap = Bitmap.createBitmap(tilePx, tilePx, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val brushes = PatternBrushes(tilePx)
    val s = tilePx.toFloat()

    // 1. Two Hero Paisleys (cleanly separated across the half-drop diagonal)
    drawWrapped(canvas, s, 0.25f * s, 0.27f * s, margin = 0.38f * s) { cx, cy ->
        drawHeroPaisley(canvas, cx, cy, radius = 0.195f * s, angleDeg = 34f, brushes = brushes)
    }
    drawWrapped(canvas, s, 0.75f * s, 0.77f * s, margin = 0.38f * s) { cx, cy ->
        drawHeroPaisley(canvas, cx, cy, radius = 0.195f * s, angleDeg = -146f, brushes = brushes)
    }

    // 2. Two Large 10-petal Radial Sunburst Flowers nestled in the opposite quadrants
    drawWrapped(canvas, s, 0.76f * s, 0.28f * s, margin = 0.20f * s) { cx, cy ->
        drawSunburstFlower(canvas, cx, cy, radius = 0.150f * s, petalCount = 10, brushes = brushes)
    }
    drawWrapped(canvas, s, 0.26f * s, 0.78f * s, margin = 0.20f * s) { cx, cy ->
        drawSunburstFlower(canvas, cx, cy, radius = 0.150f * s, petalCount = 10, brushes = brushes)
    }

    // 3. Two Medium Scale-Textured Paisleys in the bridge pockets (zero collision)
    drawWrapped(canvas, s, 0.51f * s, 0.53f * s, margin = 0.18f * s) { cx, cy ->
        drawTexturedMediumPaisley(canvas, cx, cy, radius = 0.092f * s, angleDeg = 42f, brushes = brushes)
    }
    drawWrapped(canvas, s, 0.01f * s, 0.03f * s, margin = 0.18f * s) { cx, cy ->
        drawTexturedMediumPaisley(canvas, cx, cy, radius = 0.092f * s, angleDeg = -138f, brushes = brushes)
    }

    // 4. Four 8-petal Star-Flowers centered cleanly in the lateral/vertical corridors
    val starFlowers = listOf(
        Triple(0.525f * s, 0.27f * s, 0.048f * s),
        Triple(0.025f * s, 0.77f * s, 0.048f * s),
        Triple(0.51f * s, 0.79f * s, 0.048f * s),
        Triple(0.01f * s, 0.29f * s, 0.048f * s),
    )
    starFlowers.forEach { (fx, fy, fr) ->
        drawWrapped(canvas, s, fx, fy, margin = 0.09f * s) { cx, cy ->
            drawStarFlower(canvas, cx, cy, radius = fr, petalCount = 8, brushes = brushes)
        }
    }

    // 5. Crisp spiral curls & leaf buds tucked into remaining triangular cusps
    val cusps = listOf(
        Triple(0.58f * s, 0.08f * s, 0.034f * s to -30f),
        Triple(0.08f * s, 0.58f * s, 0.034f * s to 150f),
        Triple(0.95f * s, 0.10f * s, 0.034f * s to 60f),
        Triple(0.45f * s, 0.60f * s, 0.034f * s to -120f),
        Triple(0.68f * s, 0.46f * s, 0.032f * s to 10f),
        Triple(0.18f * s, 0.96f * s, 0.032f * s to -170f),
    )
    cusps.forEach { (cx0, cy0, sizeAngle) ->
        val (scale, angle) = sizeAngle
        drawWrapped(canvas, s, cx0, cy0, margin = 0.08f * s) { cx, cy ->
            drawFiligreeFillerCluster(canvas, cx, cy, scale = scale, angleDeg = angle, brushes = brushes)
        }
    }

    return bitmap.asImageBitmap()
}

private inline fun drawWrapped(
    canvas: AndroidCanvas,
    tileSize: Float,
    x: Float,
    y: Float,
    margin: Float,
    drawAt: (cx: Float, cy: Float) -> Unit,
) {
    for (ox in -1..1) {
        val cx = x + ox * tileSize
        if (cx < -margin || cx > tileSize + margin) continue
        for (oy in -1..1) {
            val cy = y + oy * tileSize
            if (cy < -margin || cy > tileSize + margin) continue
            drawAt(cx, cy)
        }
    }
}

/**
 * Builds a centroid-balanced paisley path so scaling down creates an even parallel ribbon band
 * without pinching or crossing over at the curved neck.
 */
private fun buildBalancedPaisleyPath(
    radius: Float,
    scaleFactor: Float = 1f,
): Path {
    val pivotY = -0.14f * radius
    val s = radius * scaleFactor
    fun sx(x: Float) = x * s
    fun sy(y: Float) = pivotY + (y * radius - pivotY) * scaleFactor

    return Path().apply {
        moveTo(sx(0f), sy(1.00f))
        cubicTo(sx(-0.56f), sy(1.00f), sx(-1.00f), sy(0.64f), sx(-1.00f), sy(0.08f))
        cubicTo(sx(-1.00f), sy(-0.36f), sx(-0.92f), sy(-0.62f), sx(-0.64f), sy(-0.88f))
        cubicTo(sx(-0.38f), sy(-1.12f), sx(-0.10f), sy(-1.32f), sx(0.28f), sy(-1.28f))
        cubicTo(sx(0.60f), sy(-1.24f), sx(0.78f), sy(-1.06f), sx(0.72f), sy(-0.84f))
        cubicTo(sx(0.66f), sy(-0.66f), sx(0.48f), sy(-0.66f), sx(0.36f), sy(-0.72f))
        cubicTo(sx(0.24f), sy(-0.78f), sx(0.22f), sy(-0.64f), sx(0.32f), sy(-0.46f))
        cubicTo(sx(0.44f), sy(-0.20f), sx(0.96f), sy(-0.22f), sx(0.96f), sy(0.14f))
        cubicTo(sx(0.96f), sy(0.64f), sx(0.54f), sy(1.00f), sx(0f), sy(1.00f))
        close()
    }
}

private fun drawHeroPaisley(
    canvas: AndroidCanvas,
    cx: Float,
    cy: Float,
    radius: Float,
    angleDeg: Float,
    brushes: PatternBrushes,
) {
    canvas.save()
    canvas.translate(cx, cy)
    canvas.rotate(angleDeg)

    // 1. Outer bold silhouette
    val outer = buildBalancedPaisleyPath(radius, scaleFactor = 1.00f)
    canvas.drawPath(outer, brushes.strokeBold)

    // 2. Circle-ring ribbon band (0.88x border + packed open circle rings along 0.94x)
    val band1Inner = buildBalancedPaisleyPath(radius, scaleFactor = 0.88f)
    canvas.drawPath(band1Inner, brushes.strokeMedium)
    drawCircleRingTrack(
        canvas = canvas,
        trackPath = buildBalancedPaisleyPath(radius, scaleFactor = 0.94f),
        ringRadius = radius * 0.036f,
        brushes = brushes,
    )

    // 3. Running wave-hook ribbon band (0.76x border + crisp C-scroll hooks along 0.82x)
    val band2Inner = buildBalancedPaisleyPath(radius, scaleFactor = 0.76f)
    canvas.drawPath(band2Inner, brushes.strokeMedium)
    drawWaveHookTrack(
        canvas = canvas,
        trackPath = buildBalancedPaisleyPath(radius, scaleFactor = 0.82f),
        hookRadius = radius * 0.036f,
        brushes = brushes,
    )

    // 4. Inner Sunburst Flower filling the plump belly cleanly inside band2Inner
    drawSunburstFlower(
        canvas = canvas,
        cx = -0.04f * radius,
        cy = 0.16f * radius,
        radius = 0.45f * radius,
        petalCount = 10,
        brushes = brushes,
    )

    // 5. Nested teardrop bud inside the curved upper neck (strictly inside band2Inner)
    val neckBud = Path().apply {
        moveTo(-0.08f * radius, -0.38f * radius)
        cubicTo(
            -0.30f * radius, -0.58f * radius,
            -0.22f * radius, -0.84f * radius,
            0.06f * radius, -0.92f * radius,
        )
        cubicTo(
            0.02f * radius, -0.72f * radius,
            0.04f * radius, -0.54f * radius,
            -0.08f * radius, -0.38f * radius,
        )
        close()
    }
    canvas.drawPath(neckBud, brushes.tonalFillSoft)
    canvas.drawPath(neckBud, brushes.strokeFine)

    // 6. Crisp volute curl inside the tip eye
    drawArchimedeanSpiral(
        canvas = canvas,
        cx = 0.36f * radius,
        cy = -0.94f * radius,
        maxRadius = 0.11f * radius,
        turns = 1.4f,
        startAngleDeg = -20f,
        paint = brushes.strokeFine,
    )

    canvas.restore()
}

private fun drawTexturedMediumPaisley(
    canvas: AndroidCanvas,
    cx: Float,
    cy: Float,
    radius: Float,
    angleDeg: Float,
    brushes: PatternBrushes,
) {
    canvas.save()
    canvas.translate(cx, cy)
    canvas.rotate(angleDeg)

    val outer = buildBalancedPaisleyPath(radius, scaleFactor = 1.00f)
    canvas.drawPath(outer, brushes.strokeBold)

    val bandInner = buildBalancedPaisleyPath(radius, scaleFactor = 0.81f)
    canvas.drawPath(bandInner, brushes.strokeMedium)

    drawCircleRingTrack(
        canvas = canvas,
        trackPath = buildBalancedPaisleyPath(radius, scaleFactor = 0.905f),
        ringRadius = radius * 0.055f,
        brushes = brushes,
    )

    // Layered scalloped scale-fan arcs clipped neatly inside the inner frame
    canvas.save()
    canvas.clipPath(bandInner)
    val scaleRows = 5
    for (row in 0 until scaleRows) {
        val baseY = (0.72f - row * 0.34f) * radius
        val span = 1.45f * radius
        for (col in -3..3) {
            val arcX = col * (span / 3.2f) + (if (row % 2 == 1) span / 6.4f else 0f)
            val arcR = 0.25f * radius
            canvas.drawCircle(arcX, baseY, arcR, brushes.strokeFine)
            canvas.drawCircle(arcX, baseY, arcR * 0.54f, brushes.strokeFine)
        }
    }
    canvas.restore()

    drawArchimedeanSpiral(
        canvas = canvas,
        cx = 0.36f * radius,
        cy = -0.94f * radius,
        maxRadius = 0.11f * radius,
        turns = 1.35f,
        startAngleDeg = -20f,
        paint = brushes.strokeFine,
    )

    canvas.restore()
}

private fun drawCircleRingTrack(
    canvas: AndroidCanvas,
    trackPath: Path,
    ringRadius: Float,
    brushes: PatternBrushes,
) {
    val pm = PathMeasure(trackPath, true)
    val len = pm.length
    val step = ringRadius * 2.65f
    val count = (len / step).toInt().coerceAtLeast(12)
    val pos = FloatArray(2)
    for (i in 0 until count) {
        pm.getPosTan(len * (i.toFloat() / count), pos, null)
        canvas.drawCircle(pos[0], pos[1], ringRadius, brushes.tonalFillBand)
        canvas.drawCircle(pos[0], pos[1], ringRadius, brushes.strokeFine)
    }
}

private fun drawWaveHookTrack(
    canvas: AndroidCanvas,
    trackPath: Path,
    hookRadius: Float,
    brushes: PatternBrushes,
) {
    val pm = PathMeasure(trackPath, true)
    val len = pm.length
    val step = hookRadius * 2.85f
    val count = (len / step).toInt().coerceAtLeast(12)
    val pos = FloatArray(2)
    val tan = FloatArray(2)
    for (i in 0 until count) {
        pm.getPosTan(len * (i.toFloat() / count), pos, tan)
        val angleDeg = (atan2(tan[1].toDouble(), tan[0].toDouble()) * 180.0 / PI).toFloat()
        canvas.save()
        canvas.translate(pos[0], pos[1])
        canvas.rotate(angleDeg)
        // Clean open C-scroll hook + center bead (stays crisp at any density)
        drawArchimedeanSpiral(
            canvas = canvas,
            cx = 0f,
            cy = 0f,
            maxRadius = hookRadius,
            turns = 0.95f,
            startAngleDeg = 180f,
            paint = brushes.strokeFine,
        )
        canvas.restore()
    }
}

private fun drawSunburstFlower(
    canvas: AndroidCanvas,
    cx: Float,
    cy: Float,
    radius: Float,
    petalCount: Int,
    brushes: PatternBrushes,
) {
    canvas.drawCircle(cx, cy, radius * 0.11f, brushes.dotFill)
    canvas.drawCircle(cx, cy, radius * 0.19f, brushes.strokeMedium)
    canvas.drawCircle(cx, cy, radius * 0.28f, brushes.strokeBold)

    val stepDeg = 360f / petalCount
    for (i in 0 until petalCount) {
        val deg = i * stepDeg
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(deg)

        val petal = buildBroadPetal(innerR = radius * 0.28f, outerR = radius * 0.96f, halfWidth = radius * 0.25f)
        canvas.drawPath(petal, brushes.tonalFillSoft)
        canvas.drawPath(petal, brushes.strokeBold)
        canvas.drawLine(0f, -radius * 0.34f, 0f, -radius * 0.78f, brushes.strokeFine)
        canvas.restore()

        val valleyRad = (deg + stepDeg * 0.5f) * (PI / 180.0)
        val dotDist = radius * 0.90f
        canvas.drawCircle(
            cx + (dotDist * sin(valleyRad)).toFloat(),
            cy - (dotDist * cos(valleyRad)).toFloat(),
            brushes.unitPx * 1.25f,
            brushes.dotFill,
        )
    }
}

private fun drawStarFlower(
    canvas: AndroidCanvas,
    cx: Float,
    cy: Float,
    radius: Float,
    petalCount: Int,
    brushes: PatternBrushes,
) {
    canvas.drawCircle(cx, cy, radius * 0.12f, brushes.dotFill)
    canvas.drawCircle(cx, cy, radius * 0.24f, brushes.strokeMedium)

    val stepDeg = 360f / petalCount
    for (i in 0 until petalCount) {
        val deg = i * stepDeg
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(deg)

        val petal = buildPointedPetal(innerR = radius * 0.24f, outerR = radius * 0.98f, halfWidth = radius * 0.22f)
        canvas.drawPath(petal, brushes.tonalFillSoft)
        canvas.drawPath(petal, brushes.strokeMedium)
        canvas.drawLine(0f, -radius * 0.30f, 0f, -radius * 0.80f, brushes.strokeFine)
        canvas.restore()
    }
}

private fun drawFiligreeFillerCluster(
    canvas: AndroidCanvas,
    cx: Float,
    cy: Float,
    scale: Float,
    angleDeg: Float,
    brushes: PatternBrushes,
) {
    canvas.save()
    canvas.translate(cx, cy)
    canvas.rotate(angleDeg)

    drawArchimedeanSpiral(
        canvas = canvas,
        cx = 0f,
        cy = 0f,
        maxRadius = scale * 0.58f,
        turns = 1.5f,
        startAngleDeg = 0f,
        paint = brushes.strokeMedium,
    )

    val leaf = buildPointedPetal(innerR = 0f, outerR = scale * 0.74f, halfWidth = scale * 0.23f)
    canvas.save()
    canvas.translate(-scale * 0.22f, scale * 0.22f)
    canvas.rotate(-130f)
    canvas.drawPath(leaf, brushes.tonalFillSoft)
    canvas.drawPath(leaf, brushes.strokeFine)
    canvas.restore()

    canvas.drawCircle(scale * 0.62f, -scale * 0.34f, scale * 0.17f, brushes.strokeFine)
    canvas.drawCircle(-scale * 0.58f, -scale * 0.28f, scale * 0.10f, brushes.dotFill)

    canvas.restore()
}

private fun drawArchimedeanSpiral(
    canvas: AndroidCanvas,
    cx: Float,
    cy: Float,
    maxRadius: Float,
    turns: Float,
    startAngleDeg: Float,
    paint: Paint,
) {
    val steps = (turns * 24).toInt().coerceAtLeast(16)
    val maxTheta = turns * 2.0 * PI
    val startRad = startAngleDeg * (PI / 180.0)
    val path = Path()
    for (i in 0..steps) {
        val t = i.toDouble() / steps
        val theta = startRad + t * maxTheta
        val r = maxRadius * t
        val px = cx + (r * cos(theta)).toFloat()
        val py = cy + (r * sin(theta)).toFloat()
        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
    }
    canvas.drawPath(path, paint)
}

private fun buildBroadPetal(
    innerR: Float,
    outerR: Float,
    halfWidth: Float,
): Path {
    return Path().apply {
        moveTo(0f, -innerR)
        cubicTo(
            -halfWidth * 0.75f, -(innerR + (outerR - innerR) * 0.35f),
            -halfWidth, -outerR * 0.92f,
            0f, -outerR,
        )
        cubicTo(
            halfWidth, -outerR * 0.92f,
            halfWidth * 0.75f, -(innerR + (outerR - innerR) * 0.35f),
            0f, -innerR,
        )
        close()
    }
}

private fun buildPointedPetal(
    innerR: Float,
    outerR: Float,
    halfWidth: Float,
): Path {
    val midR = innerR + (outerR - innerR) * 0.50f
    return Path().apply {
        moveTo(0f, -innerR)
        cubicTo(
            -halfWidth, -midR * 0.92f,
            -halfWidth * 0.80f, -outerR * 0.88f,
            0f, -outerR,
        )
        cubicTo(
            halfWidth * 0.80f, -outerR * 0.88f,
            halfWidth, -midR * 0.92f,
            0f, -innerR,
        )
        close()
    }
}
