package com.diezapp.diezapp.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.io.path.createTempDirectory

class CalculationsPdfTest {
    /** El nombre dice cuándo se creó y qué días contiene. */
    @Test
    fun fileNameHasCreationTimeAndExportedRange() {
        val cache = createTempDirectory().toFile()
        val file = writeCalculationsPdf(
            cache,
            emptySequence(),
            LocalDate.of(2026, 12, 1) to LocalDate.of(2026, 12, 30),
            LocalDateTime.of(2026, 12, 30, 14, 5),
        )
        assertEquals("diezmos_2026-12-30_1405_2026-12-01_2026-12-30.pdf", file.name)
        assertEquals(File(cache, "share"), file.parentFile)
        assertTrue(file.length() > 0)
    }
}
