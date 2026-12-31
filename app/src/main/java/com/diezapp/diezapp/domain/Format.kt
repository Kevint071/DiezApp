package com.diezapp.diezapp.domain

import java.math.BigDecimal
import java.math.RoundingMode

internal fun groupThousands(digits: String): String =
    digits.reversed().chunked(3).joinToString(".").reversed()

/** Sin decimales y redondeando el .5 al par, como `f"{v:,.0f}"` de Python (incluido el `$-0`). */
fun formatCurrency(value: Double): String {
    if (!value.isFinite()) return "$$value"
    val digits = BigDecimal(value).setScale(0, RoundingMode.HALF_EVEN).abs().toPlainString()
    val sign = if (value.toRawBits() < 0) "-" else ""
    return "$$sign${groupThousands(digits)}"
}

/** Miles con puntos, truncando los decimales (campo de monto al editar un cálculo). */
fun formatThousands(value: Double): String {
    if (!value.isFinite()) return value.toString()
    val whole = BigDecimal(value).setScale(0, RoundingMode.DOWN).toBigInteger()
    val sign = if (whole.signum() < 0) "-" else ""
    return sign + groupThousands(whole.abs().toString())
}

/** El campo de la calculadora mientras se escribe: solo cifras, con puntos de miles. */
fun formatTypedAmount(text: String): String = groupThousands(text.filter(Char::isDigit))

fun parseAmount(text: String?): Double? =
    text.orEmpty().mapNotNull { it.digitToIntOrNull() }.joinToString("").toDoubleOrNull()

fun formatBytes(size: String?): String {
    val bytes = size?.trim()?.toLongOrNull() ?: return "Tamaño desconocido"
    fun inUnits(unit: Long) = BigDecimal(bytes / unit.toDouble()).setScale(1, RoundingMode.HALF_EVEN)
        .toPlainString().replace('.', ',')
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1L shl 20 -> "${maxOf(1, bytes / 1024)} KB"
        bytes < 1L shl 30 -> "${inUnits(1L shl 20)} MB"
        // «15 GB», como lo escribe Google, y no «15,0 GB».
        bytes < 1L shl 40 -> "${inUnits(1L shl 30).removeSuffix(",0")} GB"
        else -> "${inUnits(1L shl 40).removeSuffix(",0")} TB"
    }
}
