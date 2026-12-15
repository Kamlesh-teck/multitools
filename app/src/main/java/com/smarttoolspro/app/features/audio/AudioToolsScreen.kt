package com.smarttoolspro.app.features.audio

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import com.smarttoolspro.app.core.domain.ToolCategory
import com.smarttoolspro.app.core.domain.ToolItem
import com.smarttoolspro.app.core.storage.StorageUtils
import com.smarttoolspro.app.features.text.TextToSpeechScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

@Composable
fun AudioToolHost(
    tool: ToolItem,
    onRecordHistory: (String, String?) -> Unit
) {
    val audioSubTools = remember {
        listOf(
            ToolItem("aud_recorder", "Voice Recorder", "Record high-quality audio", ToolCategory.AUDIO, Icons.Rounded.Mic),
            ToolItem("aud_player", "Audio Player", "Media3 player with waveform", ToolCategory.AUDIO, Icons.Rounded.PlayCircle),
            ToolItem("aud_cutter", "Audio Cutter", "Cut segment from audio", ToolCategory.AUDIO, Icons.Rounded.ContentCut),
            ToolItem("aud_trimmer", "Audio Trimmer", "Trim start & end points", ToolCategory.AUDIO, Icons.Rounded.GraphicEq),
            ToolItem("aud_merger", "Audio Merger", "Join multiple audio tracks", ToolCategory.AUDIO, Icons.Rounded.LibraryMusic),
            ToolItem("aud_converter", "Converter", "Convert to M4A, WAV, OGG", ToolCategory.AUDIO, Icons.Rounded.SyncAlt),
            ToolItem("aud_compressor", "Compressor", "Reduce audio bitrate/size", ToolCategory.AUDIO, Icons.Rounded.Compress),
            ToolItem("aud_ringtone", "Ringtone Maker", "Trim & export ringtone", ToolCategory.AUDIO, Icons.Rounded.NotificationsActive),
            ToolItem("aud_tts", "Text to Speech", "Save spoken text to WAV", ToolCategory.AUDIO, Icons.Rounded.RecordVoiceOver),
            ToolItem("aud_speed", "Speed Changer", "Adjust playback tempo", ToolCategory.AUDIO, Icons.Rounded.Speed)
        )
    }

    var selectedId by remember(tool.id) {
        mutableStateOf(if (audioSubTools.any { it.id == tool.id }) tool.id else "aud_recorder")
    }
    val activeTool = audioSubTools.firstOrNull { it.id == selectedId } ?: audioSubTools.first()

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(audioSubTools, key = { it.id }) { subTool ->
                FilterChip(
                    selected = subTool.id == activeTool.id,
                    onClick = { selectedId = subTool.id },
                    label = { Text(subTool.title) },
                    leadingIcon = {
                        Icon(
                            imageVector = subTool.icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            }
        }
        HorizontalDivider()
        Box(modifier = Modifier.fillMaxSize()) {
            when (activeTool.id) {
                "aud_recorder" -> VoiceRecorderScreen(onRecordHistory)
                "aud_player" -> AudioPlayerScreen()
                "aud_tts" -> TextToSpeechScreen(onRecordHistory)
                "aud_merger" -> AudioMergerScreen(onRecordHistory)
                else -> AudioStudioScreen(activeTool, onRecordHistory)
            }
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

@Composable
private fun WaveformBarView(
    amplitudes: List<Float>,
    progressRatio: Float = 0f,
    modifier: Modifier = Modifier
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.outlineVariant
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
    ) {
        if (amplitudes.isEmpty()) return@Canvas
        val step = size.width / amplitudes.size
        val barWidth = (step * 0.6f).coerceAtLeast(3f)
        amplitudes.forEachIndexed { idx, amp ->
            val ratio = idx.toFloat() / amplitudes.size
            val barH = (amp.coerceIn(0.08f, 1f) * size.height)
            val x = idx * step + step / 2f
            val top = (size.height - barH) / 2f
            drawLine(
                color = if (ratio <= progressRatio) activeColor else inactiveColor,
                start = Offset(x, top),
                end = Offset(x, top + barH),
                strokeWidth = barWidth
            )
        }
    }
}

@Composable
private fun VoiceRecorderScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isRecording by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    val emptyPeaks: List<Float> = emptyList()
    var livePeaks by remember { mutableStateOf(emptyPeaks) }
    val initialFile: File? = null
    var recordedFile by remember { mutableStateOf(initialFile) }
    val initialMsg: String? = null
    var statusMsg by remember { mutableStateOf(initialMsg) }
    var errorMsg by remember { mutableStateOf(initialMsg) }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val recorderHolder = remember { arrayOfNulls<MediaRecorder>(1) }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorderHolder[0]?.stop() }
            runCatching { recorderHolder[0]?.release() }
        }
    }

    LaunchedEffect(isRecording) {
        while (isRecording) {
            delay(150L)
            elapsedMs += 150L
            val amp = runCatching { recorderHolder[0]?.maxAmplitude ?: 0 }.getOrDefault(0)
            val norm = (amp / 32768f).coerceIn(0.08f, 1f)
            livePeaks = (livePeaks + norm).takeLast(48)
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (!granted) errorMsg = "Microphone permission denied."
    }

    val saveRecording = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/mp4")
    ) { uri ->
        val src = recordedFile
        if (uri != null && src != null && src.exists()) {
            scope.launch {
                runCatching {
                    src.inputStream().use { input ->
                        context.contentResolver.openOutputStream(uri)?.use { out -> input.copyTo(out) }
                    }
                }.onSuccess {
                    statusMsg = "Recording saved."
                    onRecordHistory("Recorded voice memo (${formatMs(elapsedMs)})", uri.toString())
                }.onFailure { errorMsg = it.message }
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
        if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
        if (!statusMsg.isNullOrBlank()) Text(statusMsg!!, color = MaterialTheme.colorScheme.primary)

        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(formatMs(elapsedMs), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                WaveformBarView(amplitudes = livePeaks, progressRatio = 1f)
            }
        }

        if (!isRecording) {
            Button(
                onClick = {
                    if (!hasMicPermission) {
                        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        return@Button
                    }
                    runCatching {
                        val outFile = File.createTempFile("voice_rec_", ".m4a", context.cacheDir)
                        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            MediaRecorder(context)
                        } else {
                            @Suppress("DEPRECATION")
                            MediaRecorder()
                        }
                        mr.setAudioSource(MediaRecorder.AudioSource.MIC)
                        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                        mr.setAudioSamplingRate(44100)
                        mr.setAudioEncodingBitRate(128000)
                        mr.setOutputFile(outFile.absolutePath)
                        mr.prepare()
                        mr.start()
                        recorderHolder[0] = mr
                        recordedFile = outFile
                        elapsedMs = 0L
                        livePeaks = emptyList()
                        isRecording = true
                        errorMsg = null
                        statusMsg = null
                    }.onFailure { errorMsg = it.message ?: "Unable to start recording." }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Mic, null)
                Spacer(Modifier.width(8.dp))
                Text("Start Recording")
            }
        } else {
            Button(
                onClick = {
                    runCatching {
                        recorderHolder[0]?.stop()
                        recorderHolder[0]?.release()
                        recorderHolder[0] = null
                    }
                    isRecording = false
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Stop, null)
                Spacer(Modifier.width(8.dp))
                Text("Stop Recording")
            }
        }

        if (!isRecording && recordedFile != null && recordedFile!!.exists()) {
            Button(
                onClick = { saveRecording.launch("recording_${System.currentTimeMillis()}.m4a") },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save Recording (.m4a)") }
        }
    }
}

@Composable
private fun AudioPlayerScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialUri: Uri? = null
    var audioUri by remember { mutableStateOf(initialUri) }
    val emptyWave: List<Float> = emptyList()
    var waveform by remember { mutableStateOf(emptyWave) }
    var isPlaying by remember { mutableStateOf(false) }
    var posMs by remember { mutableLongStateOf(0L) }
    var durMs by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1.0f) }

    val player = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(Unit) {
        onDispose { player.release() }
    }

    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            posMs = player.currentPosition
            durMs = player.duration.coerceAtLeast(1L)
            isPlaying = player.isPlaying
            delay(200L)
        }
    }

    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            audioUri = uri
            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            player.play()
            isPlaying = true
            scope.launch { waveform = AudioEngine.extractWaveform(context, uri) }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(onClick = { pickAudio.launch("audio/*") }, modifier = Modifier.fillMaxWidth()) {
            Text(if (audioUri == null) "Select Audio File" else StorageUtils.getFileName(context, audioUri!!))
        }
        if (audioUri != null) {
            val ratio = if (durMs > 0L) (posMs.toFloat() / durMs).coerceIn(0f, 1f) else 0f
            WaveformBarView(amplitudes = waveform, progressRatio = ratio)
            Slider(
                value = ratio,
                onValueChange = { r ->
                    if (durMs > 0L) {
                        val target = (r * durMs).toLong()
                        player.seekTo(target)
                        posMs = target
                    }
                }
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatMs(posMs))
                Text(formatMs(durMs))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (player.isPlaying) { player.pause(); isPlaying = false }
                        else { player.play(); isPlaying = true }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isPlaying) "Pause" else "Play")
                }
                OutlinedButton(
                    onClick = {
                        speed = if (speed >= 2.0f) 0.75f else speed + 0.25f
                        player.setPlaybackSpeed(speed)
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Speed: ${speed}x") }
            }
        }
    }
}

@Composable
private fun AudioMergerScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val emptyUris: List<Uri> = emptyList()
    var files by remember { mutableStateOf(emptyUris) }
    var loading by remember { mutableStateOf(false) }
    val initialMsg: String? = null
    var statusMsg by remember { mutableStateOf(initialMsg) }
    var errorMsg by remember { mutableStateOf(initialMsg) }

    val pickAudios = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) {
        if (it.isNotEmpty()) files = files + it
    }
    val saveMerged = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")) { uri ->
        if (uri != null && files.size >= 2) {
            scope.launch {
                loading = true
                errorMsg = null
                statusMsg = null
                runCatching { AudioEngine.mergeAudios(context, files, uri) }
                    .onSuccess {
                        statusMsg = "Merged ${files.size} audio tracks."
                        onRecordHistory("Merged ${files.size} audio files", uri.toString())
                    }
                    .onFailure { errorMsg = it.message ?: "Audio merge failed." }
                loading = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
        if (!statusMsg.isNullOrBlank()) Text(statusMsg!!, color = MaterialTheme.colorScheme.primary)

        Button(onClick = { pickAudios.launch("audio/*") }, modifier = Modifier.fillMaxWidth()) {
            Text("Add Audio Files (${files.size})")
        }
        files.forEachIndexed { idx, uri ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${idx + 1}. ${StorageUtils.getFileName(context, uri)}", Modifier.weight(1f))
                    IconButton(onClick = { files = files.filterIndexed { i, _ -> i != idx } }) {
                        Icon(Icons.Rounded.Close, "Remove")
                    }
                }
            }
        }
        Button(
            onClick = { saveMerged.launch("merged_audio_${System.currentTimeMillis()}.m4a") },
            enabled = files.size >= 2 && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Merge & Save Audio (.m4a)") }
    }
}

@Composable
private fun AudioStudioScreen(
    tool: ToolItem,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialUri: Uri? = null
    var audioUri by remember { mutableStateOf(initialUri) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var trimRange by remember { mutableStateOf(0f..1f) }
    var speed by remember { mutableFloatStateOf(if (tool.id == "aud_speed") 1.25f else 1.0f) }
    var exportAsWav by remember { mutableStateOf(false) }
    val emptyWave: List<Float> = emptyList()
    var waveform by remember { mutableStateOf(emptyWave) }
    var loading by remember { mutableStateOf(false) }
    val initialMsg: String? = null
    var statusMsg by remember { mutableStateOf(initialMsg) }
    var errorMsg by remember { mutableStateOf(initialMsg) }

    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            audioUri = uri
            durationMs = AudioEngine.getDurationMs(context, uri).coerceAtLeast(1000L)
            trimRange = 0f..1f
            scope.launch { waveform = AudioEngine.extractWaveform(context, uri) }
        }
    }

    val saveAudio = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(if (exportAsWav) "audio/wav" else "audio/mp4")
    ) { outUri ->
        val src = audioUri
        if (outUri != null && src != null) {
            scope.launch {
                loading = true
                errorMsg = null
                statusMsg = null
                runCatching {
                    if (exportAsWav) {
                        AudioEngine.convertAudioToWav(context, src, outUri)
                    } else {
                        val start = (trimRange.start * durationMs).toLong()
                        val end = (trimRange.endInclusive * durationMs).toLong()
                        AudioEngine.trimOrChangeSpeedAudio(context, src, start, end, speed, outUri)
                    }
                }.onSuccess {
                    statusMsg = "Saved processed audio."
                    onRecordHistory("Processed audio (${tool.title})", outUri.toString())
                }.onFailure { errorMsg = it.message ?: "Audio processing failed." }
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

        Button(onClick = { pickAudio.launch("audio/*") }, modifier = Modifier.fillMaxWidth()) {
            Text(if (audioUri == null) "Select Audio File" else StorageUtils.getFileName(context, audioUri!!))
        }

        if (audioUri != null) {
            WaveformBarView(amplitudes = waveform, progressRatio = trimRange.endInclusive)
            val startMs = (trimRange.start * durationMs).toLong()
            val endMs = (trimRange.endInclusive * durationMs).toLong()
            Text("Trim Range: ${formatMs(startMs)} - ${formatMs(endMs)} (Total ${formatMs(durationMs)})")
            RangeSlider(
                value = trimRange,
                onValueChange = { if (it.endInclusive - it.start >= 0.03f) trimRange = it }
            )

            Text("Playback Tempo / Speed: ${String.format(Locale.US, "%.2fx", speed)}")
            Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.5f..2.0f)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !exportAsWav, onClick = { exportAsWav = false }, label = { Text("AAC (.m4a)") })
                FilterChip(selected = exportAsWav, onClick = { exportAsWav = true }, label = { Text("PCM (.wav)") })
            }

            Button(
                onClick = {
                    val ext = if (exportAsWav) "wav" else "m4a"
                    saveAudio.launch("audio_out_${System.currentTimeMillis()}.$ext")
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Process & Save Audio") }
        }
    }
}
