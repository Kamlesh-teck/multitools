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
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.Locale

private fun copyText(context: Context, text: String) {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cb.setPrimaryClip(ClipData.newPlainText("Calculator Result", text))
}

@Composable
internal fun BasicCalculatorScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    var expression by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf<List<String>>(emptyList()) }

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
                    val isEqual = key == "="
                    val action = {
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
                    if (isEqual) {
                        Button(onClick = action, modifier = Modifier.weight(1f)) { Text(key) }
                    } else {
                        FilledTonalButton(onClick = action, modifier = Modifier.weight(1f)) { Text(key) }
                    }
                }
            }
        }

        if (expression.isNotEmpty()) {
            OutlinedButton(
                onClick = { copyText(context, livePreview.ifEmpty { expression }) },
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
    var expression by remember { mutableStateOf("") }
    var isDegree by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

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
            TextButton(onClick = { copyText(context, livePreview.ifEmpty { expression }) }) {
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
                    val action = {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgeCalculatorScreen(onRecordHistory: (String, String?) -> Unit) {
    var dob by remember { mutableStateOf(LocalDate.of(1995, 1, 1)) }
    var targetDate by remember { mutableStateOf(LocalDate.now()) }
    var pickingDob by remember { mutableStateOf(false) }
    var pickingTarget by remember { mutableStateOf(false) }

    val ageResult = remember(dob, targetDate) {
        runCatching { MathAndDateEngine.calculateAge(dob, targetDate) }
    }

    if (pickingDob) {
        val state = rememberDatePickerState(initialSelectedDateMillis = MathAndDateEngine.localDateToMillis(dob))
        DatePickerDialog(
            onDismissRequest = { pickingDob = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        dob = MathAndDateEngine.millisToLocalDate(it)
                        onRecordHistory("Calculated age for DOB ${MathAndDateEngine.formatDate(dob)}", null)
                    }
                    pickingDob = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingDob = false }) { Text("Cancel") } }
        ) { DatePicker(state = state) }
    }

    if (pickingTarget) {
        val state = rememberDatePickerState(initialSelectedDateMillis = MathAndDateEngine.localDateToMillis(targetDate))
        DatePickerDialog(
            onDismissRequest = { pickingTarget = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { targetDate = MathAndDateEngine.millisToLocalDate(it) }
                    pickingTarget = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingTarget = false }) { Text("Cancel") } }
        ) { DatePicker(state = state) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedButton(onClick = { pickingDob = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Date of Birth: ${MathAndDateEngine.formatDate(dob)}")
        }
        OutlinedButton(onClick = { pickingTarget = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Age on Date: ${MathAndDateEngine.formatDate(targetDate)}")
        }
        ageResult.onSuccess { info ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${info.years} Years, ${info.months} Months, ${info.days} Days",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    HorizontalDivider()
                    Text("Born on: ${info.birthDayOfWeek}")
                    Text("Total Weeks: ${info.totalWeeks}")
                    Text("Total Days: ${info.totalDays}")
                    Text("Total Hours: ${info.totalHours}")
                    Text("Next Birthday in: ${info.nextBirthdayDays} day(s)")
                }
            }
        }.onFailure {
            Text(it.message ?: "Invalid dates", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
internal fun PercentageCalculatorScreen() {
    val context = LocalContext.current
    var mode by remember { mutableIntStateOf(0) }
    var valA by remember { mutableStateOf("18") }
    var valB by remember { mutableStateOf("1000") }

    val modes = listOf(
        "X% of Y",
        "X is what % of Y",
        "% Change (X → Y)",
        "Y + X% (Tax/GST)"
    )

    val output = remember(mode, valA, valB) {
        val a = valA.toDoubleOrNull()
        val b = valB.toDoubleOrNull()
        if (a == null || b == null) {
            "Enter valid numbers"
        } else {
            when (mode) {
                0 -> "${MathAndDateEngine.formatNumber((a / 100.0) * b)}"
                1 -> if (b == 0.0) "Cannot divide by 0" else "${MathAndDateEngine.formatNumber((a / b) * 100.0)}%"
                2 -> if (a == 0.0) "Cannot divide by 0" else {
                    val diff = ((b - a) / a) * 100.0
                    val sign = if (diff >= 0) "+" else ""
                    "$sign${MathAndDateEngine.formatNumber(diff)}%"
                }
                else -> {
                    val tax = (a / 100.0) * b
                    "Total: ${MathAndDateEngine.formatNumber(b + tax)} (Tax: ${MathAndDateEngine.formatNumber(tax)})"
                }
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
        modes.forEachIndexed { idx, label ->
            FilterChip(selected = mode == idx, onClick = { mode = idx }, label = { Text(label) })
        }
        OutlinedTextField(
            value = valA,
            onValueChange = { valA = it },
            label = { Text(if (mode == 2) "Initial Value (X)" else "Percentage / Value (X)") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = valB,
            onValueChange = { valB = it },
            label = { Text(if (mode == 2) "New Value (Y)" else "Base Amount (Y)") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Result: $output",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { copyText(context, output) }) { Text("Copy") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateDifferenceScreen() {
    var startDate by remember { mutableStateOf(LocalDate.now()) }
    var endDate by remember { mutableStateOf(LocalDate.now().plusDays(30)) }
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }
    var offsetDaysText by remember { mutableStateOf("45") }

    val diff = remember(startDate, endDate) {
        MathAndDateEngine.calculateDateDifference(startDate, endDate)
    }

    if (pickingStart) {
        val state = rememberDatePickerState(initialSelectedDateMillis = MathAndDateEngine.localDateToMillis(startDate))
        DatePickerDialog(
            onDismissRequest = { pickingStart = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { startDate = MathAndDateEngine.millisToLocalDate(it) }
                    pickingStart = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingStart = false }) { Text("Cancel") } }
        ) { DatePicker(state = state) }
    }

    if (pickingEnd) {
        val state = rememberDatePickerState(initialSelectedDateMillis = MathAndDateEngine.localDateToMillis(endDate))
        DatePickerDialog(
            onDismissRequest = { pickingEnd = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { endDate = MathAndDateEngine.millisToLocalDate(it) }
                    pickingEnd = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingEnd = false }) { Text("Cancel") } }
        ) { DatePicker(state = state) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedButton(onClick = { pickingStart = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Start Date: ${MathAndDateEngine.formatDate(startDate)}")
        }
        OutlinedButton(onClick = { pickingEnd = true }, modifier = Modifier.fillMaxWidth()) {
            Text("End Date: ${MathAndDateEngine.formatDate(endDate)}")
        }
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "${diff.years} Years, ${diff.months} Months, ${diff.days} Days",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text("Total Days: ${diff.totalDays}")
                Text("Total Weeks: ${diff.totalWeeks}")
                Text("Weekdays (Mon–Fri): ${diff.weekdaysCount}")
            }
        }
        HorizontalDivider()
        Text("Add / Subtract Days from Start Date:", fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = offsetDaysText,
            onValueChange = { offsetDaysText = it },
            label = { Text("Days (use negative like -15 to subtract)") },
            modifier = Modifier.fillMaxWidth()
        )
        val delta = offsetDaysText.toLongOrNull() ?: 0L
        Text(
            "Target Date: ${MathAndDateEngine.formatDate(startDate.plusDays(delta))}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
