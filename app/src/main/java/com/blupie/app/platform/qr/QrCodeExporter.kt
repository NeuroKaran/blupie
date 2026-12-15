package com.blupie.app.platform.qr

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object QrCodeExporter {
    private const val QR_SIZE_PX = 720
    private const val CARD_WIDTH_PX = 860
    private const val CARD_PADDING_PX = 70
    private const val CAPTION_HEIGHT_PX = 120

    fun generateQrBitmap(payload: String, sizePx: Int = QR_SIZE_PX): Bitmap? = runCatching {
        val trimmed = payload.trim()
        if (trimmed.isEmpty()) return null
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 2,
        )
        val matrix = QRCodeWriter().encode(trimmed, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }.getOrNull()

    fun renderShareableQrCard(
        payload: String,
        payeeLabel: String?,
        amountFormatted: String?,
    ): Bitmap? {
        val qrBitmap = generateQrBitmap(payload, QR_SIZE_PX) ?: return null
        val hasCaption = !payeeLabel.isNullOrBlank() || !amountFormatted.isNullOrBlank()
        val cardHeight = CARD_PADDING_PX * 2 + QR_SIZE_PX + if (hasCaption) CAPTION_HEIGHT_PX else 0
        val card = Bitmap.createBitmap(CARD_WIDTH_PX, cardHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(card)
        canvas.drawColor(Color.WHITE)

        val qrLeft = ((CARD_WIDTH_PX - QR_SIZE_PX) / 2f)
        canvas.drawBitmap(qrBitmap, qrLeft, CARD_PADDING_PX.toFloat(), null)
        qrBitmap.recycle()

        if (hasCaption) {
            val primaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0B1A36")
                textAlign = Paint.Align.CENTER
                textSize = 36f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val secondaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#3D5272")
                textAlign = Paint.Align.CENTER
                textSize = 30f
            }
            val centerX = CARD_WIDTH_PX / 2f
            val baseLineY = CARD_PADDING_PX + QR_SIZE_PX + 46f
            val line1 = payeeLabel?.take(34).orEmpty()
            val line2 = amountFormatted.orEmpty()
            if (line1.isNotEmpty() && line2.isNotEmpty()) {
                canvas.drawText(line1, centerX, baseLineY, primaryPaint)
                canvas.drawText("Pay $line2 · Blupie", centerX, baseLineY + 46f, secondaryPaint)
            } else {
                canvas.drawText(line1.ifEmpty { "Pay $line2" }, centerX, baseLineY + 20f, primaryPaint)
            }
        }
        return card
    }

    suspend fun saveQrToGallery(
        context: Context,
        payload: String,
        payeeLabel: String?,
        amountFormatted: String?,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                error("Direct gallery export requires Android 10+. Use Share QR instead.")
            }
            val card = renderShareableQrCard(payload, payeeLabel, amountFormatted)
                ?: error("Could not generate QR image")
            try {
                val appContext = context.applicationContext
                val fileName = "Blupie_Pay_QR_${System.currentTimeMillis()}.png"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Blupie")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = appContext.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Unable to create gallery image")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        if (!card.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                            error("Failed to encode QR image")
                        }
                    } ?: error("Unable to open gallery output stream")
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    uri
                } catch (t: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw t
                }
            } finally {
                card.recycle()
            }
        }
    }

    suspend fun createShareQrIntent(
        context: Context,
        payload: String,
        payeeLabel: String?,
        amountFormatted: String?,
    ): Result<Intent> = withContext(Dispatchers.IO) {
        runCatching {
            val appContext = context.applicationContext
            val card = renderShareableQrCard(payload, payeeLabel, amountFormatted)
                ?: error("Could not generate QR image")
            try {
                val dir = File(appContext.cacheDir, "shared_qr").apply { mkdirs() }
                val file = File(dir, "blupie_pay_qr.png")
                FileOutputStream(file).use { out ->
                    if (!card.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        error("Failed to write QR image")
                    }
                }
                val uri = FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    file,
                )
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                Intent.createChooser(share, "Share QR to pay")
            } finally {
                card.recycle()
            }
        }
    }
}

