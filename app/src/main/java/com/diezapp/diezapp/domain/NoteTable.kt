package com.diezapp.diezapp.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.math.abs

/*
 * La tabla con fecha que una nota puede incrustar. En el Delta es
 * {"insert":{"ledger":"<json>"}} con {"date":"15/11/2026","rows":[{"description","value"}]}.
 * Una fila {"date"} separa las siguientes; el total suma todos los valores.
 */
const val LEDGER = "ledger"

sealed interface LedgerRow {
    data class Entry(val description: String, val value: String) : LedgerRow
    data class Date(val date: String) : LedgerRow
}

data class Ledger(val date: String = "", val rows: List<LedgerRow> = emptyList())

/** La "verdad" de Python, para leer JSON escrito por la app vieja. */
internal fun JsonElement?.isTruthy(): Boolean = when (this) {
    null, JsonNull -> false
    is JsonPrimitive ->
        if (isString) content.isNotEmpty() else content != "false" && content.toDoubleOrNull() != 0.0
    is JsonObject -> isNotEmpty()
    is JsonArray -> isNotEmpty()
}

private fun JsonElement?.textOrEmpty(): String = when {
    !isTruthy() -> ""
    this is JsonPrimitive -> content
    else -> toString()
}

internal fun parseJsonOrNull(raw: String): JsonElement? =
    runCatching { Json.parseToJsonElement(raw) }.getOrNull()

/** Acepta el JSON como texto o ya decodificado; lo que no se entiende queda vacío. */
fun parseLedger(raw: JsonElement?): Ledger {
    val data = if (raw is JsonPrimitive && raw.isString) parseJsonOrNull(raw.content) else raw
    if (data !is JsonObject) return Ledger()
    val rows = (data["rows"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().map { row ->
        if ("date" in row) {
            LedgerRow.Date(row["date"].textOrEmpty())
        } else {
            LedgerRow.Entry(row["description"].textOrEmpty(), row["value"].textOrEmpty())
        }
    }
    return Ledger(data["date"].textOrEmpty(), rows)
}

fun parseLedger(raw: String): Ledger = parseLedger(JsonPrimitive(raw))

private fun Char.isBlankSpace() = isWhitespace() || Character.isSpaceChar(this)

/** El JSON que se guarda, con las claves en el orden de `ledger.dart`. */
fun Ledger.toJson(): String = buildJsonObject {
    put("date", date)
    putJsonArray("rows") {
        for (row in rows) {
            addJsonObject {
                when (row) {
                    is LedgerRow.Date -> put("date", row.date)
                    is LedgerRow.Entry -> {
                        put("description", row.description)
                        put("value", row.value)
                    }
                }
            }
        }
    }
}.toString()

/** Recortada y sin las filas que quedaron vacías. */
fun Ledger.compact(): Ledger {
    fun String.clean() = trim { it.isBlankSpace() }
    val kept = rows.mapNotNull { row ->
        when (row) {
            is LedgerRow.Date -> row.date.clean().takeIf { it.isNotEmpty() }?.let(LedgerRow::Date)
            is LedgerRow.Entry -> LedgerRow.Entry(row.description.clean(), row.value.clean())
                .takeIf { it.description.isNotEmpty() || it.value.isNotEmpty() }
        }
    }
    return Ledger(date.clean(), kept)
}

/** El valor mientras se escribe: "-1.234,56", puntos de miles y hasta dos decimales. */
fun formatTypedValue(raw: String): String {
    val sign = if (raw.trimStart().startsWith("-")) "-" else ""
    val kept = raw.filter { it in '0'..'9' || it == ',' }
    var whole = kept.substringBefore(',').replaceFirst(Regex("^0+(?=\\d)"), "")
    val frac = if (',' in kept) kept.substringAfter(',').replace(",", "").take(2) else null
    if (whole.isEmpty() && frac != null) whole = "0"
    return sign + groupThousands(whole) + (frac?.let { ",$it" } ?: "")
}

/** La fecha mientras se escribe: "dd/mm/aaaa". */
fun formatTypedDate(old: String, new: String): String {
    val digits = new.filter { it in '0'..'9' }.take(8)
    return buildString {
        digits.forEachIndexed { index, digit ->
            if (index == 2 || index == 4) append('/')
            append(digit)
        }
        // La barra sale en cuanto el día o el mes están completos (no al borrar).
        if (new.length >= old.length && (digits.length == 2 || digits.length == 4)) append('/')
    }
}

/** "1.234,5" -> 123450; null si está vacío o no es un número. */
fun parseCents(text: String): Long? {
    var s = text.filterNot { it.isBlankSpace() }.replace("$", "").replace(".", "")
    val negative = s.startsWith("-")
    if (negative) s = s.substring(1)
    val whole = s.substringBefore(',')
    val frac = s.substringAfter(',', "")
    if (whole.isEmpty() && frac.isEmpty()) return null
    // Más de 15 cifras no cabe en un Long en centavos.
    if (whole.length > 15 || frac.length > 2) return null
    if (!whole.all(Char::isDigit) || !frac.all(Char::isDigit)) return null
    val cents = whole.ifEmpty { "0" }.toLong() * 100 + frac.padEnd(2, '0').toLong()
    return if (negative) -cents else cents
}

/** 123450 -> "$1.234,50"; las cantidades enteras no llevan decimales. */
fun formatCents(cents: Long): String {
    val sign = if (cents < 0) "-" else ""
    val whole = groupThousands((abs(cents) / 100).toString())
    val frac = abs(cents) % 100
    val decimals = if (frac == 0L) "" else "," + frac.toString().padStart(2, '0')
    return "$sign$$whole$decimals"
}

val Ledger.totalCents: Long
    get() = rows.filterIsInstance<LedgerRow.Entry>().sumOf { parseCents(it.value) ?: 0L }

/** Texto plano para la búsqueda y la vista previa de la lista. */
fun Ledger.textLines(): List<String> = buildList {
    val title = date.trim { it.isBlankSpace() }
    add(if (title.isEmpty()) "Tabla" else "Tabla · $title")
    for (row in rows) {
        when (row) {
            is LedgerRow.Date ->
                row.date.trim { it.isBlankSpace() }.takeIf { it.isNotEmpty() }?.let(::add)
            is LedgerRow.Entry -> {
                val cells = listOf(row.description, row.value)
                    .map { cell -> cell.trim { it.isBlankSpace() } }
                    .filter { it.isNotEmpty() }
                if (cells.isNotEmpty()) add(cells.joinToString(" — "))
            }
        }
    }
    add("Total: ${formatCents(totalCents)}")
}
