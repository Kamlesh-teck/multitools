package com.smarttoolspro.app.features.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.smarttoolspro.app.core.storage.StorageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object AudioEngine {

    fun getDurationMs(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun extractWaveform(
        context: Context,
        uri: Uri,
        barCount: Int = 56
    ): List<Float> = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrack = -1
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    break
                }
            }
            if (audioTrack < 0) return@withContext List(barCount) { 0.3f }
            extractor.selectTrack(audioTrack)

            val durationUs = runCatching {
                extractor.getTrackFormat(audioTrack).getLong(MediaFormat.KEY_DURATION)
            }.getOrDefault(0L)

            val peaks = FloatArray(barCount)
            val buffer = java.nio.ByteBuffer.allocate(8192)
            var stepIndex = 0
            while (stepIndex < barCount) {
                if (durationUs > 0L) {
                    val targetUs = (durationUs * stepIndex) / barCount
                    extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                }
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size <= 0) break
                var sum = 0L
                var samples = 0
                var pos = 0
                while (pos + 1 < size) {
                    val sample = ((buffer.get(pos + 1).toInt() shl 8) or (buffer.get(pos).toInt() and 0xFF)).toShort()
                    sum += abs(sample.toInt())
                    samples++
                    pos += 4
                }
                val avg = if (samples > 0) (sum.toFloat() / samples) / 32768f else 0.1f
                peaks[stepIndex] = avg.coerceIn(0.08f, 1f)
                stepIndex++
                if (durationUs <= 0L && !extractor.advance()) break
            }
            val maxPeak = peaks.maxOrNull()?.takeIf { it > 0.05f } ?: 1f
            peaks.map { (it / maxPeak).coerceIn(0.1f, 1f) }
        } catch (_: Exception) {
            List(barCount) { 0.35f }
        } finally {
            runCatching { extractor.release() }
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun runTransformerToUri(
        context: Context,
        outputUri: Uri,
        block: (Transformer, String) -> Unit
    ) {
        val tempOut = File.createTempFile("aud_proc_", ".m4a", context.cacheDir)
        try {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Unit> { cont ->
                    val transformer = Transformer.Builder(context)
                        .setAudioMimeType(MimeTypes.AUDIO_AAC)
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
                    block(transformer, tempOut.absolutePath)
                }
            }
            withContext(Dispatchers.IO) {
                tempOut.inputStream().use { input ->
                    context.contentResolver.openOutputStream(outputUri)?.use { out ->
                        input.copyTo(out)
                    } ?: throw IllegalStateException("Cannot save output audio.")
                }
            }
        } finally {
            tempOut.delete()
        }
    }

    @OptIn(UnstableApi::class)
    suspend fun trimOrChangeSpeedAudio(
        context: Context,
        inputUri: Uri,
        startMs: Long,
        endMs: Long,
        speed: Float,
        outputUri: Uri
    ) {
        val itemBuilder = MediaItem.Builder().setUri(inputUri)
        if (endMs > startMs && startMs >= 0L) {
            itemBuilder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .setEndPositionMs(endMs)
                    .build()
            )
        }
        val editedBuilder = EditedMediaItem.Builder(itemBuilder.build()).setRemoveVideo(true)
        if (abs(speed - 1.0f) > 0.02f) {
            val sonic = SonicAudioProcessor().apply {
                setSpeed(speed.coerceIn(0.5f, 2.5f))
                setPitch(1.0f)
            }
            editedBuilder.setEffects(Effects(listOf(sonic), emptyList()))
        }
        val editedItem = editedBuilder.build()
        runTransformerToUri(context, outputUri) { transformer, path ->
            transformer.start(editedItem, path)
        }
    }

    @OptIn(UnstableApi::class)
    suspend fun mergeAudios(
        context: Context,
        inputUris: List<Uri>,
        outputUri: Uri
    ) {
        require(inputUris.size >= 2) { "Select at least 2 audio files to merge." }
        val items = inputUris.map { uri ->
            EditedMediaItem.Builder(MediaItem.fromUri(uri))
                .setRemoveVideo(true)
                .build()
        }
        val sequence = EditedMediaItemSequence(items)
        val composition = Composition.Builder(listOf(sequence)).build()
        runTransformerToUri(context, outputUri) { transformer, path ->
            transformer.start(composition, path)
        }
    }

    suspend fun convertAudioToWav(
        context: Context,
        inputUri: Uri,
        outputUri: Uri
    ) = withContext(Dispatchers.IO) {
        val tempFile = StorageUtils.copyUriToTempFile(context, inputUri, "wav_src_", ".tmp")
        val rawPcmFile = File.createTempFile("raw_pcm_", ".pcm", context.cacheDir)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(tempFile.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = fmt
                    break
                }
            }
            if (trackIndex < 0 || format == null) {
                throw IllegalStateException("No audio track found in selected file.")
            }
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }

            val info = MediaCodec.BufferInfo()
            var sawInputEos = false
            var sawOutputEos = false
            var totalPcmBytes = 0L

            FileOutputStream(rawPcmFile).use { pcmOut ->
                while (!sawOutputEos) {
                    if (!sawInputEos) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)!!
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEos = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            val chunk = ByteArray(info.size)
                            outBuf.position(info.offset)
                            outBuf.get(chunk)
                            pcmOut.write(chunk)
                            totalPcmBytes += info.size
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEos = true
                        }
                    } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val newFmt = codec.outputFormat
                        if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                }
            }

            // Write 44-byte RIFF/WAVE header + PCM data
            val byteRate = sampleRate * channels * 2
            val header = ByteArray(44)
            fun putIntLE(offset: Int, v: Int) {
                header[offset] = (v and 0xFF).toByte()
                header[offset + 1] = ((v shr 8) and 0xFF).toByte()
                header[offset + 2] = ((v shr 16) and 0xFF).toByte()
                header[offset + 3] = ((v shr 24) and 0xFF).toByte()
            }
            fun putShortLE(offset: Int, v: Int) {
                header[offset] = (v and 0xFF).toByte()
                header[offset + 1] = ((v shr 8) and 0xFF).toByte()
            }
            "RIFF".toByteArray().copyInto(header, 0)
            putIntLE(4, (36 + min(totalPcmBytes, Int.MAX_VALUE.toLong() - 44)).toInt())
            "WAVE".toByteArray().copyInto(header, 8)
            "fmt ".toByteArray().copyInto(header, 12)
            putIntLE(16, 16)
            putShortLE(20, 1) // PCM
            putShortLE(22, channels)
            putIntLE(24, sampleRate)
            putIntLE(28, byteRate)
            putShortLE(32, channels * 2)
            putShortLE(34, 16)
            "data".toByteArray().copyInto(header, 36)
            putIntLE(40, min(totalPcmBytes, Int.MAX_VALUE.toLong() - 44).toInt())

            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                out.write(header)
                rawPcmFile.inputStream().use { it.copyTo(out) }
            } ?: throw IllegalStateException("Cannot write WAV file.")
        } finally {
            runCatching { codec?.stop(); codec?.release() }
            runCatching { extractor.release() }
            tempFile.delete()
            rawPcmFile.delete()
        }
    }
}
