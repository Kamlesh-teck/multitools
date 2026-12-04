package com.smarttoolspro.app.features.text

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.json.JSONArray
import org.json.JSONObject
import org.xml.sax.InputSource
import java.io.StringReader
import java.io.StringWriter
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import kotlin.math.ceil

enum class TextCaseMode(val label: String) {
    UPPER("UPPERCASE"),
    LOWER("lowercase"),
    TITLE("Title Case"),
    SENTENCE("Sentence case"),
    CAMEL("camelCase"),
    SNAKE("snake_case"),
    KEBAB("kebab-case")
}

data class TextStats(
    val words: Int,
    val characters: Int,
    val charactersNoSpaces: Int,
    val lines: Int,
    val paragraphs: Int,
    val bytesUtf8: Int,
    val readingTimeMinutes: Int
)

enum class DiffLineType { UNCHANGED, ADDED, REMOVED }

data class DiffLine(
    val type: DiffLineType,
    val lineNumber: String,
    val text: String
)

object TextEngine {

    fun computeStats(text: String): TextStats {
        if (text.isEmpty()) {
            return TextStats(0, 0, 0, 0, 0, 0, 0)
        }
        val words = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
        val chars = text.length
        val noSpaces = text.count { !it.isWhitespace() }
        val lines = text.split("\n").size
        val paragraphs = text.split(Regex("\\n\\s*\\n")).count { it.trim().isNotEmpty() }
        val bytes = text.toByteArray(Charsets.UTF_8).size
        val readMins = if (words == 0) 0 else ceil(words / 200.0).toInt()
        return TextStats(words, chars, noSpaces, lines, paragraphs, bytes, readMins)
    }

    fun convertCase(input: String, mode: TextCaseMode): String {
        return when (mode) {
            TextCaseMode.UPPER -> input.uppercase(Locale.getDefault())
            TextCaseMode.LOWER -> input.lowercase(Locale.getDefault())
            TextCaseMode.TITLE -> input.split(" ").joinToString(" ") { word ->
                word.lowercase(Locale.getDefault())
                    .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
            }
            TextCaseMode.SENTENCE -> {
                val sb = StringBuilder()
                var capitalizeNext = true
                for (ch in input) {
                    if (capitalizeNext && ch.isLetter()) {
                        sb.append(ch.uppercaseChar())
                        capitalizeNext = false
                    } else {
                        sb.append(ch.lowercaseChar())
                    }
                    if (ch == '.' || ch == '!' || ch == '?' || ch == '\n') {
                        capitalizeNext = true
                    }
                }
                sb.toString()
            }
            TextCaseMode.CAMEL -> {
                val words = input.trim().split(Regex("[^A-Za-z0-9]+")).filter { it.isNotEmpty() }
                words.mapIndexed { idx, w ->
                    val low = w.lowercase(Locale.US)
                    if (idx == 0) low else low.replaceFirstChar { it.uppercaseChar() }
                }.joinToString("")
            }
            TextCaseMode.SNAKE -> input.trim()
                .split(Regex("[^A-Za-z0-9]+"))
                .filter { it.isNotEmpty() }
                .joinToString("_") { it.lowercase(Locale.US) }
            TextCaseMode.KEBAB -> input.trim()
                .split(Regex("[^A-Za-z0-9]+"))
                .filter { it.isNotEmpty() }
                .joinToString("-") { it.lowercase(Locale.US) }
        }
    }

    fun formatJson(raw: String, indentSpaces: Int = 2): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("Enter JSON text first.")
        return when {
            trimmed.startsWith("{") -> JSONObject(trimmed).toString(indentSpaces)
            trimmed.startsWith("[") -> JSONArray(trimmed).toString(indentSpaces)
            else -> throw IllegalArgumentException("JSON must start with '{' or '['.")
        }
    }

    fun minifyJson(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("Enter JSON text first.")
        return when {
            trimmed.startsWith("{") -> JSONObject(trimmed).toString()
            trimmed.startsWith("[") -> JSONArray(trimmed).toString()
            else -> throw IllegalArgumentException("JSON must start with '{' or '['.")
        }
    }

    fun formatXml(raw: String, indentSpaces: Int = 2): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("Enter XML text first.")
        val factory = DocumentBuilderFactory.newInstance()
        val builder = factory.newDocumentBuilder()
        val doc = builder.parse(InputSource(StringReader(trimmed)))
        val transformer = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.INDENT, "yes")
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no")
            setOutputProperty("{http://xml.apache.org/xslt}indent-amount", indentSpaces.toString())
        }
        val writer = StringWriter()
        transformer.transform(DOMSource(doc), StreamResult(writer))
        return writer.toString().trim()
    }

    fun computeLineDiff(leftText: String, rightText: String): List<DiffLine> {
        val leftLines = leftText.split("\n")
        val rightLines = rightText.split("\n")
        val maxLen = maxOf(leftLines.size, rightLines.size)
        val result = mutableListOf<DiffLine>()
        for (i in 0 until maxLen) {
            val l = leftLines.getOrNull(i)
            val r = rightLines.getOrNull(i)
            val lineNum = "${i + 1}"
            when {
                l == r && l != null -> result.add(DiffLine(DiffLineType.UNCHANGED, lineNum, "  $l"))
                l != null && r == null -> result.add(DiffLine(DiffLineType.REMOVED, lineNum, "- $l"))
                l == null && r != null -> result.add(DiffLine(DiffLineType.ADDED, lineNum, "+ $r"))
                l != null && r != null -> {
                    result.add(DiffLine(DiffLineType.REMOVED, lineNum, "- $l"))
                    result.add(DiffLine(DiffLineType.ADDED, lineNum, "+ $r"))
                }
            }
        }
        return result
    }

    fun highlightCode(code: String, isHtmlOrXml: Boolean = false): AnnotatedString {
        return buildAnnotatedString {
            append(code)
            if (isHtmlOrXml) {
                // Tags <tag ...>
                Regex("</?[a-zA-Z0-9:-]+").findAll(code).forEach { m ->
                    addStyle(SpanStyle(color = Color(0xFF1E88E5), fontWeight = FontWeight.Bold), m.range.first, m.range.last + 1)
                }
                // Strings "..."
                Regex("\"[^\"]*\"").findAll(code).forEach { m ->
                    addStyle(SpanStyle(color = Color(0xFF2E7D32)), m.range.first, m.range.last + 1)
                }
                // Comments <!-- ... -->
                Regex("<!--[\\s\\S]*?-->").findAll(code).forEach { m ->
                    addStyle(SpanStyle(color = Color(0xFF757575), fontStyle = FontStyle.Italic), m.range.first, m.range.last + 1)
                }
            } else {
                val keywords = Regex(
                    "\\b(fun|val|var|class|object|interface|return|if|else|when|for|while|import|package|public|private|override|suspend|true|false|null|def|function|const|let|int|float|double|boolean|void|new|try|catch)\\b"
                )
                keywords.findAll(code).forEach { m ->
                    addStyle(SpanStyle(color = Color(0xFF8E24AA), fontWeight = FontWeight.Bold), m.range.first, m.range.last + 1)
                }
                // Numbers
                Regex("\\b\\d+(\\.\\d+)?\\b").findAll(code).forEach { m ->
                    addStyle(SpanStyle(color = Color(0xFFEF6C00)), m.range.first, m.range.last + 1)
                }
                // Strings
                Regex("\"([^\"\\\\]|\\\\.)*\"").findAll(code).forEach { m ->
                    addStyle(SpanStyle(color = Color(0xFF2E7D32)), m.range.first, m.range.last + 1)
                }
                // Line comments
                Regex("//.*").findAll(code).forEach { m ->
                    addStyle(SpanStyle(color = Color(0xFF757575), fontStyle = FontStyle.Italic), m.range.first, m.range.last + 1)
                }
            }
        }
    }
}
