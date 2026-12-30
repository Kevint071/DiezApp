package com.diezapp.diezapp.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.assertEquals
import org.junit.BeforeClass
import org.junit.Test
import java.time.OffsetDateTime
import java.time.YearMonth
import java.util.TimeZone

/** Entradas y salidas de las funciones puras de la app Python. */
class VectorsTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun zone() = TimeZone.setDefault(TimeZone.getTimeZone("America/Bogota"))
    }

    private fun load(name: String): JsonObject {
        val stream = checkNotNull(javaClass.classLoader!!.getResourceAsStream("vectors/$name.json"))
        return Json.parseToJsonElement(stream.reader().use { it.readText() }).jsonObject
    }

    private fun JsonObject.list(key: String) = getValue(key).jsonArray.map { it.jsonObject }
    private fun JsonObject.number(key: String) = getValue(key).jsonPrimitive.double
    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
    private fun JsonElement?.textOrNull() = if (this == null || this is JsonNull) null else jsonPrimitive.content

    @Test
    fun distribution() {
        for (case in load("distribution").list("cases")) {
            val expected = Distribution(
                case.number("amount"),
                case.number("envio_21"),
                case.number("restante"),
                case.number("fondo_local"),
                case.number("sostenimiento"),
            )
            val pct = case.getValue("percentage").jsonPrimitive.int
            assertEquals("$case", expected, calculateDistribution(expected.amount, pct))
        }
    }

    @Test
    fun money() {
        val vectors = load("money")
        for (case in vectors.list("currency")) {
            val value = case.number("value")
            assertEquals("currency $value", case.text("currency"), formatCurrency(value))
            assertEquals("thousands $value", case.text("thousands"), formatThousands(value))
        }
        for (case in vectors.list("typing")) {
            assertEquals("typing $case", case.text("formatted"), formatTypedAmount(case.text("text")))
        }
        for (case in vectors.list("parseDetail")) {
            val expected = case["amount"].textOrNull()?.toDouble()
            assertEquals("$case", expected, parseAmount(case.text("text")))
        }
        for (case in vectors.list("bytes")) {
            assertEquals("$case", case.text("text"), formatBytes(case["size"].textOrNull()))
        }
    }

    @Test
    fun dates() {
        val vectors = load("dates")
        for (case in vectors.list("parse")) {
            val value = case.text("value")
            assertEquals("pdf $value", case.text("pdf"), pdfDate(value))
            assertEquals("note $value", case.text("note"), noteDate(value))
            assertEquals("conflict $value", case.text("conflict"), conflictDate(value))
            val parsed = parseDateTime(value)
            assertEquals("iso $value", case["iso"].textOrNull(), parsed?.isoFormat())
            if (parsed != null) assertEquals("local $value", case.text("local"), parsed.toLocalIso())
        }
        for (case in vectors.list("labels")) {
            val value = OffsetDateTime.parse(case.text("value"))
            val now = OffsetDateTime.parse(case.text("now"))
            assertEquals("relative $case", case.text("relative"), relativeLabel(value, now))
            assertEquals("period $case", case.text("period"), periodLabel(value, now))
        }
        for (case in vectors.list("days")) {
            val value = OffsetDateTime.parse(case.text("value"))
            assertEquals(case.text("short"), shortDate(value))
            assertEquals(case.text("full"), fullDate(value))
            assertEquals(case.text("clock"), clock(value))
        }
    }

    @Test
    fun delta() {
        for (case in load("delta").list("cases")) {
            val format = case["format"].textOrNull()
            val delta = toDelta(case["content"].textOrNull(), format)
            assertEquals("delta $case", case["delta"] as JsonArray, delta)
            assertEquals("preview $case", case.text("preview"), deltaPreview(delta))
            val stored = case.getValue("serialized").jsonObject
            assertEquals(
                "serialize $case",
                stored.text("content") to stored["format"].textOrNull(),
                serializeDelta(delta),
            )
        }
    }

    @Test
    fun table() {
        val vectors = load("table")
        for (case in vectors.list("parseCents")) {
            val expected = case.getValue("cents").jsonPrimitive.longOrNull
            assertEquals("$case", expected, parseCents(case.text("text")))
        }
        for (case in vectors.list("formatCents")) {
            assertEquals(case.text("text"), formatCents(case.getValue("cents").jsonPrimitive.longOrNull!!))
        }
        for (case in vectors.list("tables")) {
            val ledger = parseLedger(case.text("raw"))
            val expected = case.getValue("ledger").jsonObject
            val rows = expected.list("rows").map {
                if ("date" in it) LedgerRow.Date(it.text("date"))
                else LedgerRow.Entry(it.text("description"), it.text("value"))
            }
            assertEquals("$case", Ledger(expected.text("date"), rows), ledger)
            assertEquals("$case", case.getValue("total").jsonPrimitive.longOrNull, ledger.totalCents)
            assertEquals("$case", case.getValue("lines").jsonArray.map { it.jsonPrimitive.content }, ledger.textLines())
        }
    }

    @Test
    fun summary() {
        val vectors = load("summary")
        val calculations: List<Calculation> =
            Json.decodeFromJsonElement(vectors.getValue("calculations"))

        fun assertTotals(message: String, expected: JsonElement?, actual: Indicators) {
            val totals = expected!!.jsonObject
            assertEquals("$message amount", totals.number("amount"), actual.amount, 0.0)
            assertEquals("$message sostenimiento", totals.number("sostenimiento"), actual.sostenimiento, 0.0)
            assertEquals("$message envio", totals.number("envio_21"), actual.envio21, 0.0)
            assertEquals("$message fondo", totals.number("fondo_local"), actual.fondoLocal, 0.0)
        }

        for (month in vectors.list("months")) {
            val yearMonth = YearMonth.of(month.number("year").toInt(), month.number("month").toInt())
            assertEquals(
                "ids $yearMonth",
                month.getValue("ids").jsonArray.map { it.jsonPrimitive.content },
                calculations.ofMonth(yearMonth).map { it.id },
            )
            assertTotals("$yearMonth", month["totals"], calculations.monthTotals(yearMonth))
        }
        for (selection in vectors.list("selections")) {
            val months = selection.getValue("months").jsonArray.map {
                YearMonth.of(it.jsonArray[0].jsonPrimitive.int, it.jsonArray[1].jsonPrimitive.int)
            }
            assertTotals("sum $months", selection["sum"], calculations.sumMonthTotals(months))
            assertTotals("average $months", selection["average"], calculations.averageTotals(months))
            assertTotals("general $months", selection["general"], calculations.generalTotals(months))
        }
    }
}
