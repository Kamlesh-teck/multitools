package com.smarttoolspro.app

import com.smarttoolspro.app.core.domain.ToolCategory
import com.smarttoolspro.app.core.domain.ToolRegistry
import com.smarttoolspro.app.features.pdf.PdfEngine
import com.smarttoolspro.app.features.text.DiffLineType
import com.smarttoolspro.app.features.text.TextCaseMode
import com.smarttoolspro.app.features.text.TextEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartToolsUnitTest {

    @Test
    fun registryHasAllSevenCategoriesAndUniqueToolIds() {
        assertEquals(7, ToolCategory.entries.size)
        val ids = ToolRegistry.allTools.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(90, ToolRegistry.allTools.size)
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
}
