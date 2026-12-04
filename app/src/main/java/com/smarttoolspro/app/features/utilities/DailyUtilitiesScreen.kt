package com.smarttoolspro.app.features.utilities

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.smarttoolspro.app.core.domain.ToolItem
import com.smarttoolspro.app.features.image.ImageEngine.awaitTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

@Composable
fun UtilitiesToolHost(
    tool: ToolItem,
    onRecordHistory: (String, String?) -> Unit
) {
    when (tool.id) {
        "util_basic_calc" -> BasicCalculatorScreen(onRecordHistory)
        "util_sci_calc" -> ScientificCalculatorScreen(onRecordHistory)
        "util_age_calc" -> AgeCalculatorScreen(onRecordHistory)
        "util_percent_calc" -> PercentageCalculatorScreen()
        "util_date_diff" -> DateDifferenceScreen()
        "util_dictionary" -> DictionaryScreen(onRecordHistory)
        "util_translator" -> TranslatorScreen(onRecordHistory)
        "util_todo" -> TodoListScreen(onRecordHistory)
        "util_password" -> PasswordGeneratorScreen(onRecordHistory)
    }
}

internal fun copyToClip(context: Context, label: String, text: String) {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cb.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
private fun DictionaryScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val noText: String? = null
    var query by remember { mutableStateOf("") }
    var resultText by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf(noText) }

    suspend fun lookupWord(word: String): String = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(word.trim(), "UTF-8")
        val url = URL("https://api.dictionaryapi.dev/api/v2/entries/en/$encoded")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            requestMethod = "GET"
        }
        val code = conn.responseCode
        if (code == 404) throw IllegalArgumentException("No dictionary entry found for '$word'.")
        if (code !in 200..299) throw IllegalStateException("Dictionary server error ($code).")

        val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
        val rootArr = JSONArray(jsonStr)
        val entry = rootArr.getJSONObject(0)
        val sb = StringBuilder()
        sb.appendLine("Word: ${entry.optString("word", word)}")
        val phonetic = entry.optString("phonetic", "")
        if (phonetic.isNotBlank()) sb.appendLine("Phonetic: $phonetic")

        val meanings = entry.optJSONArray("meanings")
        if (meanings != null) {
            for (i in 0 until meanings.length()) {
                val m = meanings.getJSONObject(i)
                val pos = m.optString("partOfSpeech", "")
                sb.appendLine("\n[$pos]")
                val defs = m.optJSONArray("definitions")
                if (defs != null) {
                    for (j in 0 until minOf(3, defs.length())) {
                        val d = defs.getJSONObject(j)
                        sb.appendLine("${j + 1}. ${d.optString("definition")}")
                        val ex = d.optString("example", "")
                        if (ex.isNotBlank()) sb.appendLine("   Example: \"$ex\"")
                    }
                }
            }
        }
        sb.toString().trim()
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(
            "English Dictionary (Requires internet connection for definitions)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Enter English word") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                val w = query.trim()
                if (w.isEmpty()) return@Button
                scope.launch {
                    loading = true
                    errorMsg = null
                    runCatching { lookupWord(w) }
                        .onSuccess {
                            resultText = it
                            onRecordHistory("Looked up word: $w", null)
                        }
                        .onFailure {
                            errorMsg = it.message ?: "Unable to fetch definition. Check internet connection."
                        }
                    loading = false
                }
            },
            enabled = query.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Search Meaning") }

        if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
        if (resultText.isNotBlank()) {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(resultText)
                    OutlinedButton(onClick = { copyToClip(context, "Definition", resultText) }) {
                        Text("Copy Definition")
                    }
                }
            }
        }
    }
}

@Composable
private fun TranslatorScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val noText: String? = null

    val languages = remember {
        listOf(
            "English" to TranslateLanguage.ENGLISH,
            "Hindi" to TranslateLanguage.HINDI,
            "Gujarati" to TranslateLanguage.GUJARATI,
            "Marathi" to TranslateLanguage.MARATHI,
            "Tamil" to TranslateLanguage.TAMIL,
            "Telugu" to TranslateLanguage.TELUGU,
            "Bengali" to TranslateLanguage.BENGALI,
            "Spanish" to TranslateLanguage.SPANISH,
            "French" to TranslateLanguage.FRENCH,
            "German" to TranslateLanguage.GERMAN,
            "Arabic" to TranslateLanguage.ARABIC
        )
    }

    var sourceLang by remember { mutableStateOf(languages[0]) }
    var targetLang by remember { mutableStateOf(languages[1]) }
    var inputText by remember { mutableStateOf("") }
    var translatedText by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf(noText) }
    var errorMsg by remember { mutableStateOf(noText) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(
            "On-device translation (downloads ~30 MB language model once on first use, then works offline).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text("From: ${sourceLang.first}", fontWeight = FontWeight.SemiBold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(languages) { lang ->
                FilterChip(
                    selected = sourceLang.second == lang.second,
                    onClick = { sourceLang = lang },
                    label = { Text(lang.first) }
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("To: ${targetLang.first}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            IconButton(onClick = {
                val temp = sourceLang
                sourceLang = targetLang
                targetLang = temp
            }) { Icon(Icons.Rounded.SwapHoriz, "Swap Languages") }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(languages) { lang ->
                FilterChip(
                    selected = targetLang.second == lang.second,
                    onClick = { targetLang = lang },
                    label = { Text(lang.first) }
                )
            }
        }
        OutlinedTextField(
            value = inputText,
            onValueChange = { inputText = it },
            label = { Text("Enter text to translate") },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp)
        )
        Button(
            onClick = {
                if (inputText.isBlank()) return@Button
                scope.launch {
                    loading = true
                    errorMsg = null
                    statusMsg = "Preparing ${sourceLang.first} -> ${targetLang.first} model..."
                    val options = TranslatorOptions.Builder()
                        .setSourceLanguage(sourceLang.second)
                        .setTargetLanguage(targetLang.second)
                        .build()
                    val translator = Translation.getClient(options)
                    try {
                        val conditions = DownloadConditions.Builder().build()
                        translator.downloadModelIfNeeded(conditions).awaitTask()
                        val out = translator.translate(inputText).awaitTask()
                        translatedText = out
                        statusMsg = null
                        onRecordHistory("Translated ${sourceLang.first} to ${targetLang.first}", null)
                    } catch (e: Exception) {
                        statusMsg = null
                        errorMsg = e.message ?: "Translation failed. Check internet for first-time model download."
                    } finally {
                        translator.close()
                        loading = false
                    }
                }
            },
            enabled = inputText.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Translate") }

        if (!statusMsg.isNullOrBlank()) Text(statusMsg!!, color = MaterialTheme.colorScheme.primary)
        if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = MaterialTheme.colorScheme.error)

        if (translatedText.isNotBlank()) {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(translatedText, style = MaterialTheme.typography.bodyLarge)
                    OutlinedButton(onClick = { copyToClip(context, "Translation", translatedText) }) {
                        Text("Copy Translation")
                    }
                }
            }
        }
    }
}
