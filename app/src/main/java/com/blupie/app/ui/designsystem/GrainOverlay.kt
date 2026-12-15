package com.blupie.app.ui.designsystem

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

private const val GRAIN_AGSL_SHADER = """
    uniform float2 resolution;
    uniform float intensity;

    float hash12(float2 p) {
        float3 p3 = fract(float3(p.xyx) * 0.1031);
        p3 += dot(p3, p3.yzx + 33.33);
        return fract((p3.x + p3.y) * p3.z);
    }

    half4 main(float2 fragCoord) {
        float n = hash12(fragCoord);
        float centered = (n - 0.5) * 2.0;
        float alpha = abs(centered) * intensity;
        half shade = centered >= 0.0 ? half(1.0) : half(0.08);
        return half4(shade * half(alpha), shade * half(alpha), shade * half(alpha), half(alpha));
    }
"""

val LocalHasAtmosphericBackgroundHost = compositionLocalOf { false }

private val proceduralNoiseTileCache = ConcurrentHashMap<Int, ImageBitmap>()

private data class BackdropCacheKey(
    val widthPx: Int,
    val heightPx: Int,
    val patternBucket: Int,
    val grainBucket: Int,
    val tilePx: Int,
)

@Volatile
private var cachedBackdropEntry: Pair<BackdropCacheKey, ImageBitmap>? = null

private fun getOrBakeAtmosphericBackdrop(
    key: BackdropCacheKey,
    density: Density,
    colors: BlupieColorPalette,
    patternIntensity: Float,
    grainIntensity: Float,
): ImageBitmap {
    cachedBackdropEntry?.let { (existingKey, bitmap) ->
        if (existingKey == key) return bitmap
    }

    val imageBitmap = ImageBitmap(key.widthPx, key.heightPx)
    val canvas = ComposeCanvas(imageBitmap)
    val drawScope = CanvasDrawScope()
    val w = key.widthPx.toFloat()
    val h = key.heightPx.toFloat()
    val maxDim = max(w, h)

    drawScope.draw(
        density = density,
        layoutDirection = LayoutDirection.Ltr,
        canvas = canvas,
        size = Size(w, h),
    ) {
        drawRect(color = colors.skyCeruleanDeep)

        // 1. High-contrast cerulean spotlight-to-midnight gradient
        drawRect(
            brush = Brush.verticalGradient(
                0.0f to Color(0xFF5D8ED8),
                0.24f to Color(0xFF3969BE),
                0.50f to colors.skyCeruleanMid,
                0.76f to colors.skyCeruleanDeep,
                1.0f to Color(0xFF010512),
            ),
        )

        // 2. Focused luminous upper-center radial glow
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    colors.skyIce.copy(alpha = 0.48f),
                    colors.skyCeruleanLight.copy(alpha = 0.24f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.5f, h * 0.20f),
                radius = maxDim * 0.44f,
            ),
        )

        // 3. Seamless dense paisley & floral brocade pattern
        if (patternIntensity > 0f) {
            val patternTile = getOrCreateOrnamentalPatternTile(tilePx = key.tilePx)
            val patternBrush = ShaderBrush(
                ImageShader(
                    image = patternTile,
                    tileModeX = TileMode.Repeated,
                    tileModeY = TileMode.Repeated,
                ),
            )
            drawRect(
                brush = patternBrush,
                alpha = patternIntensity.coerceIn(0f, 1f),
            )
        }

        // 4. Side-edge framing vignette
        drawRect(
            brush = Brush.radialGradient(
                0.45f to Color.Transparent,
                1.0f to Color(0xFF030A1F).copy(alpha = 0.48f),
                center = Offset(w * 0.5f, h * 0.30f),
                radius = maxDim * 0.62f,
            ),
        )

        // 5. Deep obsidian-midnight bottom plunge
        drawRect(
            brush = Brush.verticalGradient(
                0.46f to Color.Transparent,
                0.74f to Color(0xFF051130).copy(alpha = 0.62f),
                1.0f to Color(0xFF020614).copy(alpha = 0.94f),
            ),
        )

        // 6. Procedural film-grain texture baked once into the backdrop bitmap
        if (grainIntensity > 0f) {
            val noiseCacheKey = (grainIntensity * 1000f).toInt()
            val noiseTile = proceduralNoiseTileCache.getOrPut(noiseCacheKey) {
                generateProceduralNoiseTile(sizePx = 128, intensity = grainIntensity)
            }
            val noiseBrush = ShaderBrush(
                ImageShader(
                    image = noiseTile,
                    tileModeX = TileMode.Repeated,
                    tileModeY = TileMode.Repeated,
                ),
            )
            drawRect(brush = noiseBrush)
        }
    }

    cachedBackdropEntry = key to imageBitmap
    return imageBitmap
}

/**
 * Full-screen atmospheric cerulean-to-ice-white mesh backdrop with procedural paisley/lotus
 * ornamental pattern and film grain. Baked once per viewport size into a cached ImageBitmap
 * so animations and scrolling render with a single GPU texture blit at 60/120fps.
 */
@Composable
fun BlupieAtmosphericBackground(
    modifier: Modifier = Modifier,
    grainIntensity: Float = 0.115f,
    patternIntensity: Float = 1f,
    forceRender: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    if (!forceRender && LocalHasAtmosphericBackgroundHost.current) {
        Box(
            modifier = modifier.fillMaxSize(),
            content = content,
        )
        return
    }

    val colors = BlupieTheme.colors
    val density = LocalDensity.current
    val targetTilePx = with(density) { 380.dp.toPx() }.roundToInt().coerceIn(560, 1024)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.skyCeruleanDeep),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width.roundToInt()
            val h = size.height.roundToInt()
            if (w <= 0 || h <= 0) return@Canvas

            val key = BackdropCacheKey(
                widthPx = w,
                heightPx = h,
                patternBucket = (patternIntensity * 1000f).roundToInt(),
                grainBucket = (grainIntensity * 1000f).roundToInt(),
                tilePx = targetTilePx,
            )
            val backdrop = getOrBakeAtmosphericBackdrop(
                key = key,
                density = density,
                colors = colors,
                patternIntensity = patternIntensity,
                grainIntensity = grainIntensity,
            )
            drawImage(
                image = backdrop,
                dstSize = IntSize(w, h),
            )
        }

        content()
    }
}

/**
 * Procedural film-grain texture overlay using a cached 128x128 tileable noise ImageBitmap.
 */
@Composable
fun GrainOverlay(
    modifier: Modifier = Modifier,
    intensity: Float = 0.115f,
) {
    BitmapTileGrainCanvas(modifier = modifier, intensity = intensity)
}

@Composable
private fun BitmapTileGrainCanvas(
    modifier: Modifier,
    intensity: Float,
) {
    val cacheKey = (intensity * 1000f).toInt()
    val tileBitmap = remember(cacheKey) {
        proceduralNoiseTileCache.getOrPut(cacheKey) {
            generateProceduralNoiseTile(sizePx = 128, intensity = intensity)
        }
    }
    val brush = remember(tileBitmap) {
        ShaderBrush(
            ImageShader(
                image = tileBitmap,
                tileModeX = TileMode.Repeated,
                tileModeY = TileMode.Repeated,
            ),
        )
    }

    Canvas(modifier = modifier) {
        drawRect(brush = brush)
    }
}

private fun generateProceduralNoiseTile(sizePx: Int, intensity: Float): ImageBitmap {
    val rng = Random(0xB10BEE)
    val pixels = IntArray(sizePx * sizePx)
    val maxAlpha = (intensity * 255f).toInt().coerceIn(0, 128)

    for (i in pixels.indices) {
        val sample = rng.nextFloat() - 0.5f
        val alpha = (kotlin.math.abs(sample) * 2f * maxAlpha).toInt().coerceIn(0, 255)
        val rgb = if (sample >= 0f) 255 else 20
        pixels[i] = (alpha shl 24) or (rgb shl 16) or (rgb shl 8) or rgb
    }

    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    bitmap.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
    return bitmap.asImageBitmap()
}

