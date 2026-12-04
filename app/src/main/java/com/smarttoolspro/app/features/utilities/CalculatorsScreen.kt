package com.smarttoolspro.app.features.utilities

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

internal fun copyCalcText(context: Context, text: String) {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cb.setPrimaryClip(ClipData.newPlainText("Calculator Result", text))
}

@Composable
internal fun BasicCalculatorScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val noErr: String? = null
    val emptyHist: List<String> = emptyList()
    var expression by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf(noErr) }
    var history by remember { mutableStateOf(emptyHist) }

    val livePreview = remember(expression) {
        if (expression.isBlank()) ""
        else runCatching { MathAndDateEngine.evaluateExpression(expression, true) }.getOrDefault("")
    }

    val rows = listOf(
        listOf("C", "(", ")", "÷"),
        listOf("7", "8", "9", "×"),
        listOf("4", "5", "6", "-"),
        listOf("1", "2", "3", "+"),
        listOf("0", ".", "⌫", "=")
    )

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = expression.ifEmpty { "0" },
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (livePreview.isNotEmpty()) "= $livePreview" else "",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = MaterialTheme.colorScheme.error)

        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { key ->
                    val action: () -> Unit = {
                        errorMsg = null
                        when (key) {
                            "C" -> expression = ""
                            "⌫" -> if (expression.isNotEmpty()) expression = expression.dropLast(1)
                            "=" -> {
                                runCatching { MathAndDateEngine.evaluateExpression(expression, true) }
                                    .onSuccess { res ->
                                        val entry = "$expression = $res"
                                        history = (listOf(entry) + history).take(8)
                                        expression = res
                                        onRecordHistory(entry, null)
                                    }
                                    .onFailure { errorMsg = it.message }
                            }
                            else -> expression += key
                        }
                    }
                    if (key == "=") {
                        Button(onClick = action, modifier = Modifier.weight(1f)) { Text(key) }
                    } else {
                        FilledTonalButton(onClick = action, modifier = Modifier.weight(1f)) { Text(key) }
                    }
                }
            }
        }

        if (expression.isNotEmpty()) {
            OutlinedButton(
                onClick = { copyCalcText(context, livePreview.ifEmpty { expression }) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Copy Result") }
        }
        if (history.isNotEmpty()) {
            Text("Recent Calculations:", fontWeight = FontWeight.Bold)
            history.forEach { item -> Text(item, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
internal fun ScientificCalculatorScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val noErr: String? = null
    var expression by remember { mutableStateOf("") }
    var isDegree by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf(noErr) }

    val livePreview = remember(expression, isDegree) {
        if (expression.isBlank()) ""
        else runCatching { MathAndDateEngine.evaluateExpression(expression, isDegree) }.getOrDefault("")
    }

    val sciRows = listOf(
        listOf("sin(", "cos(", "tan(", "√("),
        listOf("asin(", "acos(", "atan(", "ln("),
        listOf("log(", "^", "!", "%"),
        listOf("(", ")", "π", "e"),
        listOf("7", "8", "9", "÷"),
        listOf("4", "5", "6", "×"),
        listOf("1", "2", "3", "-"),
        listOf("C", "0", ".", "+"),
        listOf("⌫", "=")
    )

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = isDegree, onClick = { isDegree = true }, label = { Text("DEG") })
            FilterChip(selected = !isDegree, onClick = { isDegree = false }, label = { Text("RAD") })
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { copyCalcText(context, livePreview.ifEmpty { expression }) }) {
                Text("Copy")
            }
        }
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(
                    text = expression.ifEmpty { "0" },
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = if (livePreview.isNotEmpty()) "= $livePreview" else "",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = MaterialTheme.colorScheme.error)

        sciRows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { key ->
                    val token = if (key == "√(") "sqrt(" else key
                    val action: () -> Unit = {
                        errorMsg = null
                        when (key) {
                            "C" -> expression = ""
                            "⌫" -> if (expression.isNotEmpty()) expression = expression.dropLast(1)
                            "=" -> {
                                runCatching { MathAndDateEngine.evaluateExpression(expression, isDegree) }
                                    .onSuccess { res ->
                                        onRecordHistory("SciCalc: $expression = $res", null)
                                        expression = res
                                    }
                                    .onFailure { errorMsg = it.message }
                            }
                            else -> expression += token
                        }
                    }
                    if (key == "=") {
                        Button(onClick = action, modifier = Modifier.weight(2f)) { Text("=") }
                    } else {
                        FilledTonalButton(onClick = action, modifier = Modifier.weight(1f)) {
                            Text(key, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
