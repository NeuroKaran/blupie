package com.blupie.app.platform.qr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.blupie.app.core.model.ParsedUpiQr
import com.blupie.app.core.validation.UpiValidator
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object QrPayloadDecoder {
    private const val MAX_DECODE_DIMENSION_PX = 1600
    private const val QUIET_ZONE_PADDING_PX = 48

    fun createScanner(): BarcodeScanner {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        return BarcodeScanning.getClient(options)
    }

    suspend fun decodeFromUri(context: Context, uri: Uri): Result<ParsedUpiQr> =
        withContext(Dispatchers.IO) {
            runCatching {
                val appContext = context.applicationContext
                val scanner = createScanner()
                try {
                    val primaryImage = InputImage.fromFilePath(appContext, uri)
                    var rawPayloads = scanInputImage(scanner, primaryImage)

                    if (rawPayloads.isEmpty()) {
                        rawPayloads = scanWithBitmapFallbacks(appContext, uri, scanner)
                    }

                    val upiPayload = pickPreferredPayload(rawPayloads)
                        ?: throw IllegalArgumentException("No QR code found in selected image")
                    UpiValidator.parseUpiQr(upiPayload).getOrThrow()
                } finally {
                    scanner.close()
                }
            }
        }

    internal fun pickPreferredPayload(rawPayloads: List<String>): String? {
        val cleaned = rawPayloads.map { it.trim() }.filter { it.isNotEmpty() }
        return cleaned.firstOrNull { it.startsWith("upi://", ignoreCase = true) }
            ?: cleaned.firstOrNull()
    }

    private suspend fun scanWithBitmapFallbacks(
        context: Context,
        uri: Uri,
        scanner: BarcodeScanner,
    ): List<String> {
        val decoded = decodeSampledBitmap(context, uri) ?: return emptyList()
        val padded = addQuietZonePadding(decoded, Color.WHITE)
        if (padded !== decoded) decoded.recycle()

        return try {
            val normalPayloads = scanInputImage(scanner, InputImage.fromBitmap(padded, 0))
            if (normalPayloads.isNotEmpty()) return normalPayloads

            val inverted = invertBitmap(padded)
            try {
                scanInputImage(scanner, InputImage.fromBitmap(inverted, 0))
            } finally {
                inverted.recycle()
            }
        } finally {
            padded.recycle()
        }
    }

    private fun decodeSampledBitmap(context: Context, uri: Uri): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val maxDim = maxOf(w, h)
                if (maxDim > MAX_DECODE_DIMENSION_PX) {
                    val scale = MAX_DECODE_DIMENSION_PX.toFloat() / maxDim.toFloat()
                    decoder.setTargetSize(
                        (w * scale).toInt().coerceAtLeast(1),
                        (h * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            var sampleSize = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / sampleSize > MAX_DECODE_DIMENSION_PX) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        }
    }.getOrNull()

    private fun addQuietZonePadding(source: Bitmap, borderColor: Int): Bitmap {
        val out = Bitmap.createBitmap(
            source.width + QUIET_ZONE_PADDING_PX * 2,
            source.height + QUIET_ZONE_PADDING_PX * 2,
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(out)
        canvas.drawColor(borderColor)
        canvas.drawBitmap(source, QUIET_ZONE_PADDING_PX.toFloat(), QUIET_ZONE_PADDING_PX.toFloat(), null)
        return out
    }

    private fun invertBitmap(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val matrix = ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    private suspend fun scanInputImage(scanner: BarcodeScanner, image: InputImage): List<String> =
        suspendCancellableCoroutine { cont ->
            scanner.process(image)
                .addOnSuccessListener { barcodes ->
                    if (cont.isActive) {
                        cont.resume(barcodes.mapNotNull { it.rawValue ?: it.displayValue })
                    }
                }
                .addOnFailureListener { err ->
                    if (cont.isActive) {
                        cont.resumeWithException(err)
                    }
                }
        }
}

class UpiQrImageAnalyzer(
    private val onQrDetected: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    private val scanner = QrPayloadDecoder.createScanner()
    private val isProcessing = AtomicBoolean(false)

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null || !isProcessing.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }

        try {
            val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
            scanner.process(inputImage)
                .addOnSuccessListener { barcodes ->
                    val raw = QrPayloadDecoder.pickPreferredPayload(
                        barcodes.mapNotNull { it.rawValue ?: it.displayValue },
                    )
                    if (!raw.isNullOrBlank()) {
                        onQrDetected(raw)
                    }
                }
                .addOnCompleteListener {
                    isProcessing.set(false)
                    imageProxy.close()
                }
        } catch (_: Throwable) {
            isProcessing.set(false)
            imageProxy.close()
        }
    }

    fun close() {
        scanner.close()
    }
}

