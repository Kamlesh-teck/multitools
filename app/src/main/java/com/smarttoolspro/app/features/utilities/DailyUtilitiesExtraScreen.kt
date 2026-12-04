package com.smarttoolspro.app.features.utilities

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.smarttoolspro.app.SmartToolsApp
import com.smarttoolspro.app.core.data.TodoEntity
import kotlinx.coroutines.launch

@Composable
internal fun TodoListScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val todoDao = remember { (context.applicationContext as SmartToolsApp).database.todoDao() }
    val emptyTodoList: List<TodoEntity> = emptyList()
    val todosState = todoDao.observeTodos().collectAsState(initial = emptyTodoList)
    val todos: List<TodoEntity> = todosState.value
    val scope = rememberCoroutineScope()

    var taskTitle by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf("MEDIUM") }
    var filter by remember { mutableStateOf("ALL") }

    val filtered: List<TodoEntity> = remember(todos, filter) {
        when (filter) {
            "ACTIVE" -> todos.filter { !it.isDone }
            "DONE" -> todos.filter { it.isDone }
            else -> todos
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = taskTitle,
            onValueChange = { taskTitle = it },
            label = { Text("New Task") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("HIGH", "MEDIUM", "LOW").forEach { p ->
                FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(p) })
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = {
                    val clean = taskTitle.trim()
                    if (clean.isNotEmpty()) {
                        scope.launch {
                            todoDao.upsert(TodoEntity(title = clean, priority = priority))
                            onRecordHistory("Added task: $clean", null)
                            taskTitle = ""
                        }
                    }
                },
                enabled = taskTitle.isNotBlank()
            ) {
                Icon(Icons.Rounded.Add, null)
                Text("Add")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("ALL", "ACTIVE", "DONE").forEach { f ->
                FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f) })
            }
            Spacer(Modifier.weight(1f))
            if (todos.any { it.isDone }) {
                TextButton(onClick = { scope.launch { todoDao.clearCompleted() } }) {
                    Text("Clear Done")
                }
            }
        }

        if (filtered.isEmpty()) {
            Text("No tasks in this view.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            filtered.forEach { item: TodoEntity ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = item.isDone,
                            onCheckedChange = { checked ->
                                scope.launch { todoDao.upsert(item.copy(isDone = checked)) }
                            }
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                textDecoration = if (item.isDone) TextDecoration.LineThrough else TextDecoration.None,
                                fontWeight = FontWeight.Medium
                            )
                            Text("Priority: ${item.priority}", style = MaterialTheme.typography.labelSmall)
                        }
                        IconButton(onClick = { scope.launch { todoDao.delete(item) } }) {
                            Icon(Icons.Rounded.Delete, "Delete Task")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PasswordGeneratorScreen(onRecordHistory: (String, String?) -> Unit) {
    val context = LocalContext.current
    val noText: String? = null
    var length by remember { mutableFloatStateOf(16f) }
    var useUpper by remember { mutableStateOf(true) }
    var useLower by remember { mutableStateOf(true) }
    var useDigits by remember { mutableStateOf(true) }
    var useSymbols by remember { mutableStateOf(true) }
    var excludeAmbiguous by remember { mutableStateOf(false) }
    var seedTick by remember { mutableIntStateOf(0) }
    var copiedMsg by remember { mutableStateOf(noText) }

    val generated = remember(length, useUpper, useLower, useDigits, useSymbols, excludeAmbiguous, seedTick) {
        runCatching {
            MathAndDateEngine.generatePassword(
                length = length.toInt(),
                includeUpper = useUpper,
                includeLower = useLower,
                includeDigits = useDigits,
                includeSymbols = useSymbols,
                excludeAmbiguous = excludeAmbiguous
            )
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        generated.onSuccess { res ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = res.password,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text("Strength: ${res.strengthLabel} (~${res.entropyBits} bits entropy)")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                copyToClip(context, "Generated Password", res.password)
                                copiedMsg = "Password copied to clipboard."
                                onRecordHistory("Generated ${res.password.length}-char password", null)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Copy")
                        }
                        OutlinedButton(
                            onClick = { seedTick++; copiedMsg = null },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Refresh, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Regenerate")
                        }
                    }
                }
            }
        }.onFailure {
            Text(it.message ?: "Select character options", color = MaterialTheme.colorScheme.error)
        }

        if (copiedMsg != null) Text(copiedMsg!!, color = MaterialTheme.colorScheme.primary)
        HorizontalDivider()
        Text("Password Length: ${length.toInt()} characters")
        Slider(value = length, onValueChange = { length = it }, valueRange = 6f..64f)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = useUpper, onCheckedChange = { useUpper = it })
            Text("Uppercase Letters (A–Z)")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = useLower, onCheckedChange = { useLower = it })
            Text("Lowercase Letters (a–z)")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = useDigits, onCheckedChange = { useDigits = it })
            Text("Numbers (0–9)")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = useSymbols, onCheckedChange = { useSymbols = it })
            Text("Symbols (!@#$%^&*)")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = excludeAmbiguous, onCheckedChange = { excludeAmbiguous = it })
            Text("Exclude ambiguous characters (0, O, 1, l, I)")
        }
    }
}
