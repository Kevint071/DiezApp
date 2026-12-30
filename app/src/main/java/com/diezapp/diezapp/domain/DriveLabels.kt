package com.diezapp.diezapp.domain

/** La frecuencia en la celda: `1d 2h 30min`. */
fun formatInterval(seconds: Int?): String {
    if (seconds == null || seconds == 0) return "Sin configurar"
    val parts = listOf(seconds / 86400 to "d", seconds % 86400 / 3600 to "h", seconds % 3600 / 60 to "min")
    return parts.filter { it.first != 0 }.joinToString(" ") { "${it.first}${it.second}" }.ifEmpty { "Sin configurar" }
}
