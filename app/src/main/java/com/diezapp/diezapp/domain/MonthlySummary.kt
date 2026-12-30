package com.diezapp.diezapp.domain

import java.time.YearMonth

data class Indicators(
    val amount: Double = 0.0,
    val sostenimiento: Double = 0.0,
    val envio21: Double = 0.0,
    val fondoLocal: Double = 0.0,
) {
    operator fun plus(other: Indicators) = Indicators(
        amount + other.amount,
        sostenimiento + other.sostenimiento,
        envio21 + other.envio21,
        fondoLocal + other.fondoLocal,
    )

    operator fun div(count: Int) =
        Indicators(amount / count, sostenimiento / count, envio21 / count, fondoLocal / count)
}

/** Por fecha, porque una copia importada puede venir en otro orden. Sin fecha válida, al final. */
fun List<Calculation>.newestFirst(): List<Calculation> =
    // La fecha se interpreta una vez por cálculo, no en cada comparación.
    map { it to parseDateTime(it.createdAt)?.toInstant() }.sortedByDescending { it.second }.map { it.first }

/** Los cálculos de un mes, del más antiguo al más nuevo según el orden guardado. */
fun List<Calculation>.ofMonth(month: YearMonth): List<Calculation> =
    // A propósito con la zona ORIGINAL de la fecha, no la local (el historial sí usa la local).
    filter { calculation -> parseDateTime(calculation.createdAt)?.let { YearMonth.from(it) } == month }
        .asReversed()

fun List<Calculation>.monthTotals(month: YearMonth): Indicators =
    ofMonth(month).fold(Indicators()) { total, it ->
        total + Indicators(it.amount, it.sostenimiento, it.envio21, it.fondoLocal)
    }

fun List<Calculation>.sumMonthTotals(months: List<YearMonth>): Indicators =
    months.fold(Indicators()) { total, month -> total + monthTotals(month) }

fun List<Calculation>.averageTotals(months: List<YearMonth>): Indicators =
    if (months.isEmpty()) Indicators() else sumMonthTotals(months) / months.size

/** Promedio de todo, salvo el fondo local, que es la suma. */
fun List<Calculation>.generalTotals(months: List<YearMonth>): Indicators =
    averageTotals(months).copy(fondoLocal = sumMonthTotals(months).fondoLocal)
