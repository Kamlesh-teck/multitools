package com.smarttoolspro.app.features.text

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.Html
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.smarttoolspro.app.SmartToolsApp
import com.smarttoolspro.app.core.data.NoteEntity
import com.smarttoolspro.app.core.domain.ToolCategory
import com.smarttoolspro.app.core.domain.ToolItem
import com.smarttoolspro.app.features.pdf.PdfEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TextToolHost(
    tool: ToolItem,
    autoSaveEnabled: Boolean,
    onRecordHistory: (String, String?) -> Unit
) {
    val textSubTools = remember {
        listOf(
            ToolItem("txt_editor", "Text Editor", "Edit & save TXT files", ToolCategory.TEXT, Icons.Rounded.EditNote),
            ToolItem("txt_rich", "Rich Text", "Formatted document editor", ToolCategory.TEXT, Icons.Rounded.FormatBold),
            ToolItem("txt_code", "Code Editor", "Syntax-highlighted code", ToolCategory.TEXT, Icons.Rounded.Code),
            ToolItem("txt_html", "HTML Editor", "Edit HTML with highlighting", ToolCategory.TEXT, Icons.Rounded.Html),
            ToolItem("txt_json", "JSON Formatter", "Validate & pretty-print JSON", ToolCategory.TEXT, Icons.Rounded.DataObject),
            ToolItem("txt_xml", "XML Formatter", "Format & validate XML", ToolCategory.TEXT, Icons.Rounded.IntegrationInstructions),
            ToolItem("txt_markdown", "Markdown", "Write & preview Markdown", ToolCategory.TEXT, Icons.Rounded.Article),
            ToolItem("txt_word_count", "Word Count", "Count words & reading time", ToolCategory.TEXT, Icons.Rounded.FormatListNumbered),
            ToolItem("txt_char_count", "Char Count", "Count chars, lines & bytes", ToolCategory.TEXT, Icons.Rounded.Abc),
            ToolItem("txt_case", "Case Convert", "UPPER, lower, Title, camelCase", ToolCategory.TEXT, Icons.Rounded.TextFormat),
            ToolItem("txt_find_replace", "Find & Replace", "Batch text & regex replace", ToolCategory.TEXT, Icons.Rounded.FindReplace),
            ToolItem("txt_compare", "Text Compare", "Line-by-line diff viewer", ToolCategory.TEXT, Icons.Rounded.CompareArrows),
            ToolItem("txt_to_pdf", "Text to PDF", "Export document as PDF", ToolCategory.TEXT, Icons.Rounded.PictureAsPdf),
            ToolItem("txt_tts", "Text to Speech", "Read text aloud offline", ToolCategory.TEXT, Icons.Rounded.RecordVoiceOver),
            ToolItem("txt_stt", "Speech to Text", "Dictate voice into text", ToolCategory.TEXT, Icons.Rounded.Mic),
            ToolItem("txt_notes", "Notes", "Auto-saved local notes", ToolCategory.TEXT, Icons.Rounded.NoteAlt)
        )
    }

    var selectedId by remember(tool.id) {
        mutableStateOf(if (textSubTools.any { it.id == tool.id }) tool.id else "txt_editor")
    }
    val activeTool = textSubTools.firstOrNull { it.id == selectedId } ?: textSubTools.first()

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(textSubTools, key = { it.id }) { subTool ->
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
                "txt_notes" -> NotesNotepadScreen(autoSaveEnabled, onRecordHistory)
                "txt_compare" -> TextCompareScreen()
                "txt_tts" -> TextToSpeechScreen(onRecordHistory)
                "txt_stt" -> SpeechToTextScreen(onRecordHistory)
                else -> UnifiedTextStudioScreen(activeTool, onRecordHistory)
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String, label: String = "SmartTools") {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
private fun UnifiedTextStudioScreen(
    tool: ToolItem,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var content by remember {
        mutableStateOf(
            when (tool.id) {
                "txt_json" -> "{\n  \"app\": \"Smart Tools Pro\",\n  \"tools\": 90,\n  \"offline\": true\n}"
                "txt_xml" -> "<app><name>Smart Tools Pro</name><version>1.0</version></app>"
                "txt_html" -> "<h1>Smart Tools Pro</h1>\n<p>Edit <b>HTML</b> and tap Preview.</p>"
                "txt_markdown" -> "# Smart Tools Pro\n\n- **Bold** item\n- *Italic* item"
                "txt_code" -> "fun greet(name: String): String {\n    // Returns greeting\n    return \"Hello, \$name!\"\n}"
                else -> ""
            }
        )
    }
    var showPreview by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var useRegex by remember { mutableStateOf(false) }
    var caseSensitive by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val stats = remember(content) { TextEngine.computeStats(content) }

    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            }.onSuccess {
                content = it
                errorMsg = null
                statusMsg = "File loaded."
            }.onFailure { errorMsg = it.message }
        }
    }

    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(content) }
                }.onSuccess {
                    statusMsg = "Saved text file."
                    onRecordHistory("Saved file (${tool.title})", uri.toString())
                }.onFailure { errorMsg = it.message }
            }
        }
    }

    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    PdfEngine.textToPdf(context, content, uri)
                }.onSuccess {
                    statusMsg = "Exported text to PDF."
                    onRecordHistory("Exported text to PDF", uri.toString())
                }.onFailure { errorMsg = it.message }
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
        if (!errorMsg.isNullOrBlank()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text(errorMsg!!, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
            }
        }
        if (!statusMsg.isNullOrBlank()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Text(statusMsg!!, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(12.dp))
            }
        }

        // Top File & Clipboard Action Row
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { openFile.launch(arrayOf("text/*", "application/json", "application/xml")) },
                modifier = Modifier.weight(1f)
            ) { Text("Import") }
            OutlinedButton(
                onClick = {
                    val ext = when (tool.id) {
                        "txt_json" -> "json"
                        "txt_xml" -> "xml"
                        "txt_html" -> "html"
                        "txt_markdown" -> "md"
                        "txt_code" -> "kt"
                        else -> "txt"
                    }
                    saveFile.launch("doc_${System.currentTimeMillis()}.$ext")
                },
                modifier = Modifier.weight(1f)
            ) { Text("Save") }
            OutlinedButton(
                onClick = {
                    copyToClipboard(context, content)
                    statusMsg = "Copied to clipboard."
                },
                modifier = Modifier.weight(1f)
            ) { Text("Copy") }
        }

        // Tool-specific controls
        when (tool.id) {
            "txt_json" -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            runCatching { TextEngine.formatJson(content, 2) }
                                .onSuccess { content = it; errorMsg = null; statusMsg = "Valid JSON formatted." }
                                .onFailure { errorMsg = "Invalid JSON: ${it.message}" }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Format / Validate") }
                    OutlinedButton(
                        onClick = {
                            runCatching { TextEngine.minifyJson(content) }
                                .onSuccess { content = it; errorMsg = null; statusMsg = "JSON minified." }
                                .onFailure { errorMsg = "Invalid JSON: ${it.message}" }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Minify") }
                }
            }

            "txt_xml" -> {
                Button(
                    onClick = {
                        runCatching { TextEngine.formatXml(content, 2) }
                            .onSuccess { content = it; errorMsg = null; statusMsg = "Valid XML formatted." }
                            .onFailure { errorMsg = "Invalid XML: ${it.message}" }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Format & Validate XML") }
            }

            "txt_case" -> {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TextCaseMode.entries) { mode ->
                        FilterChip(
                            selected = false,
                            onClick = { content = TextEngine.convertCase(content, mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }

            "txt_find_replace" -> {
                OutlinedTextField(
                    value = findQuery,
                    onValueChange = { findQuery = it },
                    label = { Text("Find") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = replaceQuery,
                    onValueChange = { replaceQuery = it },
                    label = { Text("Replace with") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = caseSensitive, onCheckedChange = { caseSensitive = it })
                        Text("Match Case")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = useRegex, onCheckedChange = { useRegex = it })
                        Text("Regex")
                    }
                }
                Button(
                    onClick = {
                        if (findQuery.isEmpty()) return@Button
                        runCatching {
                            if (useRegex) {
                                val opts = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
                                val regex = Regex(findQuery, opts)
                                val count = regex.findAll(content).count()
                                content = regex.replace(content, replaceQuery)
                                statusMsg = "Replaced $count match(es)."
                            } else {
                                content = content.replace(findQuery, replaceQuery, ignoreCase = !caseSensitive)
                                statusMsg = "Replace completed."
                            }
                            errorMsg = null
                        }.onFailure { errorMsg = "Invalid pattern: ${it.message}" }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Replace All") }
            }

            "txt_rich", "txt_markdown" -> {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        AssistChip(onClick = { content += if (tool.id == "txt_rich") "<b>bold</b>" else "**bold**" }, label = { Text("Bold") })
                    }
                    item {
                        AssistChip(onClick = { content += if (tool.id == "txt_rich") "<i>italic</i>" else "*italic*" }, label = { Text("Italic") })
                    }
                    item {
                        AssistChip(onClick = { content += if (tool.id == "txt_rich") "<h2>Heading</h2>" else "\n## Heading\n" }, label = { Text("H2") })
                    }
                    item {
                        AssistChip(onClick = { content += if (tool.id == "txt_rich") "<ul><li>Item</li></ul>" else "\n- List item" }, label = { Text("Bullet") })
                    }
                }
            }
        }

        // Toggle Preview for Code, HTML, Rich Text, Markdown
        if (tool.id in setOf("txt_code", "txt_html", "txt_rich", "txt_markdown")) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !showPreview, onClick = { showPreview = false }, label = { Text("Edit") })
                FilterChip(
                    selected = showPreview,
                    onClick = { showPreview = true },
                    label = { Text(if (tool.id == "txt_code") "Syntax Highlight View" else "Rendered Preview") }
                )
            }
        }

        if (showPreview) {
            OutlinedCard(Modifier.fillMaxWidth()) {
                when (tool.id) {
                    "txt_code" -> {
                        Text(
                            text = TextEngine.highlightCode(content, isHtmlOrXml = false),
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                    "txt_html", "txt_rich" -> {
                        val spanned = remember(content) {
                            Html.fromHtml(content, Html.FROM_HTML_MODE_COMPACT).toString()
                        }
                        Text(text = spanned, modifier = Modifier.padding(14.dp))
                    }
                    "txt_markdown" -> {
                        val rendered = remember(content) {
                            val html = content
                                .replace(Regex("^### (.*)$", RegexOption.MULTILINE), "<h3>$1</h3>")
                                .replace(Regex("^## (.*)$", RegexOption.MULTILINE), "<h2>$1</h2>")
                                .replace(Regex("^# (.*)$", RegexOption.MULTILINE), "<h1>$1</h1>")
                                .replace(Regex("\\*\\*(.+?)\\*\\*"), "<b>$1</b>")
                                .replace(Regex("\\*(.+?)\\*"), "<i>$1</i>")
                                .replace("\n", "<br/>")
                            Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT).toString()
                        }
                        Text(text = rendered, modifier = Modifier.padding(14.dp))
                    }
                }
            }
        } else {
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                label = { Text("Editor") },
                textStyle = LocalTextStyle.current.copy(
                    fontFamily = if (tool.id in setOf("txt_code", "txt_json", "txt_xml", "txt_html")) FontFamily.Monospace else FontFamily.Default
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 220.dp)
            )
        }

        // Live Word & Character Counter Card
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Words: ${stats.words} • Characters: ${stats.characters} (${stats.charactersNoSpaces} no spaces)",
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Lines: ${stats.lines} • Paragraphs: ${stats.paragraphs} • UTF-8: ${stats.bytesUtf8} B • Read time: ~${stats.readingTimeMinutes} min",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (tool.id == "txt_to_pdf" || tool.id == "txt_editor") {
            Button(
                onClick = { savePdf.launch("text_doc_${System.currentTimeMillis()}.pdf") },
                enabled = content.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.PictureAsPdf, null)
                Spacer(Modifier.width(8.dp))
                Text("Export as PDF")
            }
        }
    }
}

// 12. TEXT COMPARE
@Composable
private fun TextCompareScreen() {
    var originalText by remember { mutableStateOf("Line 1: Welcome\nLine 2: Old value\nLine 3: Same") }
    var modifiedText by remember { mutableStateOf("Line 1: Welcome\nLine 2: Updated value\nLine 3: Same\nLine 4: New line") }
    val diffs = remember(originalText, modifiedText) {
        TextEngine.computeLineDiff(originalText, modifiedText)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = originalText,
            onValueChange = { originalText = it },
            label = { Text("Original Text") },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp)
        )
        OutlinedTextField(
            value = modifiedText,
            onValueChange = { modifiedText = it },
            label = { Text("Modified Text") },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp)
        )
        Text("Line-by-Line Comparison:", fontWeight = FontWeight.Bold)
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                diffs.forEach { d ->
                    val bg = when (d.type) {
                        DiffLineType.ADDED -> Color(0x262E7D32)
                        DiffLineType.REMOVED -> Color(0x26C62828)
                        DiffLineType.UNCHANGED -> Color.Transparent
                    }
                    Text(
                        text = "${d.lineNumber.padStart(2, ' ')} | ${d.text}",
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bg, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

// 14. TEXT TO SPEECH (PLAYBACK + EXPORT TO WAV)
@Composable
fun TextToSpeechScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("Welcome to Smart Tools Pro. Offline text to speech is ready.") }
    var rate by remember { mutableFloatStateOf(1.0f) }
    var pitch by remember { mutableFloatStateOf(1.0f) }
    var ttsReady by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val ttsHolder = remember { arrayOfNulls<TextToSpeech>(1) }
    DisposableEffect(Unit) {
        val engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsHolder[0]?.language = Locale.getDefault()
                ttsReady = true
            } else {
                errorMsg = "Text-to-Speech engine unavailable on this device."
            }
        }
        ttsHolder[0] = engine
        onDispose {
            engine.stop()
            engine.shutdown()
        }
    }

    val saveWav = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri ->
        val tts = ttsHolder[0]
        if (uri != null && tts != null && ttsReady) {
            scope.launch {
                val tempWav = File.createTempFile("tts_out_", ".wav", context.cacheDir)
                val utteranceId = "tts_${System.currentTimeMillis()}"
                tts.setSpeechRate(rate)
                tts.setPitch(pitch)
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        runCatching {
                            tempWav.inputStream().use { input ->
                                context.contentResolver.openOutputStream(uri)?.use { out ->
                                    input.copyTo(out)
                                }
                            }
                            tempWav.delete()
                        }.onSuccess {
                            statusMsg = "Saved spoken audio to WAV file."
                            onRecordHistory("Exported TTS to WAV", uri.toString())
                        }.onFailure { errorMsg = it.message }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        errorMsg = "Failed to synthesize WAV audio."
                    }
                })
                tts.synthesizeToFile(text, Bundle(), tempWav, utteranceId)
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
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Text to Speak") },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp)
        )
        Text("Speech Speed: ${String.format(Locale.US, "%.2fx", rate)}")
        Slider(value = rate, onValueChange = { rate = it }, valueRange = 0.5f..2.0f)
        Text("Pitch: ${String.format(Locale.US, "%.2fx", pitch)}")
        Slider(value = pitch, onValueChange = { pitch = it }, valueRange = 0.5f..1.8f)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    ttsHolder[0]?.apply {
                        setSpeechRate(rate)
                        setPitch(pitch)
                        speak(text, TextToSpeech.QUEUE_FLUSH, null, "play_now")
                    }
                },
                enabled = ttsReady && text.isNotBlank(),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.PlayArrow, null)
                Spacer(Modifier.width(6.dp))
                Text("Speak")
            }
            OutlinedButton(
                onClick = { ttsHolder[0]?.stop() },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Stop, null)
                Spacer(Modifier.width(6.dp))
                Text("Stop")
            }
        }
        OutlinedButton(
            onClick = { saveWav.launch("speech_${System.currentTimeMillis()}.wav") },
            enabled = ttsReady && text.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Save, null)
            Spacer(Modifier.width(8.dp))
            Text("Save Speech as WAV Audio")
        }
    }
}

// 15. SPEECH TO TEXT
@Composable
private fun SpeechToTextScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    var transcript by remember { mutableStateOf("") }
    var isListening by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val recognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else null
    }

    DisposableEffect(Unit) {
        onDispose { recognizer?.destroy() }
    }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMicPermission = granted
        if (!granted) errorMsg = "Microphone permission denied."
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (recognizer == null) {
            Text(
                "No Speech Recognition service is installed on this device.",
                color = MaterialTheme.colorScheme.error
            )
        }
        if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
        if (!statusMsg.isNullOrBlank()) Text(statusMsg!!, color = MaterialTheme.colorScheme.primary)

        Button(
            onClick = {
                if (!hasMicPermission) {
                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    return@Button
                }
                val sr = recognizer ?: return@Button
                if (isListening) {
                    sr.stopListening()
                    isListening = false
                } else {
                    errorMsg = null
                    sr.setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) { isListening = true; statusMsg = "Listening..." }
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() { isListening = false; statusMsg = null }
                        override fun onError(error: Int) {
                            isListening = false
                            statusMsg = null
                            errorMsg = "Speech recognition error code: $error"
                        }
                        override fun onResults(results: Bundle?) {
                            isListening = false
                            statusMsg = null
                            val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                            if (!spoken.isNullOrBlank()) {
                                transcript = if (transcript.isBlank()) spoken else "$transcript $spoken"
                                onRecordHistory("Dictated speech to text", null)
                            }
                        }
                        override fun onPartialResults(partialResults: Bundle?) {}
                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                    }
                    sr.startListening(intent)
                }
            },
            enabled = recognizer != null,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Mic, null)
            Spacer(Modifier.width(8.dp))
            Text(if (isListening) "Stop Listening" else "Start Voice Dictation")
        }

        OutlinedTextField(
            value = transcript,
            onValueChange = { transcript = it },
            label = { Text("Transcribed Text") },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 200.dp)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    copyToClipboard(context, transcript)
                    statusMsg = "Copied transcript."
                },
                enabled = transcript.isNotBlank(),
                modifier = Modifier.weight(1f)
            ) { Text("Copy Text") }
            OutlinedButton(
                onClick = { transcript = "" },
                modifier = Modifier.weight(1f)
            ) { Text("Clear") }
        }
    }
}

// 16. NOTES & NOTEPAD (ROOM DATABASE WITH AUTO-SAVE)
@Composable
private fun NotesNotepadScreen(
    autoSaveEnabled: Boolean,
    onRecordHistory: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val noteDao = remember { (context.applicationContext as SmartToolsApp).database.noteDao() }
    val emptyNoteList: List<NoteEntity> = emptyList()
    val notesState = noteDao.observeNotes().collectAsState(initial = emptyNoteList)
    val notes: List<NoteEntity> = notesState.value
    val scope = rememberCoroutineScope()

    val noNote: NoteEntity? = null
    val noStatus: String? = null
    var editingNote by remember { mutableStateOf(noNote) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var saveStatus by remember { mutableStateOf(noStatus) }

    val dateFormatter = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

    LaunchedEffect(title, body, editingNote?.id, autoSaveEnabled) {
        val current = editingNote ?: return@LaunchedEffect
        if (!autoSaveEnabled) return@LaunchedEffect
        if (title == current.title && body == current.content) return@LaunchedEffect
        delay(900L)
        val updated = current.copy(
            title = title.ifBlank { "Untitled Note" },
            content = body,
            updatedAt = System.currentTimeMillis()
        )
        noteDao.upsert(updated)
        editingNote = updated
        saveStatus = "Auto-saved"
    }

    if (editingNote != null) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { editingNote = null; saveStatus = null }) {
                    Text("All Notes")
                }
                Spacer(Modifier.weight(1f))
                if (saveStatus != null) {
                    Text(saveStatus!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Button(onClick = {
                    scope.launch {
                        val current = editingNote ?: return@launch
                        val updated = current.copy(
                            title = title.ifBlank { "Untitled Note" },
                            content = body,
                            updatedAt = System.currentTimeMillis()
                        )
                        noteDao.upsert(updated)
                        editingNote = updated
                        saveStatus = "Saved"
                        onRecordHistory("Saved note: ${updated.title}", null)
                    }
                }) { Text("Save") }
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Note Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                label = { Text("Write your note...") },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 280.dp)
            )
        }
    } else {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    scope.launch {
                        val newNote = NoteEntity(title = "New Note", content = "")
                        val newId = noteDao.upsert(newNote)
                        val created = newNote.copy(id = newId)
                        editingNote = created
                        title = created.title
                        body = created.content
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("Create New Note")
            }

            if (notes.isEmpty()) {
                Text("No saved notes yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                notes.forEach { note: NoteEntity ->
                    OutlinedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                editingNote = note
                                title = note.title
                                body = note.content
                                saveStatus = null
                            }
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(note.title, fontWeight = FontWeight.Bold)
                                Text(
                                    note.content.take(80).ifBlank { "(Empty note)" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    dateFormatter.format(Date(note.updatedAt)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { scope.launch { noteDao.delete(note) } }) {
                                Icon(Icons.Rounded.Delete, "Delete Note")
                            }
                        }
                    }
                }
            }
        }
    }
}
