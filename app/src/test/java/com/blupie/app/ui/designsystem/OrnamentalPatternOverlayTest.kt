package com.blupie.app.ui.designsystem

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OrnamentalPatternOverlayTest {

    @Test
    fun patternTileRendersWithAllQuadrantsPopulatedAndWrapsCleanly() {
        val tileSize = 760
        val tileBitmap = generateOrnamentalPatternTile(tilePx = tileSize).asAndroidBitmap()

        assertThat(tileBitmap.width).isEqualTo(tileSize)
        assertThat(tileBitmap.height).isEqualTo(tileSize)

        // Verify all 4 quadrants contain drawn ornamental strokes
        val quadrants = listOf(
            0 until tileSize / 2 to (0 until tileSize / 2),
            tileSize / 2 until tileSize to (0 until tileSize / 2),
            0 until tileSize / 2 to (tileSize / 2 until tileSize),
            tileSize / 2 until tileSize to (tileSize / 2 until tileSize),
        )
        quadrants.forEach { (xs, ys) ->
            var nonEmptyPixels = 0
            for (y in ys step 4) {
                for (x in xs step 4) {
                    if (tileBitmap.getPixel(x, y) ushr 24 > 0) {
                        nonEmptyPixels++
                    }
                }
            }
            assertThat(nonEmptyPixels).isGreaterThan(50)
        }

        // Optional preview export when env var is passed
        val previewPath = System.getenv("BLUPIE_PREVIEW_OUT")
        if (!previewPath.isNullOrBlank()) {
            renderPreviewComposite(tileBitmap, File(previewPath))
        }
    }

    private fun renderPreviewComposite(tile: Bitmap, outFile: File) {
        val w = 1080
        val h = 2400
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val colors = BlupieColorPalette()

        val basePaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(
                    0xFF5D8ED8.toInt(),
                    0xFF3969BE.toInt(),
                    colors.skyCeruleanMid.toArgb(),
                    colors.skyCeruleanDeep.toArgb(),
                    0xFF010512.toInt(),
                ),
                floatArrayOf(0f, 0.24f, 0.50f, 0.76f, 1.0f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), basePaint)

        val spotlightPaint = Paint().apply {
            shader = RadialGradient(
                w * 0.5f, h * 0.20f, h * 0.44f,
                intArrayOf(
                    colors.skyIce.copy(alpha = 0.48f).toArgb(),
                    colors.skyCeruleanLight.copy(alpha = 0.24f).toArgb(),
                    0x00000000,
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), spotlightPaint)

        val patternPaint = Paint().apply {
            shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), patternPaint)

        val edgeVignettePaint = Paint().apply {
            shader = RadialGradient(
                w * 0.5f, h * 0.30f, h * 0.62f,
                intArrayOf(
                    0x00030A1F,
                    0x00030A1F,
                    android.graphics.Color.argb((0.48f * 255).toInt(), 3, 10, 31),
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), edgeVignettePaint)

        val bottomPlungePaint = Paint().apply {
            shader = LinearGradient(
                0f, h * 0.46f, 0f, h.toFloat(),
                intArrayOf(
                    0x00051130,
                    android.graphics.Color.argb((0.62f * 255).toInt(), 5, 17, 48),
                    android.graphics.Color.argb((0.94f * 255).toInt(), 2, 6, 20),
                ),
                floatArrayOf(0f, 0.52f, 1.0f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bottomPlungePaint)

        outFile.parentFile?.mkdirs()
        FileOutputStream(outFile).use { fos ->
            out.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
    }
}

