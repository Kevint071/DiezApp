package com.diezapp.diezapp.ui

import com.diezapp.diezapp.data.BackupContent
import com.diezapp.diezapp.data.ImportMode
import com.diezapp.diezapp.data.ImportResult
import com.diezapp.diezapp.data.writePdf
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.Note
import com.diezapp.diezapp.domain.notePreview
import com.diezapp.diezapp.domain.truncatePreview
import com.diezapp.diezapp.ui.calculations.rangeLabel
import com.diezapp.diezapp.ui.calculator.monthWeeks
import com.diezapp.diezapp.ui.settings.restoreMessage
import com.diezapp.diezapp.ui.settings.percentageError
import com.diezapp.diezapp.ui.settings.describeBackup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.YearMonth
import java.util.zip.InflaterInputStream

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
    fun theExportRangeDoesNotRepeatWhatItsEndsShare() {
        val end = LocalDate.of(2026, 12, 26)
        assertEquals("26 dic 2026", rangeLabel(end, end))
        assertEquals("9 – 26 dic 2026", rangeLabel(LocalDate.of(2026, 12, 9), end))
        assertEquals("9 nov – 26 dic 2026", rangeLabel(LocalDate.of(2026, 11, 9), end))
        // Mismo mes de otro año: no se puede abreviar.
        assertEquals("9 dic 2025 – 26 dic 2026", rangeLabel(LocalDate.of(2025, 12, 9), end))
    }

    @Test
    fun fundPercentageGoesFromOneToThirty() {
        assertNull(percentageError("1"))
        assertNull(percentageError(" 30 "))
        assertEquals("Debe ser entre 1% y 30%", percentageError("31"))
        assertEquals("Ingresa un número válido", percentageError("x"))
    }

    @Test
    fun restoringTellsWhatCameInAndWhatIsLeft() {
        val content = BackupContent(listOf(calculation), listOf(Note("n", "t", "c", "2026-08-17")))
        assertEquals(
            "1 cálculos nuevos agregados. 1 conflictos de notas. Resuélvelos para terminar",
            restoreMessage(content, ImportResult(1, 0, 0, 1), ImportMode.MERGE),
        )
        assertEquals("1 cálculo y 1 nota", describeBackup(content))
        assertEquals("0 cálculos y 2 notas", describeBackup(BackupContent(notes = content.notes + content.notes)))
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
    fun theCardShowsTwoLinesWithTheirBullets() {
        assertEquals("uno\ndos", notePreview("\nuno\ndos\ntres", null))
        assertEquals("• pan\n☐ leche", notePreview("pan\nleche", "[{\"k\":\"bullet\"},{\"k\":\"check\"}]"))
        assertEquals("texto", notePreview("texto", "{esto no es json"))
        assertEquals("", notePreview("", null))
    }

    @Test
    fun thePdfHasEveryCalculationInOrder() {
        for ((count, pages) in listOf(0 to 1, 1 to 1, 12 to 1, 13 to 2, 80 to 7)) {
            val out = ByteArrayOutputStream()
            writePdf(out, List(count) { calculation.copy(amount = 5000.0 + it) }.asSequence())
            // Latin-1: un carácter por byte, así los índices son posiciones del archivo.
            val pdf = out.toByteArray().toString(Charsets.ISO_8859_1)
            assertTrue(pdf.startsWith("%PDF-1.4\n") && pdf.endsWith("%%EOF\n"))
            assertTrue("/Count $pages >>" in pdf)

            val xref = pdf.substringAfterLast("startxref\n").substringBefore("\n").toInt()
            val table = pdf.substring(xref).substringBefore("trailer").lines().filter { it.endsWith(" n ") }
            assertEquals(4 + pages * 2, table.size)
            table.forEachIndexed { index, line ->
                assertTrue(pdf.startsWith("${index + 1} 0 obj\n", line.take(10).toInt()))
            }
            val text = Regex("/Length (\\d+) /Filter /FlateDecode >>\nstream\n").findAll(pdf).joinToString("") {
                val start = it.range.last + 1
                val end = start + it.groupValues[1].toInt()
                assertTrue(pdf.startsWith("\nendstream", end))
                InflaterInputStream(pdf.substring(start, end).byteInputStream(Charsets.ISO_8859_1))
                    .reader(Charsets.ISO_8859_1).readText()
            }
            val amounts = Regex("\\(\\$(5\\.0\\d\\d)\\)").findAll(text).map { it.groupValues[1] }.toList()
            assertEquals(List(count) { "5.%03d".format(it) }, amounts)
        }
    }
}
