package com.diezapp.diezapp.domain

import com.diezapp.diezapp.data.MIN_BACKUP_INTERVAL

/** La frecuencia en la celda: `1d 2h 30min`. */
fun formatInterval(seconds: Int?): String {
    if (seconds == null || seconds == 0) return "Sin configurar"
    val parts = listOf(seconds / 86400 to "d", seconds % 86400 / 3600 to "h", seconds % 3600 / 60 to "min")
    return parts.filter { it.first != 0 }.joinToString(" ") { "${it.first}${it.second}" }.ifEmpty { "Sin configurar" }
}

/** Lo escrito en el diálogo de frecuencia: los segundos, o el mensaje de por qué no vale. */
fun parseInterval(days: String, hours: String, minutes: String): Pair<Int?, String?> {
    val values = listOf(days, hours, minutes).map {
        if (it.isEmpty()) 0 else it.trim().toIntOrNull() ?: return null to "Ingresa valores numéricos válidos"
    }
    val (d, h, m) = values
    if (d !in 0..365) return null to "Los días deben ser entre 0 y 365"
    if (h !in 0..23) return null to "Las horas deben ser entre 0 y 23"
    if (m !in 0..59) return null to "Los minutos deben ser entre 0 y 59"
    val total = d * 86400 + h * 3600 + m * 60
    if (total <= 0) return null to "La frecuencia debe ser mayor a 0"
    if (total < MIN_BACKUP_INTERVAL) return null to "La frecuencia mínima es de 8 horas"
    return total to null
}
