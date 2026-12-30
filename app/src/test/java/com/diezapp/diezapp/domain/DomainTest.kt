package com.diezapp.diezapp.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Casos de los tests de Python que los vectores no cubren. */
class DomainTest {
    private fun delta(json: String): JsonArray = Json.parseToJsonElement(json).jsonArray

    private fun calc(id: String, amount: Double = 100.0) =
        Calculation(id, "2026-01-01", amount, 21.0, 79.0, 1.0, 78.0, 1)

    @Test
    fun distributionAddsUpToThePeso() {
        val d = calculateDistribution(2_354_345.0, 1)
        assertEquals(Distribution(2_354_345.0, 494_412.0, 1_859_933.0, 18_599.0, 1_841_334.0), d)
        assertEquals(11.0, calculateDistribution(50.0, 10).envio21, 0.0)
        assertEquals(0.0, calculateDistribution(1000.0, 0).fondoLocal, 0.0)
        assertEquals(0.0, calculateDistribution(1000.0, 100).sostenimiento, 0.0)
        for (amount in listOf(1.0, 7.0, 99.0, 1_001.0, 123_457.0, 9_999_999.0)) {
            for (pct in listOf(0, 1, 7, 10, 33, 50, 99, 100)) {
                val x = calculateDistribution(amount, pct)
                assertEquals(amount, x.envio21 + x.restante, 0.0)
                assertEquals(x.restante, x.fondoLocal + x.sostenimiento, 0.0)
            }
        }
    }

    @Test
    fun distributionRejectsInvalidInput() {
        for (amount in listOf(-1.0, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NaN)) {
            assertThrows(IllegalArgumentException::class.java) { calculateDistribution(amount, 10) }
        }
        for (pct in listOf(-1, 101)) {
            assertThrows(IllegalArgumentException::class.java) { calculateDistribution(1000.0, pct) }
        }
    }

    @Test
    fun tableTextReachesContentAndFormatIsKept() {
        val raw = """{\"date\":\"15/11/2026\",\"rows\":[{\"description\":\"Agua\",\"value\":\"40.000\"}]}"""
        val ops = delta("""[{"insert":"Gastos\n"},{"insert":{"ledger":"$raw"}},{"insert":"\nfin\n"}]""")
        val (content, format) = serializeDelta(ops)
        assertEquals("Gastos\nTabla · 15/11/2026\nAgua — 40.000\nTotal: $40.000\nfin", content)
        assertEquals(ops, toDelta(content, format))
        assertTrue(deltaPreview(ops).startsWith("Gastos\nTabla · 15/11/2026\nAgua — 40.000"))
    }

    @Test
    fun formatIsWrittenLikeJsonDumps() {
        val ops = delta("""[{"insert":"ñ 🙏 \" \\ \t","attributes":{"header":1,"bold":true}}]""")
        assertEquals(
            """{"v":2,"delta":[{"insert":"\u00f1 \ud83d\ude4f \" \\ \t","attributes":{"header":1,"bold":true}}]}""",
            serializeDelta(ops).second,
        )
    }

    @Test
    fun corruptDataFallsBackInsteadOfFailing() {
        val plain = delta("""[{"insert":"Hola\n"}]""")
        for (format in listOf("{not json", "\"weird\"", "3", "", null)) {
            assertEquals("$format", plain, toDelta("Hola", format))
        }
        assertEquals(Ledger(), parseLedger("{nope"))
        assertEquals(
            Ledger("", listOf(LedgerRow.Entry("", "5"))),
            parseLedger("""{"rows":[1,{"value":5}]}"""),
        )
        assertNull(parseCents("1".repeat(40)))
        assertNull(parseDateTime("2026-13-01"))
    }

    @Test
    fun newestFirstComparesInstantsAndLeavesUndatedLast() {
        val dates = listOf(
            "no-es-fecha",
            "2026-04-02T12:00:00-05:00",
            "2026-12-27T16:15:00-05:00",
            // Más tarde en el reloj, pero antes en el tiempo que la anterior.
            "2026-12-27T20:00:00+00:00",
        )
        val sorted = dates.map { calc(it).copy(createdAt = it) }.newestFirst()
        assertEquals(listOf(dates[2], dates[3], dates[1], dates[0]), sorted.map { it.createdAt })
    }

    @Test
    fun conflictFields() {
        val note = Note("1", "Compras", "Leche", "2026-01-01")
        assertFalse(notesDiffer(note, note.copy(color = "blue", updatedAt = "x")))
        assertTrue(notesDiffer(note, note.copy(title = "Lista")))
        assertTrue(notesDiffer(note, note.copy(content = "Pan")))
        assertTrue(notesDiffer(note, note.copy(format = "[]")))
        assertFalse(calculationsDiffer(calc("1"), calc("1").copy(createdAt = "otra")))
        assertTrue(calculationsDiffer(calc("1"), calc("1", amount = 200.0)))
    }

    @Test
    fun mergeSeparatesConflictsFromNewItems() {
        val existing = listOf(calc("a"), calc("b"))
        val imported = listOf(calc("a"), calc("b", 200.0), calc("c"))
        val plan = planMerge(existing, imported, Calculation::id, ::calculationsDiffer)
        assertEquals(listOf(Conflict(calc("b"), calc("b", 200.0))), plan.conflicts)
        assertEquals(listOf(calc("c")), plan.pendingAdd)
    }

    @Test
    fun resolvingSomeKeepsTheRestAndTheNewItemsWaiting() {
        val existing = listOf(calc("a"), calc("b"))
        val pending = ConflictSet(
            listOf(Conflict(calc("a"), calc("a", 200.0)), Conflict(calc("b"), calc("b", 300.0))),
            listOf(calc("c")),
        )

        val (partial, rest) = applyResolutions(existing, pending, setOf(1), setOf(1), Calculation::id)
        assertEquals(listOf(calc("a"), calc("b", 300.0)), partial)
        assertEquals(ConflictSet(pending.conflicts.take(1), pending.pendingAdd), rest)

        val (all, none) = applyResolutions(existing, pending, setOf(0, 1), setOf(0), Calculation::id)
        assertEquals(listOf(calc("a", 200.0), calc("b"), calc("c")), all)
        assertEquals(ConflictSet<Calculation>(), none)
    }
}
