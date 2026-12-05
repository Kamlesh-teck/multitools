package com.smarttoolspro.app.features.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ImageFilterPreset(val label: String) {
    ORIGINAL("Original"),
    VIVID("Vivid"),
    WARM("Warm"),
    COOL("Cool"),
    VINTAGE("Vintage"),
    NOIR("Noir B&W"),
    FADE("Fade"),
    INVERT("Invert")
}

enum class ExportImageFormat(val label: String, val extension: String, val mimeType: String) {
    JPEG("JPEG (.jpg)", "jpg", "image/jpeg"),
    PNG("PNG (.png)", "png", "image/png"),
    WEBP("WEBP (.webp)", "webp", "image/webp")
}

enum class PassportStandard(val label: String, val widthPx: Int, val heightPx: Int) {
    INDIA_EU("35×45 mm (India/EU)", 413, 531),
    US_SQUARE("2×2 inch (US)", 600, 600),
    VISA_SQUARE("35×35 mm (Visa)", 413, 413)
}

object ImageEngine {

    suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWithException(exc)
        }
    }

    suspend fun loadBitmapWithExif(
        context: Context,
        uri: Uri,
        maxDimension: Int = 2048
    ): Bitmap = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Cannot read image file.")
        boundsStream.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalStateException("Invalid or unsupported image format.")
        }

        var sampleSize = 1
        val largest = max(bounds.outWidth, bounds.outHeight)
        while (largest / sampleSize > maxDimension) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: throw IllegalStateException("Failed to decode image.")

        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return@withContext raw
        }

        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (rotated !== raw) raw.recycle()
        rotated
    }

    suspend fun saveBitmapToUri(
        context: Context,
        bitmap: Bitmap,
        outputUri: Uri,
        format: ExportImageFormat = ExportImageFormat.PNG,
        quality: Int = 90
    ) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(outputUri)?.use { out ->
            val compressFormat = when (format) {
                ExportImageFormat.JPEG -> Bitmap.CompressFormat.JPEG
                ExportImageFormat.PNG -> Bitmap.CompressFormat.PNG
                ExportImageFormat.WEBP -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Bitmap.CompressFormat.WEBP_LOSSY
                    } else {
                        @Suppress("DEPRECATION")
                        Bitmap.CompressFormat.WEBP
                    }
                }
            }
            val safeBitmap = if (format == ExportImageFormat.JPEG && bitmap.hasAlpha()) {
                val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
                val c = Canvas(flat)
                c.drawColor(Color.WHITE)
                c.drawBitmap(bitmap, 0f, 0f, null)
                flat
            } else {
                bitmap
            }
            try {
                if (!safeBitmap.compress(compressFormat, quality.coerceIn(10, 100), out)) {
                    throw IllegalStateException("Failed to encode image.")
                }
            } finally {
                if (safeBitmap !== bitmap) safeBitmap.recycle()
            }
        } ?: throw IllegalStateException("Cannot open output file for writing.")
    }

    suspend fun saveBitmapToCacheFile(
        context: Context,
        bitmap: Bitmap,
        prefix: String = "smart_img_",
        format: ExportImageFormat = ExportImageFormat.PNG,
        quality: Int = 92
    ): File = withContext(Dispatchers.IO) {
        val file = File.createTempFile(prefix, ".${format.extension}", context.cacheDir)
        FileOutputStream(file).use { out ->
            val cf = when (format) {
                ExportImageFormat.JPEG -> Bitmap.CompressFormat.JPEG
                ExportImageFormat.PNG -> Bitmap.CompressFormat.PNG
                ExportImageFormat.WEBP -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Bitmap.CompressFormat.WEBP_LOSSY
                    } else {
                        @Suppress("DEPRECATION")
                        Bitmap.CompressFormat.WEBP
                    }
                }
            }
            bitmap.compress(cf, quality.coerceIn(10, 100), out)
        }
        file
    }

    suspend fun estimateCompressedBytes(
        bitmap: Bitmap,
        format: ExportImageFormat,
        quality: Int
    ): Int = withContext(Dispatchers.Default) {
        val baos = ByteArrayOutputStream()
        val cf = when (format) {
            ExportImageFormat.JPEG -> Bitmap.CompressFormat.JPEG
            ExportImageFormat.PNG -> Bitmap.CompressFormat.PNG
            ExportImageFormat.WEBP -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
            }
        }
        bitmap.compress(cf, quality.coerceIn(10, 100), baos)
        baos.size()
    }

    // Detect document boundary corners in normalized [0f..1f] coordinates: TL, TR, BR, BL
    suspend fun detectDocumentCorners(source: Bitmap): List<Pair<Float, Float>> =
        withContext(Dispatchers.Default) {
            val sampleW = 160
            val scale = sampleW.toFloat() / max(1, source.width)
            val sampleH = max(40, (source.height * scale).roundToInt())
            val small = Bitmap.createScaledBitmap(source, sampleW, sampleH, true)
            try {
                val pixels = IntArray(sampleW * sampleH)
                small.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)

                fun lum(x: Int, y: Int): Int {
                    val c = pixels[y * sampleW + x]
                    return (((c shr 16) and 0xFF) * 299 +
                        ((c shr 8) and 0xFF) * 587 +
                        (c and 0xFF) * 114) / 1000
                }

                var top = (sampleH * 0.06f).toInt()
                var bottom = (sampleH * 0.94f).toInt()
                var left = (sampleW * 0.06f).toInt()
                var right = (sampleW * 0.94f).toInt()

                for (y in 4 until sampleH / 3) {
                    var edges = 0
                    for (x in 6 until sampleW - 6) {
                        if (abs(lum(x, y) - lum(x, y - 2)) > 28) edges++
                    }
                    if (edges > sampleW * 0.25f) {
                        top = y
                        break
                    }
                }
                for (y in sampleH - 5 downTo (sampleH * 2) / 3) {
                    var edges = 0
                    for (x in 6 until sampleW - 6) {
                        if (abs(lum(x, y) - lum(x, y + 2)) > 28) edges++
                    }
                    if (edges > sampleW * 0.25f) {
                        bottom = y
                        break
                    }
                }
                for (x in 4 until sampleW / 3) {
                    var edges = 0
                    for (y in 6 until sampleH - 6) {
                        if (abs(lum(x, y) - lum(x - 2, y)) > 28) edges++
                    }
                    if (edges > sampleH * 0.25f) {
                        left = x
                        break
                    }
                }
                for (x in sampleW - 5 downTo (sampleW * 2) / 3) {
                    var edges = 0
                    for (y in 6 until sampleH - 6) {
                        if (abs(lum(x, y) - lum(x + 2, y)) > 28) edges++
                    }
                    if (edges > sampleH * 0.25f) {
                        right = x
                        break
                    }
                }

                val l = (left.toFloat() / sampleW).coerceIn(0.02f, 0.4f)
                val r = (right.toFloat() / sampleW).coerceIn(0.6f, 0.98f)
                val t = (top.toFloat() / sampleH).coerceIn(0.02f, 0.4f)
                val b = (bottom.toFloat() / sampleH).coerceIn(0.6f, 0.98f)
                listOf(l to t, r to t, r to b, l to b)
            } finally {
                small.recycle()
            }
        }

    // 4-point perspective warp (TL, TR, BR, BL in normalized 0..1 coordinates)
    suspend fun perspectiveWarp(
        source: Bitmap,
        normalizedCorners: List<Pair<Float, Float>>
    ): Bitmap = withContext(Dispatchers.Default) {
        require(normalizedCorners.size == 4) { "4 corner points are required." }
        val w = source.width.toFloat()
        val h = source.height.toFloat()
        val pts = normalizedCorners.map { (nx, ny) ->
            (nx.coerceIn(0f, 1f) * w) to (ny.coerceIn(0f, 1f) * h)
        }
        val topW = hypot(pts[1].first - pts[0].first, pts[1].second - pts[0].second)
        val botW = hypot(pts[2].first - pts[3].first, pts[2].second - pts[3].second)
        val leftH = hypot(pts[3].first - pts[0].first, pts[3].second - pts[0].second)
        val rightH = hypot(pts[2].first - pts[1].first, pts[2].second - pts[1].second)

        val outW = max(120, max(topW, botW).roundToInt()).coerceAtMost(2400)
        val outH = max(120, max(leftH, rightH).roundToInt()).coerceAtMost(2400)

        val srcPoly = floatArrayOf(
            pts[0].first, pts[0].second,
            pts[1].first, pts[1].second,
            pts[2].first, pts[2].second,
            pts[3].first, pts[3].second
        )
        val dstPoly = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat()
        )
        val matrix = Matrix()
        matrix.setPolyToPoly(srcPoly, 0, dstPoly, 0, 4)

        val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        result
    }

    suspend fun applyGrayscale(source: Bitmap): Bitmap = withContext(Dispatchers.Default) {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cm = ColorMatrix().apply { setSaturation(0f) }
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
        canvas.drawBitmap(source, 0f, 0f, paint)
        out
    }

    suspend fun applyDocumentEnhancement(source: Bitmap): Bitmap = withContext(Dispatchers.Default) {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val contrast = 1.45f
        val brightness = -25f
        val cm = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, brightness,
                0f, contrast, 0f, 0f, brightness,
                0f, 0f, contrast, 0f, brightness,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val sat = ColorMatrix().apply { setSaturation(1.15f) }
        cm.postConcat(sat)
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
        canvas.drawBitmap(source, 0f, 0f, paint)
        out
    }

    suspend fun applyBlackAndWhite(source: Bitmap, threshold: Int = 138): Bitmap =
        withContext(Dispatchers.Default) {
            val w = source.width
            val h = source.height
            val pixels = IntArray(w * h)
            source.getPixels(pixels, 0, w, 0, 0, w, h)
            for (i in pixels.indices) {
                val c = pixels[i]
                val lum = (((c shr 16) and 0xFF) * 299 +
                    ((c shr 8) and 0xFF) * 587 +
                    (c and 0xFF) * 114) / 1000
                pixels[i] = if (lum >= threshold) Color.WHITE else Color.BLACK
            }
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, w, 0, 0, w, h)
            }
        }

    suspend fun adjustBrightnessContrastSaturation(
        source: Bitmap,
        brightness: Float, // -100f..100f
        contrast: Float,   // 0.5f..2.0f
        saturation: Float  // 0f..2.0f
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val translate = (1f - contrast) * 128f + brightness
        val cm = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val satMatrix = ColorMatrix().apply { setSaturation(saturation) }
        cm.postConcat(satMatrix)
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
        canvas.drawBitmap(source, 0f, 0f, paint)
        out
    }

    suspend fun applyPresetFilter(source: Bitmap, preset: ImageFilterPreset): Bitmap =
        withContext(Dispatchers.Default) {
            if (preset == ImageFilterPreset.ORIGINAL) {
                return@withContext source.copy(Bitmap.Config.ARGB_8888, false)
            }
            val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val cm = when (preset) {
                ImageFilterPreset.ORIGINAL -> ColorMatrix()
                ImageFilterPreset.VIVID -> ColorMatrix().apply { setSaturation(1.65f) }
                ImageFilterPreset.WARM -> ColorMatrix(
                    floatArrayOf(
                        1.15f, 0f, 0f, 0f, 12f,
                        0f, 1.05f, 0f, 0f, 4f,
                        0f, 0f, 0.85f, 0f, -8f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                ImageFilterPreset.COOL -> ColorMatrix(
                    floatArrayOf(
                        0.88f, 0f, 0f, 0f, -6f,
                        0f, 1.02f, 0f, 0f, 4f,
                        0f, 0f, 1.20f, 0f, 14f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                ImageFilterPreset.VINTAGE -> ColorMatrix(
                    floatArrayOf(
                        0.393f, 0.769f, 0.189f, 0f, 0f,
                        0.349f, 0.686f, 0.168f, 0f, 0f,
                        0.272f, 0.534f, 0.131f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                ImageFilterPreset.NOIR -> ColorMatrix().apply { setSaturation(0f) }
                ImageFilterPreset.FADE -> ColorMatrix(
                    floatArrayOf(
                        0.82f, 0f, 0f, 0f, 28f,
                        0f, 0.82f, 0f, 0f, 28f,
                        0f, 0f, 0.82f, 0f, 28f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                ImageFilterPreset.INVERT -> ColorMatrix(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
            canvas.drawBitmap(source, 0f, 0f, paint)
            out
        }

    suspend fun cropNormalized(
        source: Bitmap,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): Bitmap = withContext(Dispatchers.Default) {
        val l = (left.coerceIn(0f, 0.95f) * source.width).roundToInt()
        val t = (top.coerceIn(0f, 0.95f) * source.height).roundToInt()
        val r = (right.coerceIn(left + 0.05f, 1f) * source.width).roundToInt()
        val b = (bottom.coerceIn(top + 0.05f, 1f) * source.height).roundToInt()
        val w = max(10, r - l)
        val h = max(10, b - t)
        Bitmap.createBitmap(source, l, t, w, h)
    }

    suspend fun resizeBitmap(source: Bitmap, newWidth: Int, newHeight: Int): Bitmap =
        withContext(Dispatchers.Default) {
            val w = newWidth.coerceIn(16, 4096)
            val h = newHeight.coerceIn(16, 4096)
            Bitmap.createScaledBitmap(source, w, h, true)
        }

    suspend fun rotateOrFlip(
        source: Bitmap,
        degrees: Float = 0f,
        flipHorizontal: Boolean = false,
        flipVertical: Boolean = false
    ): Bitmap = withContext(Dispatchers.Default) {
        val m = Matrix()
        if (degrees != 0f) m.postRotate(degrees)
        if (flipHorizontal || flipVertical) {
            m.postScale(if (flipHorizontal) -1f else 1f, if (flipVertical) -1f else 1f)
        }
        Bitmap.createBitmap(source, 0, 0, source.width, source.height, m, true)
    }

    suspend fun addTextOverlay(
        source: Bitmap,
        text: String,
        textSizeSp: Float,
        textColor: Int,
        withPillBackground: Boolean,
        normX: Float,
        normY: Float
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val scaledSize = (textSizeSp * (source.width / 360f)).coerceIn(16f, 240f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = scaledSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bounds = Rect()
        paint.getTextBounds(text, 0, text.length, bounds)
        val cx = (normX.coerceIn(0.05f, 0.95f) * source.width) - bounds.width() / 2f
        val cy = (normY.coerceIn(0.08f, 0.95f) * source.height)
        if (withPillBackground) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(170, 0, 0, 0)
            }
            val pad = scaledSize * 0.35f
            canvas.drawRoundRect(
                RectF(cx - pad, cy - bounds.height() - pad, cx + bounds.width() + pad, cy + pad),
                16f,
                16f,
                bgPaint
            )
        }
        canvas.drawText(text, cx, cy, paint)
        out
    }

    suspend fun addImageWatermark(
        source: Bitmap,
        text: String,
        opacity: Float,
        textSizeSp: Float,
        tiled: Boolean
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val scaledSize = (textSizeSp * (source.width / 400f)).coerceIn(18f, 200f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = (opacity.coerceIn(0.08f, 1f) * 255).roundToInt()
            textSize = scaledSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(4f, 2f, 2f, Color.argb(140, 0, 0, 0))
        }
        val textW = paint.measureText(text)
        if (tiled) {
            canvas.save()
            canvas.rotate(-30f, source.width / 2f, source.height / 2f)
            val stepX = max(textW + scaledSize * 2f, 160f)
            val stepY = scaledSize * 3.5f
            var y = -source.height.toFloat()
            while (y < source.height * 2f) {
                var x = -source.width.toFloat()
                while (x < source.width * 2f) {
                    canvas.drawText(text, x, y, paint)
                    x += stepX
                }
                y += stepY
            }
            canvas.restore()
        } else {
            val margin = scaledSize * 0.8f
            canvas.drawText(text, source.width - textW - margin, source.height - margin, paint)
        }
        out
    }

    suspend fun createPassportPhoto(
        source: Bitmap,
        standard: PassportStandard,
        bgColor: Int?,
        printableSheet: Boolean
    ): Bitmap = withContext(Dispatchers.Default) {
        val targetRatio = standard.widthPx.toFloat() / standard.heightPx
        val srcRatio = source.width.toFloat() / source.height
        val (cropW, cropH) = if (srcRatio > targetRatio) {
            (source.height * targetRatio).roundToInt() to source.height
        } else {
            source.width to (source.width / targetRatio).roundToInt()
        }
        val cropX = max(0, (source.width - cropW) / 2)
        val cropY = max(0, (source.height - cropH) / 2)
        val cropped = Bitmap.createBitmap(source, cropX, cropY, cropW, cropH)
        val single = Bitmap.createScaledBitmap(cropped, standard.widthPx, standard.heightPx, true)
        if (cropped !== source) cropped.recycle()

        val finalSingle = if (bgColor != null) {
            val layered = Bitmap.createBitmap(standard.widthPx, standard.heightPx, Bitmap.Config.ARGB_8888)
            val c = Canvas(layered)
            c.drawColor(bgColor)
            c.drawBitmap(single, 0f, 0f, null)
            single.recycle()
            layered
        } else {
            single
        }

        if (!printableSheet) return@withContext finalSingle

        // 4x6 inch sheet at 300 DPI = 1800 x 1200 px (2 rows x 4 columns)
        val sheetW = 1800
        val sheetH = 1200
        val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.WHITE)
        val borderPaint = Paint().apply {
            color = Color.LTGRAY
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val cols = 4
        val rows = 2
        val gapX = (sheetW - cols * finalSingle.width) / (cols + 1)
        val gapY = (sheetH - rows * finalSingle.height) / (rows + 1)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val x = gapX + c * (finalSingle.width + gapX)
                val y = gapY + r * (finalSingle.height + gapY)
                canvas.drawBitmap(finalSingle, x.toFloat(), y.toFloat(), null)
                canvas.drawRect(
                    x.toFloat(),
                    y.toFloat(),
                    (x + finalSingle.width).toFloat(),
                    (y + finalSingle.height).toFloat(),
                    borderPaint
                )
            }
        }
        finalSingle.recycle()
        sheet
    }

    suspend fun combineIdCardFrontBack(front: Bitmap, back: Bitmap): Bitmap =
        withContext(Dispatchers.Default) {
            val canvasW = 1240
            val canvasH = 1754 // A4 @ 150 DPI
            val out = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawColor(Color.WHITE)
            val maxCardW = 860f
            val maxCardH = 540f

            fun drawCenteredCard(bmp: Bitmap, centerY: Float) {
                val scale = min(maxCardW / bmp.width, maxCardH / bmp.height)
                val dw = bmp.width * scale
                val dh = bmp.height * scale
                val left = (canvasW - dw) / 2f
                val top = centerY - dh / 2f
                canvas.drawBitmap(bmp, null, RectF(left, top, left + dw, top + dh), Paint(Paint.FILTER_BITMAP_FLAG))
            }

            drawCenteredCard(front, canvasH * 0.30f)
            drawCenteredCard(back, canvasH * 0.70f)
            out
        }

    suspend fun buildCollage(
        bitmaps: List<Bitmap>,
        gapPx: Int = 16,
        bgColor: Int = Color.WHITE
    ): Bitmap = withContext(Dispatchers.Default) {
        require(bitmaps.isNotEmpty()) { "Select at least 1 image for collage." }
        val size = 1440
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(bgColor)
        val count = bitmaps.size.coerceAtMost(6)
        val cols = if (count <= 2) count else if (count <= 4) 2 else 3
        val rows = (count + cols - 1) / cols
        val cellW = (size - gapPx * (cols + 1)) / cols
        val cellH = (size - gapPx * (rows + 1)) / rows
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        for (i in 0 until count) {
            val r = i / cols
            val c = i % cols
            val left = gapPx + c * (cellW + gapPx)
            val top = gapPx + r * (cellH + gapPx)
            val bmp = bitmaps[i]
            val srcRatio = bmp.width.toFloat() / bmp.height
            val dstRatio = cellW.toFloat() / cellH
            val srcRect = if (srcRatio > dstRatio) {
                val sw = (bmp.height * dstRatio).roundToInt()
                val sx = (bmp.width - sw) / 2
                Rect(sx, 0, sx + sw, bmp.height)
            } else {
                val sh = (bmp.width / dstRatio).roundToInt()
                val sy = (bmp.height - sh) / 2
                Rect(0, sy, bmp.width, sy + sh)
            }
            canvas.drawBitmap(bmp, srcRect, Rect(left, top, left + cellW, top + cellH), paint)
        }
        out
    }

    suspend fun bitmapsToPdf(
        context: Context,
        bitmaps: List<Bitmap>,
        outputUri: Uri
    ) = withContext(Dispatchers.IO) {
        require(bitmaps.isNotEmpty()) { "No pages to export." }
        PDDocument().use { doc ->
            for (bmp in bitmaps) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                val pdImg = JPEGFactory.createFromImage(doc, bmp, 0.90f)
                val margin = 20f
                val availW = PDRectangle.A4.width - margin * 2
                val availH = PDRectangle.A4.height - margin * 2
                val scale = min(availW / bmp.width, availH / bmp.height)
                val dw = bmp.width * scale
                val dh = bmp.height * scale
                val x = (PDRectangle.A4.width - dw) / 2f
                val y = (PDRectangle.A4.height - dh) / 2f
                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(pdImg, x, y, dw, dh)
                }
            }
            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                doc.save(out)
            } ?: throw IllegalStateException("Cannot save PDF.")
        }
    }

    // ML Kit OCR
    suspend fun recognizeText(bitmap: Bitmap): String = withContext(Dispatchers.Default) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val result = recognizer.process(image).awaitTask()
            result.text
        } finally {
            recognizer.close()
        }
    }

    // ML Kit Barcode / QR
    suspend fun scanBarcodesFromBitmap(bitmap: Bitmap): List<String> = withContext(Dispatchers.Default) {
        val scanner = BarcodeScanning.getClient()
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val barcodes = scanner.process(image).awaitTask()
            barcodes.mapNotNull { it.rawValue ?: it.displayValue }
        } finally {
            scanner.close()
        }
    }

    // ML Kit Subject Segmentation (Background Remover)
    suspend fun removeBackground(source: Bitmap): Bitmap = withContext(Dispatchers.Default) {
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundBitmap()
            .build()
        val segmenter = SubjectSegmentation.getClient(options)
        try {
            val image = InputImage.fromBitmap(source, 0)
            val result = segmenter.process(image).awaitTask()
            result.foregroundBitmap
                ?: throw IllegalStateException("No foreground subject detected in this image.")
        } finally {
            segmenter.close()
        }
    }
}
