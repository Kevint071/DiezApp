package com.diezapp.diezapp.domain

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

/** Los datos importados pueden traer cualquier cosa: los parsers no deben lanzar. */
class FuzzTest {
    private val pieces = listOf(
        "{", "}", "[", "]", "\"", ":", ",", "\\", "\n", " ", "0", "1", "9", "-", "+", ".", "T", "Z",
        "$", "ñ", "🙏", "\u0000", "null", "true", "delta", "insert", "attributes", "ledger",
        "rows", "date", "value", "v", "k", "check", "2026-03-05", "999999999", "1e999",
    )

    private fun Random.text(max: Int = 30) =
        List(nextInt(max)) { pieces[nextInt(pieces.size)] }.joinToString("")

    @Test
    fun parsersNeverThrow() {
        val random = Random(10)
        val extremes = listOf(
            "+999999999-12-31T23:59:59", "-999999999-01-01T00:00:00+18:00",
            "9999-12-31T23:59:59-18:00", "0001-01-01T00:00:00+18:00",
            "[".repeat(100_000), """{"delta":[1,"x",null,[]]}""", "[1,null,{\"k\":{}}]",
        )
        val inputs = extremes + List(30_000) { random.text() }
        for (input in inputs) {
            try {
                val delta = toDelta(input, input)
                serializeDelta(delta)
                deltaPreview(delta)
                NoteEditor(Delta.fromJson(delta)).insertTable()
                parseLedger(input).textLines()
                parseCents(input)
                pdfDate(input)
                noteDate(input)
                conflictDate(input)
                parseDateTime(input)?.toLocalIso()
            } catch (error: Throwable) {
                throw AssertionError("falla con: ${input.take(200)}", error)
            }
        }
    }

    @Test
    fun whatIsSavedOpensTheSame() {
        val random = Random(21)
        repeat(3_000) {
            val delta: JsonArray = buildJsonArray {
                repeat(random.nextInt(1, 8)) {
                    add(
                        buildJsonObject {
                            put("insert", random.text())
                            if (random.nextBoolean()) {
                                putJsonObject("attributes") { put(random.text(3), random.nextInt()) }
                            }
                        },
                    )
                }
            }
            val (content, format) = serializeDelta(delta)
            if (format != null) {
                assertEquals(delta, toDelta(content, format))
                // Guardar lo abierto no cambia ni un byte (si no, saltarían conflictos falsos).
                assertEquals(content to format, serializeDelta(toDelta(content, format)))
            }
        }
    }
}
