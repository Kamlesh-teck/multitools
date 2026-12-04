package com.smarttoolspro.app.features.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.smarttoolspro.app.core.storage.StorageUtils
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min

data class PdfMetadataInfo(
    val fileName: String,
    val fileSize: String,
    val pageCount: Int,
    val version: Float,
    val isEncrypted: Boolean,
    val title: String,
    val author: String,
    val subject: String,
    val keywords: String,
    val creator: String,
    val producer: String
)

enum class SignaturePosition(val label: String) {
    BOTTOM_RIGHT("Bottom Right"),
    BOTTOM_LEFT("Bottom Left"),
    CENTER("Center")
}

object PdfEngine {

    fun parsePageRanges(input: String, totalPages: Int): List<Int> {
        if (totalPages <= 0) throw IllegalArgumentException("PDF has no pages.")
        val clean = input.trim()
        if (clean.isEmpty()) throw IllegalArgumentException("Enter page numbers (e.g. 1-3, 5).")
        val result = mutableListOf<Int>()
        for (part in clean.split(",")) {
            val token = part.trim()
            if (token.isEmpty()) continue
            if ("-" in token) {
                val bounds = token.split("-")
                if (bounds.size != 2) throw IllegalArgumentException("Invalid range: $token")
                val start = bounds[0].trim().toIntOrNull()
                    ?: throw IllegalArgumentException("Invalid number in range: $token")
                val end = bounds[1].trim().toIntOrNull()
                    ?: throw IllegalArgumentException("Invalid number in range: $token")
                if (start < 1 || end > totalPages || start > end) {
                    throw IllegalArgumentException("Range $token out of bounds (1-$totalPages)")
                }
                for (p in start..end) result.add(p - 1)
            } else {
                val page = token.toIntOrNull()
                    ?: throw IllegalArgumentException("Invalid page number: $token")
                if (page < 1 || page > totalPages) {
                    throw IllegalArgumentException("Page $page out of bounds (1-$totalPages)")
                }
                result.add(page - 1)
            }
        }
        if (result.isEmpty()) throw IllegalArgumentException("No valid pages selected.")
        return result
    }

    suspend fun getPageCount(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            PDDocument.load(stream).use { doc -> doc.numberOfPages }
        } ?: throw IllegalStateException("Cannot open PDF file.")
    }

    suspend fun renderPdfPage(
        context: Context,
        uri: Uri,
        pageIndex: Int,
        maxWidth: Int = 1200
    ): Pair<Bitmap, Int> = withContext(Dispatchers.IO) {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("Cannot open PDF descriptor.")
        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val count = renderer.pageCount
                if (count == 0) throw IllegalStateException("PDF contains 0 pages.")
                val safeIndex = pageIndex.coerceIn(0, count - 1)
                renderer.openPage(safeIndex).use { page ->
                    val scale = maxWidth.toFloat() / max(1, page.width)
                    val targetW = max(1, (page.width * scale).toInt())
                    val targetH = max(1, (page.height * scale).toInt())
                    val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap to count
                }
            }
        }
    }

    // 1. Image to PDF
    suspend fun imagesToPdf(
        context: Context,
        imageUris: List<Uri>,
        outputUri: Uri,
        fitToImage: Boolean = false
    ) = withContext(Dispatchers.IO) {
        if (imageUris.isEmpty()) throw IllegalArgumentException("Select at least one image.")
        PDDocument().use { doc ->
            for (uri in imageUris) {
                val bitmap = StorageUtils.decodeSampledBitmap(context, uri, 2000)
                    ?: throw IllegalStateException("Failed to decode image: ${StorageUtils.getFileName(context, uri)}")
                try {
                    val pageRect = if (fitToImage) {
                        PDRectangle(bitmap.width.toFloat(), bitmap.height.toFloat())
                    } else {
                        PDRectangle.A4
                    }
                    val page = PDPage(pageRect)
                    doc.addPage(page)
                    val pdImage = JPEGFactory.createFromImage(doc, bitmap, 0.88f)
                    val margin = if (fitToImage) 0f else 24f
                    val availW = pageRect.width - margin * 2
                    val availH = pageRect.height - margin * 2
                    val scale = min(availW / bitmap.width, availH / bitmap.height)
                    val drawW = bitmap.width * scale
                    val drawH = bitmap.height * scale
                    val x = (pageRect.width - drawW) / 2f
                    val y = (pageRect.height - drawH) / 2f

                    PDPageContentStream(doc, page).use { cs ->
                        cs.drawImage(pdImage, x, y, drawW, drawH)
                    }
                } finally {
                    bitmap.recycle()
                }
            }
            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                doc.save(out)
            } ?: throw IllegalStateException("Cannot write output PDF.")
        }
    }

    // 2. Text to PDF
    suspend fun textToPdf(
        context: Context,
        rawText: String,
        outputUri: Uri,
        fontSize: Float = 12f
    ) = withContext(Dispatchers.IO) {
        if (rawText.isBlank()) throw IllegalArgumentException("Enter some text first.")
        val font = PDType1Font.HELVETICA
        val sanitized = buildString {
            for (ch in rawText.replace("\t", "    ")) {
                if (ch == '\n' || ch == '\r') {
                    append(ch)
                } else if (runCatching { font.getStringWidth(ch.toString()) }.isSuccess) {
                    append(ch)
                } else {
                    append('?')
                }
            }
        }

        PDDocument().use { doc ->
            val margin = 48f
            val leading = fontSize * 1.45f
            val pageWidth = PDRectangle.A4.width
            val pageHeight = PDRectangle.A4.height
            val usableWidth = pageWidth - margin * 2

            val wrappedLines = mutableListOf<String>()
            for (paragraph in sanitized.split("\n")) {
                val cleanPara = paragraph.replace("\r", "")
                if (cleanPara.isEmpty()) {
                    wrappedLines.add("")
                    continue
                }
                val words = cleanPara.split(" ")
                var currentLine = StringBuilder()
                for (word in words) {
                    val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
                    val width = (font.getStringWidth(candidate) / 1000f) * fontSize
                    if (width <= usableWidth) {
                        currentLine = StringBuilder(candidate)
                    } else {
                        if (currentLine.isNotEmpty()) {
                            wrappedLines.add(currentLine.toString())
                        }
                        currentLine = StringBuilder(word)
                    }
                }
                if (currentLine.isNotEmpty()) wrappedLines.add(currentLine.toString())
            }

            var page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            var cs = PDPageContentStream(doc, page)
            var y = pageHeight - margin

            cs.beginText()
            cs.setFont(font, fontSize)
            cs.newLineAtOffset(margin, y)

            for (line in wrappedLines) {
                if (y - leading < margin) {
                    cs.endText()
                    cs.close()
                    page = PDPage(PDRectangle.A4)
                    doc.addPage(page)
                    cs = PDPageContentStream(doc, page)
                    y = pageHeight - margin
                    cs.beginText()
                    cs.setFont(font, fontSize)
                    cs.newLineAtOffset(margin, y)
                }
                cs.showText(line)
                cs.newLineAtOffset(0f, -leading)
                y -= leading
            }

            cs.endText()
            cs.close()

            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                doc.save(out)
            } ?: throw IllegalStateException("Cannot write output PDF.")
        }
    }

    // 4. PDF Merger
    suspend fun mergePdfs(
        context: Context,
        inputUris: List<Uri>,
        outputUri: Uri
    ) = withContext(Dispatchers.IO) {
        if (inputUris.size < 2) throw IllegalArgumentException("Select at least 2 PDF files to merge.")
        val openDocs = mutableListOf<PDDocument>()
        try {
            PDDocument().use { destDoc ->
                for (uri in inputUris) {
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Cannot open ${StorageUtils.getFileName(context, uri)}")
                    val srcDoc = stream.use { PDDocument.load(it) }
                    openDocs.add(srcDoc)
                    for (i in 0 until srcDoc.numberOfPages) {
                        destDoc.importPage(srcDoc.getPage(i))
                    }
                }
                context.contentResolver.openOutputStream(outputUri)?.use { out ->
                    destDoc.save(out)
                } ?: throw IllegalStateException("Cannot write merged PDF.")
            }
        } finally {
            openDocs.forEach { runCatching { it.close() } }
        }
    }

    // 5 & 11. PDF Splitter / Page Extractor
    suspend fun extractPagesToPdf(
        context: Context,
        inputUri: Uri,
        rangeSpec: String,
        outputUri: Uri
    ): Int = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(inputUri)?.use { stream ->
            PDDocument.load(stream).use { srcDoc ->
                val indices = parsePageRanges(rangeSpec, srcDoc.numberOfPages)
                PDDocument().use { destDoc ->
                    for (idx in indices) {
                        destDoc.importPage(srcDoc.getPage(idx))
                    }
                    context.contentResolver.openOutputStream(outputUri)?.use { out ->
                        destDoc.save(out)
                    } ?: throw IllegalStateException("Cannot write output PDF.")
                }
                indices.size
            }
        } ?: throw IllegalStateException("Cannot open source PDF.")
    }

    // 5b. Split every page into separate PDFs inside a ZIP
    suspend fun splitAllPagesToZip(
        context: Context,
        inputUri: Uri,
        outputZipUri: Uri
    ): Int = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(inputUri)?.use { stream ->
            PDDocument.load(stream).use { srcDoc ->
                val total = srcDoc.numberOfPages
                context.contentResolver.openOutputStream(outputZipUri)?.use { rawOut ->
                    ZipOutputStream(rawOut).use { zipOut ->
                        for (i in 0 until total) {
                            PDDocument().use { singleDoc ->
                                singleDoc.importPage(srcDoc.getPage(i))
                                val baos = ByteArrayOutputStream()
                                singleDoc.save(baos)
                                zipOut.putNextEntry(ZipEntry("page_${i + 1}.pdf"))
                                zipOut.write(baos.toByteArray())
                                zipOut.closeEntry()
                            }
                        }
                    }
                } ?: throw IllegalStateException("Cannot write ZIP file.")
                total
            }
        } ?: throw IllegalStateException("Cannot open source PDF.")
    }

    // 6. PDF Compressor
    suspend fun compressPdf(
        context: Context,
        inputUri: Uri,
        outputUri: Uri,
        jpegQuality: Float = 0.55f,
        maxWidthPx: Int = 1100
    ) = withContext(Dispatchers.IO) {
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Cannot open PDF file.")
        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                if (renderer.pageCount == 0) throw IllegalStateException("PDF is empty.")
                PDDocument().use { outDoc ->
                    for (i in 0 until renderer.pageCount) {
                        renderer.openPage(i).use { page ->
                            val scale = min(1.5f, maxWidthPx.toFloat() / max(1, page.width))
                            val w = max(1, (page.width * scale).toInt())
                            val h = max(1, (page.height * scale).toInt())
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            try {
                                Canvas(bmp).drawColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                val pdfPage = PDPage(PDRectangle(page.width.toFloat(), page.height.toFloat()))
                                outDoc.addPage(pdfPage)
                                val pdImg = JPEGFactory.createFromImage(outDoc, bmp, jpegQuality.coerceIn(0.2f, 0.95f))
                                PDPageContentStream(outDoc, pdfPage).use { cs ->
                                    cs.drawImage(pdImg, 0f, 0f, pdfPage.mediaBox.width, pdfPage.mediaBox.height)
                                }
                            } finally {
                                bmp.recycle()
                            }
                        }
                    }
                    context.contentResolver.openOutputStream(outputUri)?.use { out ->
                        outDoc.save(out)
                    } ?: throw IllegalStateException("Cannot write compressed PDF.")
                }
            }
        }
    }

    // 7. PDF Page Reorder
    suspend fun reorderPdfPages(
        context: Context,
        inputUri: Uri,
        newZeroBasedOrder: List<Int>,
        outputUri: Uri
    ) = withContext(Dispatchers.IO) {
        if (newZeroBasedOrder.isEmpty()) throw IllegalArgumentException("At least one page must remain.")
        context.contentResolver.openInputStream(inputUri)?.use { stream ->
            PDDocument.load(stream).use { srcDoc ->
                PDDocument().use { destDoc ->
                    for (pageIdx in newZeroBasedOrder) {
                        if (pageIdx in 0 until srcDoc.numberOfPages) {
                            destDoc.importPage(srcDoc.getPage(pageIdx))
                        }
                    }
                    context.contentResolver.openOutputStream(outputUri)?.use { out ->
                        destDoc.save(out)
                    } ?: throw IllegalStateException("Cannot write reordered PDF.")
                }
            }
        } ?: throw IllegalStateException("Cannot open source PDF.")
    }

    // 8. PDF Rotate
    suspend fun rotatePdf(
        context: Context,
        inputUri: Uri,
        degrees: Int,
        rangeSpec: String?,
        outputUri: Uri
    ) = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(inputUri)?.use { stream ->
            PDDocument.load(stream).use { doc ->
                val targets = if (rangeSpec.isNullOrBlank()) {
                    (0 until doc.numberOfPages).toSet()
                } else {
                    parsePageRanges(rangeSpec, doc.numberOfPages).toSet()
                }
                for (idx in targets) {
                    val page = doc.getPage(idx)
                    page.rotation = (page.rotation + degrees) % 360
                }
                context.contentResolver.openOutputStream(outputUri)?.use { out ->
                    doc.save(out)
                } ?: throw IllegalStateException("Cannot write rotated PDF.")
            }
        } ?: throw IllegalStateException("Cannot open source PDF.")
    }

    // 9. PDF Lock
    suspend fun lockPdf(
        context: Context,
        inputUri: Uri,
        userPassword: String,
        ownerPassword: String,
        outputUri: Uri
    ) = withContext(Dispatchers.IO) {
        if (userPassword.isBlank()) throw IllegalArgumentException("Password cannot be empty.")
        val effectiveOwner = ownerPassword.ifBlank { userPassword }
        context.contentResolver.openInputStream(inputUri)?.use { stream ->
            PDDocument.load(stream).use { doc ->
                val ap = AccessPermission()
                val spp = StandardProtectionPolicy(effectiveOwner, userPassword, ap).apply {
                    encryptionKeyLength = 128
                }
                doc.protect(spp)
                context.contentResolver.openOutputStream(outputUri)?.use { out ->
                    doc.save(out)
                } ?: throw IllegalStateException("Cannot write locked PDF.")
            }
        } ?: throw IllegalStateException("Cannot open source PDF.")
    }

    // 10. PDF Unlock
    suspend fun unlockPdf(
        context: Context,
        inputUri: Uri,
        password: String,
        outputUri: Uri
    ) = withContext(Dispatchers.IO) {
        if (password.isBlank()) throw IllegalArgumentException("Enter the current PDF password.")
        context.contentResolver.openInputStream(inputUri)?.use { stream ->
            PDDocument.load(stream, password).use { doc ->
                doc.isAllSecurityToBeRemoved = true
                context.contentResolver.openOutputStream(outputUri)?.use { out ->
                    doc.save(out)
                } ?: throw IllegalStateException("Cannot write unlocked PDF.")
            }
        } ?: throw IllegalStateException("Cannot open encrypted PDF.")
    }

    // 12. PDF to Images (ZIP of PNGs)
    suspend fun pdfToImagesZip(
        context: Context,
        inputUri: Uri,
        outputZipUri: Uri
    ): Int = withContext(Dispatchers.IO) {
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Cannot open PDF file.")
        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val count = renderer.pageCount
                if (count == 0) throw IllegalStateException("PDF is empty.")
                context.contentResolver.openOutputStream(outputZipUri)?.use { rawOut ->
                    ZipOutputStream(rawOut).use { zipOut ->
                        for (i in 0 until count) {
                            renderer.openPage(i).use { page ->
                                val scale = min(2f, 1440f / max(1, page.width))
                                val w = max(1, (page.width * scale).toInt())
                                val h = max(1, (page.height * scale).toInt())
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                try {
                                    Canvas(bmp).drawColor(Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    zipOut.putNextEntry(ZipEntry("page_${i + 1}.png"))
                                    bmp.compress(Bitmap.CompressFormat.PNG, 100, zipOut)
                                    zipOut.closeEntry()
                                } finally {
                                    bmp.recycle()
                                }
                            }
                        }
                    }
                } ?: throw IllegalStateException("Cannot write output ZIP.")
                count
            }
        }
    }

    // 13. PDF Metadata Viewer & Editor
    suspend fun readMetadata(context: Context, uri: Uri): PdfMetadataInfo = withContext(Dispatchers.IO) {
        val name = StorageUtils.getFileName(context, uri)
        val size = StorageUtils.formatFileSize(StorageUtils.getFileSize(context, uri))
        context.contentResolver.openInputStream(uri)?.use { stream ->
            PDDocument.load(stream).use { doc ->
                val info = doc.documentInformation
                PdfMetadataInfo(
                    fileName = name,
                    fileSize = size,
                    pageCount = doc.numberOfPages,
                    version = doc.version,
                    isEncrypted = doc.isEncrypted,
                    title = info.title.orEmpty(),
                    author = info.author.orEmpty(),
                    subject = info.subject.orEmpty(),
                    keywords = info.keywords.orEmpty(),
                    creator = info.creator.orEmpty(),
                    producer = info.producer.orEmpty()
                )
            }
        } ?: throw IllegalStateException("Cannot read PDF metadata.")
    }

    suspend fun updateMetadata(
        context: Context,
        inputUri: Uri,
        title: String,
        author: String,
        subject: String,
        keywords: String,
        outputUri: Uri
    ) = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(inputUri)?.use { stream ->
            PDDocument.load(stream).use { doc ->
                val info = doc.documentInformation
                info.title = title
                info.author = author
                info.subject = subject
                info.keywords = keywords
                doc.documentInformation = info
                context.contentResolver.openOutputStream(outputUri)?.use { out ->
                    doc.save(out)
                } ?: throw IllegalStateException("Cannot save updated PDF.")
            }
        } ?: throw IllegalStateException("Cannot open source PDF.")
    }

    // 14. PDF Signature
    fun strokesToSignatureBitmap(
        strokes: List<List<Pair<Float, Float>>>,
        canvasWidth: Int,
        canvasHeight: Int,
        strokeColor: Int = Color.rgb(15, 45, 130)
    ): Bitmap {
        val w = max(100, canvasWidth)
        val h = max(60, canvasHeight)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = strokeColor
            style = Paint.Style.STROKE
            strokeWidth = 7f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (stroke in strokes) {
            if (stroke.size < 2) continue
            val path = Path().apply {
                moveTo(stroke[0].first, stroke[0].second)
                for (i in 1 until stroke.size) {
                    lineTo(stroke[i].first, stroke[i].second)
                }
            }
            canvas.drawPath(path, paint)
        }
        return bmp
    }

    suspend fun stampSignature(
        context: Context,
        inputUri: Uri,
        signatureBitmap: Bitmap,
        pageNumberOneBased: Int,
        position: SignaturePosition,
        outputUri: Uri
    ) = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(inputUri)?.use { stream ->
            PDDocument.load(stream).use { doc ->
                if (pageNumberOneBased !in 1..doc.numberOfPages) {
                    throw IllegalArgumentException("Page must be between 1 and ${doc.numberOfPages}")
                }
                val page = doc.getPage(pageNumberOneBased - 1)
                val pdImg = LosslessFactory.createFromImage(doc, signatureBitmap)
                val box = page.mediaBox
                val sigW = min(180f, box.width * 0.35f)
                val sigH = sigW * (signatureBitmap.height.toFloat() / max(1, signatureBitmap.width))
                val margin = 36f
                val (x, y) = when (position) {
                    SignaturePosition.BOTTOM_RIGHT -> (box.width - sigW - margin) to margin
                    SignaturePosition.BOTTOM_LEFT -> margin to margin
                    SignaturePosition.CENTER -> ((box.width - sigW) / 2f) to ((box.height - sigH) / 2f)
                }
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.drawImage(pdImg, x, y, sigW, sigH)
                }
                context.contentResolver.openOutputStream(outputUri)?.use { out ->
                    doc.save(out)
                } ?: throw IllegalStateException("Cannot save signed PDF.")
            }
        } ?: throw IllegalStateException("Cannot open source PDF.")
    }

    // 15. PDF Watermark
    suspend fun addWatermark(
        context: Context,
        inputUri: Uri,
        watermarkText: String,
        fontSize: Float = 44f,
        opacity: Float = 0.25f,
        angleDegrees: Double = 45.0,
        outputUri: Uri
    ) = withContext(Dispatchers.IO) {
        val cleanText = watermarkText.trim()
        if (cleanText.isEmpty()) throw IllegalArgumentException("Enter watermark text.")
        val font = PDType1Font.HELVETICA_BOLD
        val safeText = buildString {
            for (ch in cleanText) {
                if (runCatching { font.getStringWidth(ch.toString()) }.isSuccess) append(ch)
            }
        }.ifEmpty { "WATERMARK" }

        context.contentResolver.openInputStream(inputUri)?.use { stream ->
            PDDocument.load(stream).use { doc ->
                val textWidth = (font.getStringWidth(safeText) / 1000f) * fontSize
                for (i in 0 until doc.numberOfPages) {
                    val page = doc.getPage(i)
                    val box = page.mediaBox
                    val gs = PDExtendedGraphicsState().apply {
                        nonStrokingAlphaConstant = opacity.coerceIn(0.05f, 1f)
                    }
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.setGraphicsStateParameters(gs)
                        cs.beginText()
                        cs.setFont(font, fontSize)
                        cs.setNonStrokingColor(140, 140, 140)
                        val cx = (box.width - textWidth * 0.7f) / 2f
                        val cy = box.height / 2f
                        val matrix = Matrix.getRotateInstance(Math.toRadians(angleDegrees), cx, cy)
                        cs.setTextMatrix(matrix)
                        cs.showText(safeText)
                        cs.endText()
                    }
                }
                context.contentResolver.openOutputStream(outputUri)?.use { out ->
                    doc.save(out)
                } ?: throw IllegalStateException("Cannot save watermarked PDF.")
            }
        } ?: throw IllegalStateException("Cannot open source PDF.")
    }
}
