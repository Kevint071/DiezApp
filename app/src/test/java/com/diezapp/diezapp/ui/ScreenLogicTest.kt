package com.diezapp.diezapp.ui

import com.diezapp.diezapp.data.BackupContent
import com.diezapp.diezapp.data.ImportMode
import com.diezapp.diezapp.data.ImportResult
import com.diezapp.diezapp.data.calculationsPdfBytes
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.Note
import com.diezapp.diezapp.ui.calculator.monthWeeks
import com.diezapp.diezapp.ui.notes.truncatePreview
import com.diezapp.diezapp.ui.settings.importMessage
import com.diezapp.diezapp.ui.settings.percentageError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class ScreenLogicTest {
    private val calculation =
        Calculation("c1", "2026-08-17T10:00:00Z", 1000.0, 210.0, 790.0, 79.0, 711.0, 10)

    @Test
    fun theDateSheetStartsTheMonthOnMonday() {
        val days = monthWeeks(YearMonth.of(2026, 8)).flatten()
        assertEquals(LocalDate.of(2026, 8, 1), days[5])
        assertNull(days[4])
        assertEquals(31, days.filterNotNull().size)
    }

    @Test
    fun fundPercentageGoesFromOneToThirty() {
        assertNull(percentageError("1"))
        assertNull(percentageError(" 30 "))
        assertEquals("Debe ser entre 1% y 30%", percentageError("31"))
        assertEquals("Ingresa un número válido", percentageError("x"))
    }

    @Test
    fun importMessagesKeepThePythonTexts() {
        val content = BackupContent(listOf(calculation), listOf(Note("n", "t", "c", "2026-08-17")))
        assertEquals(
            "1 cálculos nuevos agregados. 1 conflictos de notas. Resuélvelos abajo",
            importMessage(content, ImportResult(1, 0, 0, 1), ImportMode.MERGE),
        )
    }

    @Test
    fun longPreviewsAreCutWithoutSplittingAnEmoji() {
        assertEquals("hola", truncatePreview("  hola "))
        val cut = truncatePreview("😀".repeat(500))
        assertTrue(cut.length < 1000)
        // Un par partido quedaría como un sustituto suelto.
        assertTrue(cut.codePoints().noneMatch { it in 0xD800..0xDFFF })
    }

    @Test
    fun thePdfIsAPdf() {
        val bytes = calculationsPdfBytes(List(80) { calculation })
        assertEquals("%PDF", bytes.copyOf(4).decodeToString())
        assertTrue(bytes.decodeToString().trimEnd().endsWith("%%EOF"))
    }
}
