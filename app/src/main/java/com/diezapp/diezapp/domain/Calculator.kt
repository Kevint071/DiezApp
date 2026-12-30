package com.diezapp.diezapp.domain

import java.math.BigDecimal
import java.math.RoundingMode

data class Distribution(
    val amount: Double,
    val envio21: Double,
    val restante: Double,
    val fondoLocal: Double,
    val sostenimiento: Double,
)

private val ENVIO_RATE = BigDecimal("0.21")

private fun BigDecimal.roundPeso() = setScale(0, RoundingMode.HALF_UP)

/** Solo se redondean envío y fondo local; restante y sostenimiento son lo que sobra. */
fun calculateDistribution(amount: Double, fundPercentage: Int): Distribution {
    require(amount.isFinite() && amount >= 0) { "amount must be a finite, non-negative number" }
    require(fundPercentage in 0..100) { "fund_percentage must be between 0 and 100" }
    val total = BigDecimal.valueOf(amount)
    val envio = total.multiply(ENVIO_RATE).roundPeso()
    val restante = total - envio
    val fondo = restante.multiply(BigDecimal(fundPercentage)).movePointLeft(2).roundPeso()
    return Distribution(
        amount = amount,
        envio21 = envio.toDouble(),
        restante = restante.toDouble(),
        fondoLocal = fondo.toDouble(),
        sostenimiento = (restante - fondo).toDouble(),
    )
}
