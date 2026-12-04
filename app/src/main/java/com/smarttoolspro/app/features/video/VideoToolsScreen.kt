package com.smarttoolspro.app.features.video

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.smarttoolspro.app.core.domain.ToolItem
import com.smarttoolspro.app.core.storage.StorageUtils
import com.smarttoolspro.app.features.image.ExportImageFormat
import com.smarttoolspro.app.features.image.ImageEngine
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun VideoToolHost(
    tool: ToolItem,
    onRecordHistory: (String, String?) -> Unit
) {
    when (tool.id) {
        "vid_player" -> VideoPlayerScreen()
        "vid_info" -> VideoInfoScreen()
        "vid_frame" -> VideoFrameExtractorScreen(onRecordHistory)
        else -> VideoStudioScreen(tool, onRecordHistory)
    }
}

private fun formatDuration(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%02d:%02d", total / 60L, total % 60L)
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPlayerScreen() {
    val context = LocalContext.current
    val initialUri: Uri? = null
    var videoUri by remember { mutableStateOf(initialUri) }
    var speed by remember { mutableFloatStateOf(1.0f) }
    var subtitlesEnabled by remember { mutableStateOf(true) }

    val player = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(Unit) {
        onDispose { player.release() }
    }

    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            videoUri = uri
            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            player.play()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(onClick = { pickVideo.launch("video/*") }, modifier = Modifier.fillMaxWidth()) {
            Text(if (videoUri == null) "Select Video File" else StorageUtils.getFileName(context, videoUri!!))
        }
        if (videoUri != null) {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        this.player = player
                        useController = true
                    }
                }
            )
            Text("Playback Speed:", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { s ->
                    FilterChip(
                        selected = speed == s,
                        onClick = { speed = s; player.setPlaybackSpeed(s) },
                        label = { Text("${s}x") }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = subtitlesEnabled,
                    onClick = {
                        subtitlesEnabled = !subtitlesEnabled
                        player.trackSelectionParameters = player.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesEnabled)
                            .build()
                    },
                    label = { Text(if (subtitlesEnabled) "Subtitles: ON" else "Subtitles: OFF") }
                )
                FilterChip(
                    selected = false,
                    onClick = {
                        val audioGroups = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                        if (audioGroups.size > 1) {
                            val nextIdx = (audioGroups.indexOfFirst { it.isSelected } + 1) % audioGroups.size
                            player.trackSelectionParameters = player.trackSelectionParameters
                                .buildUpon()
                                .setOverrideForType(TrackSelectionOverride(audioGroups[nextIdx].mediaTrackGroup, 0))
                                .build()
                        }
                    },
                    label = { Text("Switch Audio Track") }
                )
            }
        }
    }
}

@Composable
private fun VideoInfoScreen() {
    val context = LocalContext.current
    val initialMeta: VideoMetadataInfo? = null
    var meta by remember { mutableStateOf(initialMeta) }
    val initialErr: String? = null
    var errorMsg by remember { mutableStateOf(initialErr) }

    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching { VideoEngine.inspectVideo(context, uri) }
                .onSuccess { meta = it; errorMsg = null }
                .onFailure { errorMsg = it.message }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
        Button(onClick = { pickVideo.launch("video/*") }, modifier = Modifier.fillMaxWidth()) {
            Text("Select Video to Inspect")
        }
        val m = meta
        if (m != null) {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("File: ${m.fileName}", fontWeight = FontWeight.Bold)
                    Text("Size: ${m.fileSize}")
                    Text("Resolution: ${m.width} x ${m.height} px")
                    Text("Duration: ${formatDuration(m.durationMs)}")
                    Text("Bitrate: ${m.bitrateBps / 1000L} kbps")
                    Text("Format / MIME: ${m.mimeType}")
                    Text("Rotation: ${m.rotation} deg")
                }
            }
        }
    }
}

@Composable
private fun VideoFrameExtractorScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialUri: Uri? = null
    var videoUri by remember { mutableStateOf(initialUri) }
    var durationMs by remember { mutableStateOf(1000L) }
    var positionRatio by remember { mutableFloatStateOf(0f) }
    val initialBmp: Bitmap? = null
    var frameBmp by remember { mutableStateOf(initialBmp) }
    var loading by remember { mutableStateOf(false) }
    val initialMsg: String? = null
    var statusMsg by remember { mutableStateOf(initialMsg) }

    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            videoUri = uri
            val info = VideoEngine.inspectVideo(context, uri)
            durationMs = info.durationMs.coerceAtLeast(1000L)
            scope.launch {
                loading = true
                runCatching { VideoEngine.extractFrameAtMs(context, uri, 0L) }
                    .onSuccess { frameBmp?.recycle(); frameBmp = it }
                loading = false
            }
        }
    }

    val savePng = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { outUri ->
        val bmp = frameBmp
        if (outUri != null && bmp != null) {
            scope.launch {
                ImageEngine.saveBitmapToUri(context, bmp, outUri, ExportImageFormat.PNG, 100)
                statusMsg = "Frame saved as PNG."
                onRecordHistory("Extracted video frame", outUri.toString())
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!statusMsg.isNullOrBlank()) Text(statusMsg!!, color = MaterialTheme.colorScheme.primary)
        Button(onClick = { pickVideo.launch("video/*") }, modifier = Modifier.fillMaxWidth()) {
            Text(if (videoUri == null) "Select Video" else StorageUtils.getFileName(context, videoUri!!))
        }
        if (videoUri != null) {
            val targetMs = (positionRatio * durationMs).toLong()
            Text("Timestamp: ${formatDuration(targetMs)} / ${formatDuration(durationMs)}")
            Slider(value = positionRatio, onValueChange = { positionRatio = it })
            Button(
                onClick = {
                    val v = videoUri ?: return@Button
                    scope.launch {
                        loading = true
                        runCatching { VideoEngine.extractFrameAtMs(context, v, targetMs) }
                            .onSuccess { frameBmp?.recycle(); frameBmp = it }
                        loading = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Grab Frame at Timestamp") }
        }
        val bmp = frameBmp
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Extracted Frame",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp),
                contentScale = ContentScale.Fit
            )
            Button(
                onClick = { savePng.launch("frame_${System.currentTimeMillis()}.png") },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save Frame as PNG") }
        }
    }
}

@Composable
private fun VideoStudioScreen(
    tool: ToolItem,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialUri: Uri? = null
    var videoUri by remember { mutableStateOf(initialUri) }
    var durationMs by remember { mutableStateOf(1000L) }
    var trimRange by remember { mutableStateOf(0f..1f) }
    var targetHeight by remember { mutableIntStateOf(720) }
    var bitrateMbps by remember { mutableFloatStateOf(2.0f) }
    var gifFps by remember { mutableIntStateOf(6) }
    var loading by remember { mutableStateOf(false) }
    val initialMsg: String? = null
    var statusMsg by remember { mutableStateOf(initialMsg) }
    var errorMsg by remember { mutableStateOf(initialMsg) }

    val isAudioExtract = tool.id == "vid_to_mp3" || tool.id == "vid_audio_extract"
    val isGif = tool.id == "vid_to_gif"
    val mime = when {
        isAudioExtract -> "audio/mp4"
        isGif -> "image/gif"
        else -> "video/mp4"
    }

    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            videoUri = uri
            val info = VideoEngine.inspectVideo(context, uri)
            durationMs = info.durationMs.coerceAtLeast(1000L)
            trimRange = 0f..1f
        }
    }

    val saveOutput = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { outUri ->
        val src = videoUri
        if (outUri != null && src != null) {
            scope.launch {
                loading = true
                errorMsg = null
                statusMsg = null
                val start = (trimRange.start * durationMs).toLong()
                val end = (trimRange.endInclusive * durationMs).toLong()
                runCatching {
                    when {
                        isGif -> {
                            val frames = VideoEngine.videoToAnimatedGif(context, src, start, end, gifFps, outUri)
                            "Created animated GIF ($frames frames)."
                        }
                        isAudioExtract -> {
                            VideoEngine.transformVideo(context, src, outUri, start, end, audioOnly = true)
                            "Extracted audio track (.m4a)."
                        }
                        tool.id == "vid_resolution" -> {
                            VideoEngine.transformVideo(context, src, outUri, start, end, targetHeight = targetHeight)
                            "Converted video to ${targetHeight}p."
                        }
                        tool.id == "vid_compressor" -> {
                            val bps = (bitrateMbps * 1_000_000).toInt()
                            VideoEngine.transformVideo(context, src, outUri, start, end, targetBitrate = bps)
                            "Compressed video at ${bitrateMbps} Mbps."
                        }
                        else -> {
                            VideoEngine.transformVideo(context, src, outUri, start, end)
                            "Saved trimmed video clip."
                        }
                    }
                }.onSuccess { msg ->
                    statusMsg = msg
                    onRecordHistory("${tool.title}: $msg", outUri.toString())
                }.onFailure { errorMsg = it.message ?: "Video processing failed." }
                loading = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
        if (!statusMsg.isNullOrBlank()) Text(statusMsg!!, color = MaterialTheme.colorScheme.primary)

        Button(onClick = { pickVideo.launch("video/*") }, modifier = Modifier.fillMaxWidth()) {
            Text(if (videoUri == null) "Select Video File" else StorageUtils.getFileName(context, videoUri!!))
        }

        if (videoUri != null) {
            val startMs = (trimRange.start * durationMs).toLong()
            val endMs = (trimRange.endInclusive * durationMs).toLong()
            Text("Clip Range: ${formatDuration(startMs)} - ${formatDuration(endMs)}")
            RangeSlider(
                value = trimRange,
                onValueChange = { if (it.endInclusive - it.start >= 0.03f) trimRange = it }
            )

            if (tool.id == "vid_resolution") {
                Text("Target Resolution:")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(1080, 720, 480, 360)) { h ->
                        FilterChip(
                            selected = targetHeight == h,
                            onClick = { targetHeight = h },
                            label = { Text("${h}p") }
                        )
                    }
                }
            }

            if (tool.id == "vid_compressor") {
                Text("Target Video Bitrate: ${String.format(Locale.US, "%.1f", bitrateMbps)} Mbps")
                Slider(value = bitrateMbps, onValueChange = { bitrateMbps = it }, valueRange = 0.5f..8.0f)
            }

            if (isGif) {
                Text("GIF Frame Rate: $gifFps FPS (max 10s clip)")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(4, 6, 10).forEach { f ->
                        FilterChip(selected = gifFps == f, onClick = { gifFps = f }, label = { Text("$f FPS") })
                    }
                }
            }

            Button(
                onClick = {
                    val ext = when {
                        isAudioExtract -> "m4a"
                        isGif -> "gif"
                        else -> "mp4"
                    }
                    saveOutput.launch("video_out_${System.currentTimeMillis()}.$ext")
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Process & Save") }
        }
    }
}
