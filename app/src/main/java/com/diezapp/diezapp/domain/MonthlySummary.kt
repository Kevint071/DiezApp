package com.diezapp.diezapp.domain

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

/** De los totales de cada mes: promedio de todo, salvo el fondo local, que es la suma. */
fun generalTotals(months: List<Indicators>): Indicators {
    if (months.isEmpty()) return Indicators()
    val sum = months.fold(Indicators(), Indicators::plus)
    return (sum / months.size).copy(fondoLocal = sum.fondoLocal)
}
