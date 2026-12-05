package com.smarttoolspro.app

import com.smarttoolspro.app.core.domain.ToolCategory
import com.smarttoolspro.app.core.domain.ToolRegistry
import com.smarttoolspro.app.features.pdf.PdfEngine
import com.smarttoolspro.app.features.text.DiffLineType
import com.smarttoolspro.app.features.text.TextCaseMode
import com.smarttoolspro.app.features.text.TextEngine
import com.smarttoolspro.app.features.utilities.MathAndDateEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartToolsUnitTest {

    @Test
    fun registryHasAllEightCategoriesAndUniqueToolIds() {
        assertEquals(8, ToolCategory.entries.size)
        val ids = ToolRegistry.allTools.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(99, ToolRegistry.allTools.size)
    }

    @Test
    fun pdfPageRangeParserHandlesSingleAndRanges() {
        val pages = PdfEngine.parsePageRanges("1-3, 5", totalPages = 6)
        assertEquals(listOf(0, 1, 2, 4), pages)
    }

    @Test
    fun textEngineStatsCaseAndDiffWork() {
        val stats = TextEngine.computeStats("Hello world\nSecond line")
        assertEquals(4, stats.words)
        assertEquals(2, stats.lines)
        assertEquals(
            "hello_world_second_line",
            TextEngine.convertCase("Hello World Second Line", TextCaseMode.SNAKE)
        )
        val diff = TextEngine.computeLineDiff("Line A", "Line B")
        assertTrue(diff.any { it.type == DiffLineType.REMOVED })
        assertTrue(diff.any { it.type == DiffLineType.ADDED })
    }

    @Test
    fun mathAndPasswordEnginesWork() {
        assertEquals("14", MathAndDateEngine.evaluateExpression("2 + 3 * 4"))
        assertEquals("1", MathAndDateEngine.evaluateExpression("sin(90)", isDegree = true))
        val pwd = MathAndDateEngine.generatePassword(16, true, true, true, true, true)
        assertEquals(16, pwd.password.length)
    }
}
