package com.smarttoolspro.app.features.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.smarttoolspro.app.core.storage.StorageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.roundToInt

data class VideoMetadataInfo(
    val fileName: String,
    val fileSize: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val bitrateBps: Long,
    val mimeType: String,
    val rotation: Int
)

object VideoEngine {

    fun inspectVideo(context: Context, uri: Uri): VideoMetadataInfo {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
            val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                ?: context.contentResolver.getType(uri) ?: "video/mp4"
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            VideoMetadataInfo(
                fileName = StorageUtils.getFileName(context, uri),
                fileSize = StorageUtils.formatFileSize(StorageUtils.getFileSize(context, uri)),
                durationMs = dur,
                width = w,
                height = h,
                bitrateBps = bitrate,
                mimeType = mime,
                rotation = rot
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun extractFrameAtMs(
        context: Context,
        uri: Uri,
        timeMs: Long
    ): Bitmap = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.getFrameAtTime(timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: throw IllegalStateException("Unable to decode frame at selected timestamp.")
        } finally {
            runCatching { retriever.release() }
        }
    }

    @OptIn(UnstableApi::class)
    suspend fun transformVideo(
        context: Context,
        inputUri: Uri,
        outputUri: Uri,
        startMs: Long = 0L,
        endMs: Long = 0L,
        audioOnly: Boolean = false,
        targetHeight: Int? = null,
        targetBitrate: Int? = null
    ) {
        val ext = if (audioOnly) ".m4a" else ".mp4"
        val tempOut = File.createTempFile("vid_proc_", ext, context.cacheDir)
        try {
            val itemBuilder = MediaItem.Builder().setUri(inputUri)
            if (endMs > startMs && startMs >= 0L) {
                itemBuilder.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(startMs)
                        .setEndPositionMs(endMs)
                        .build()
                )
            }
            val editedBuilder = EditedMediaItem.Builder(itemBuilder.build())
            if (audioOnly) {
                editedBuilder.setRemoveVideo(true)
            } else if (targetHeight != null && targetHeight > 0) {
                editedBuilder.setEffects(
                    Effects(emptyList(), listOf(Presentation.createForHeight(targetHeight)))
                )
            }
            val editedItem = editedBuilder.build()

            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Unit> { cont ->
                    val tBuilder = Transformer.Builder(context)
                        .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    if (!audioOnly) {
                        tBuilder.setVideoMimeType(MimeTypes.VIDEO_H264)
                        if (targetBitrate != null && targetBitrate > 0) {
                            val encoderFactory = DefaultEncoderFactory.Builder(context)
                                .setRequestedVideoEncoderSettings(
                                    VideoEncoderSettings.Builder()
                                        .setBitrate(targetBitrate)
                                        .build()
                                )
                                .build()
                            tBuilder.setEncoderFactory(encoderFactory)
                        }
                    }
                    val transformer = tBuilder
                        .addListener(object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                if (cont.isActive) cont.resume(Unit)
                            }

                            override fun onError(
                                composition: Composition,
                                exportResult: ExportResult,
                                exportException: ExportException
                            ) {
                                if (cont.isActive) cont.resumeWithException(exportException)
                            }
                        })
                        .build()
                    cont.invokeOnCancellation { runCatching { transformer.cancel() } }
                    transformer.start(editedItem, tempOut.absolutePath)
                }
            }

            withContext(Dispatchers.IO) {
                tempOut.inputStream().use { input ->
                    context.contentResolver.openOutputStream(outputUri)?.use { out ->
                        input.copyTo(out)
                    } ?: throw IllegalStateException("Cannot save output file.")
                }
            }
        } finally {
            tempOut.delete()
        }
    }

    // Pure-Kotlin Animated GIF89a Encoder (works on all ABIs with low memory)
    suspend fun videoToAnimatedGif(
        context: Context,
        inputUri: Uri,
        startMs: Long,
        endMs: Long,
        fps: Int,
        outputUri: Uri
    ): Int = withContext(Dispatchers.IO) {
        val safeEnd = max(startMs + 500L, endMs).coerceAtMost(startMs + 10_000L)
        val stepMs = (1000L / fps.coerceIn(2, 12)).coerceAtLeast(80L)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, inputUri)
            val sample = retriever.getFrameAtTime(startMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: throw IllegalStateException("Cannot read video frames.")
            val outW = 320
            val outH = max(60, ((sample.height.toFloat() / max(1, sample.width)) * outW).roundToInt())
            sample.recycle()

            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                writeGifHeader(out, outW, outH)
                var currentMs = startMs
                var frameCount = 0
                while (currentMs <= safeEnd && frameCount < 80) {
                    val raw = retriever.getFrameAtTime(currentMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (raw != null) {
                        val scaled = Bitmap.createScaledBitmap(raw, outW, outH, true)
                        if (scaled !== raw) raw.recycle()
                        writeGifFrame(out, scaled, (stepMs / 10L).toInt())
                        scaled.recycle()
                        frameCount++
                    }
                    currentMs += stepMs
                }
                out.write(0x3B) // GIF Trailer
                frameCount
            } ?: throw IllegalStateException("Cannot open output GIF stream.")
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun writeGifHeader(out: OutputStream, width: Int, height: Int) {
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        out.write(width and 0xFF); out.write((width shr 8) and 0xFF)
        out.write(height and 0xFF); out.write((height shr 8) and 0xFF)
        out.write(0xF7) // Global Color Table flag + 256 colors (8-bit RGB332)
        out.write(0x00) // Background index
        out.write(0x00) // Pixel aspect ratio

        // 256-entry RGB332 Global Color Table
        for (i in 0 until 256) {
            val r = ((i shr 5) and 0x07) * 255 / 7
            val g = ((i shr 2) and 0x07) * 255 / 7
            val b = (i and 0x03) * 255 / 3
            out.write(r); out.write(g); out.write(b)
        }

        // Netscape 2.0 infinite loop extension
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B))
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(0x03, 0x01, 0x00, 0x00, 0x00))
    }

    private fun writeGifFrame(out: OutputStream, bmp: Bitmap, delayCs: Int) {
        val w = bmp.width
        val h = bmp.height
        // Graphic Control Extension
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 0x04, 0x00))
        out.write(delayCs and 0xFF); out.write((delayCs shr 8) and 0xFF)
        out.write(0x00); out.write(0x00)

        // Image Descriptor
        out.write(0x2C)
        out.write(0x00); out.write(0x00); out.write(0x00); out.write(0x00)
        out.write(w and 0xFF); out.write((w shr 8) and 0xFF)
        out.write(h and 0xFF); out.write((h shr 8) and 0xFF)
        out.write(0x00)

        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)

        val lzwBytes = ByteArrayOutputStream()
        var bitBuf = 0
        var bitCount = 0
        fun emit9BitCode(code: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += 9
            while (bitCount >= 8) {
                lzwBytes.write(bitBuf and 0xFF)
                bitBuf = bitBuf shr 8
                bitCount -= 8
            }
        }

        emit9BitCode(256) // Clear code
        var sinceClear = 0
        for (c in pixels) {
            val idx = ((Color.red(c) shr 5) shl 5) or
                ((Color.green(c) shr 5) shl 2) or
                (Color.blue(c) shr 6)
            emit9BitCode(idx)
            sinceClear++
            if (sinceClear >= 240) {
                emit9BitCode(256)
                sinceClear = 0
            }
        }
        emit9BitCode(257) // End of Information
        if (bitCount > 0) lzwBytes.write(bitBuf and 0xFF)

        out.write(0x08) // LZW Minimum Code Size = 8
        val raw = lzwBytes.toByteArray()
        var offset = 0
        while (offset < raw.size) {
            val chunkLen = minOf(255, raw.size - offset)
            out.write(chunkLen)
            out.write(raw, offset, chunkLen)
            offset += chunkLen
        }
        out.write(0x00) // Block terminator
    }
}
