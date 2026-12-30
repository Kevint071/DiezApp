package com.diezapp.diezapp.domain

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale

private val ISO_SECONDS = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss", Locale.US)
private val ISO_OFFSET = DateTimeFormatter.ofPattern("xxx", Locale.US)

private fun <T> tryParse(parse: () -> T): T? = try {
    parse()
} catch (_: DateTimeParseException) {
    null
}

/** Fecha guardada: ISO con o sin zona (se asume la local), solo fecha o `Z`. Null si no es una fecha. */
fun parseDateTime(value: String): OffsetDateTime? =
    // Los años de Python; fuera de ellos java.time lanza al cambiar de zona.
    parseAnyYear(value)?.takeIf { it.year in 1..9999 }

private fun parseAnyYear(value: String): OffsetDateTime? {
    val iso = if (value.length > 10 && value[10] == ' ') value.replaceRange(10, 11, "T") else value
    tryParse { OffsetDateTime.parse(iso) }?.let { return it }
    val local = tryParse { LocalDateTime.parse(iso) }
        ?: tryParse { LocalDate.parse(iso) }?.atStartOfDay()
        ?: return null
    return local.atZone(ZoneId.systemDefault()).toOffsetDateTime()
}

fun OffsetDateTime.inLocalZone(): OffsetDateTime =
    atZoneSameInstant(ZoneId.systemDefault()).toOffsetDateTime()

/** Como `datetime.isoformat()` de Python: microsegundos solo si los hay y `+00:00` en vez de `Z`. */
fun OffsetDateTime.isoFormat(): String {
    val micros = nano / 1000
    val fraction = if (micros == 0) "" else "." + micros.toString().padStart(6, '0')
    return ISO_SECONDS.format(this) + fraction + ISO_OFFSET.format(this)
}

/** El formato en que se guardan las fechas. */
fun OffsetDateTime.toLocalIso(): String = inLocalZone().isoFormat()

private val MONTHS_SHORT =
    listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
private val MONTHS_LONG = listOf(
    "enero", "febrero", "marzo", "abril", "mayo", "junio",
    "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
)
private val WEEKDAYS_SHORT = listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")

/** "hace X". Aproximado a propósito: la fecha completa ya da la exactitud. */
fun relativeLabel(value: OffsetDateTime, now: OffsetDateTime = OffsetDateTime.now()): String {
    val elapsed = Duration.between(value, now)
    if (elapsed < Duration.ofMinutes(1)) return "hace un momento"
    if (elapsed < Duration.ofHours(1)) return "hace ${elapsed.toMinutes()} min"
    if (elapsed < Duration.ofDays(1)) return "hace ${elapsed.toHours()} h"
    val days = ChronoUnit.DAYS.between(value.toLocalDate(), now.toLocalDate())
    return when {
        days == 1L -> "ayer"
        days < 7 -> "hace $days días"
        days < 30 -> maxOf(1, days / 7).let { if (it == 1L) "hace 1 semana" else "hace $it semanas" }
        days < 365 -> maxOf(1, days / 30).let { if (it == 1L) "hace 1 mes" else "hace $it meses" }
        else -> maxOf(1, days / 365).let { if (it == 1L) "hace 1 año" else "hace $it años" }
    }
}

/** El encabezado de sección al que pertenece una fecha. */
fun periodLabel(value: OffsetDateTime, now: OffsetDateTime = OffsetDateTime.now()): String {
    val today = now.toLocalDate()
    val day = value.toLocalDate()
    val month = MONTHS_LONG[day.monthValue - 1].replaceFirstChar { it.uppercaseChar() }
    return when {
        day == today -> "Hoy"
        day == today.minusDays(1) -> "Ayer"
        ChronoUnit.DAYS.between(day, today) < 7 -> "Esta semana"
        day.year == today.year && day.month == today.month -> "Este mes"
        day.year == today.year -> month
        else -> "$month ${day.year}"
    }
}

/** `mié 11 feb` */
fun shortDate(value: OffsetDateTime): String =
    "${WEEKDAYS_SHORT[value.dayOfWeek.value - 1]} ${value.dayOfMonth} ${MONTHS_SHORT[value.monthValue - 1]}"

/** `11 de febrero de 2026` */
fun fullDate(value: OffsetDateTime): String =
    "${value.dayOfMonth} de ${MONTHS_LONG[value.monthValue - 1]} de ${value.year}"

fun clock(value: OffsetDateTime): String = CLOCK.format(value)

private val CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
private val TWELVE_HOURS = DateTimeFormatter.ofPattern("dd/MM/uuuu hh:mm a", Locale.US)
private val TWENTY_FOUR_HOURS = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm", Locale.US)

private fun localOrNull(value: String) = parseDateTime(value)?.inLocalZone()

/** Fecha en el PDF. */
fun pdfDate(value: String): String {
    localOrNull(value)?.let { return TWELVE_HOURS.format(it) }
    val parts = value.split("-")
    return if (parts.size >= 3) "${parts[2]}/${parts[1]}/${parts[0]}" else value
}

/** Fecha en la tarjeta de una nota. */
fun noteDate(value: String): String = localOrNull(value)?.let(TWELVE_HOURS::format) ?: value

/** Fecha en la pantalla de conflictos. */
fun conflictDate(value: String): String = localOrNull(value)?.let(TWENTY_FOUR_HOURS::format) ?: "Sin fecha"
