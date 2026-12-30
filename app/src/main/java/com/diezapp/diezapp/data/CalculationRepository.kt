package com.diezapp.diezapp.data

import androidx.core.database.sqlite.transaction
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.Distribution
import com.diezapp.diezapp.domain.calculateDistribution
import com.diezapp.diezapp.domain.parseDateTime
import com.diezapp.diezapp.domain.toLocalIso
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

/** El historial, del más nuevo al más antiguo. */
class CalculationRepository(private val db: AppDatabase) {
    fun list(): List<Calculation> = db.sql.select(
        "SELECT ${CALCULATION_COLUMNS.joinToString()} FROM calculations ORDER BY sort_index",
    ) { it.toCalculation() }

    fun replaceAll(calculations: List<Calculation>) = db.sql.transaction {
        delete("calculations", null, null)
        calculations.forEachIndexed { index, calculation ->
            insertOrThrow(
                "calculations",
                null,
                calculation.toValues().apply { put("sort_index", index) },
            )
        }
    }

    /** Con [date] se guarda ese día a la hora actual, en su sitio por fecha. */
    fun add(amount: Double, fundPercentage: Int, date: LocalDate? = null): Calculation {
        val distribution = calculateDistribution(amount, fundPercentage)
        val now = OffsetDateTime.now()
        val createdAt = if (date == null) now else now.with(date)
        val calculation = Calculation(
            id = UUID.randomUUID().toString(),
            createdAt = createdAt.toLocalIso(),
            amount = distribution.amount,
            envio21 = distribution.envio21,
            restante = distribution.restante,
            fondoLocal = distribution.fondoLocal,
            sostenimiento = distribution.sostenimiento,
            fundPercentage = fundPercentage,
        )
        db.sql.transaction {
            val all = list().toMutableList()
            val index = all.indexOfFirst {
                parseDateTime(it.createdAt)?.isAfter(createdAt) == false
            }
            all.add(if (index < 0) all.size else index, calculation)
            replaceAll(all)
        }
        return calculation
    }

    /** Recalcula con el porcentaje con el que se guardó; null si ya no existe. */
    fun update(id: String, amount: Double): Calculation? {
        val current = list().firstOrNull { it.id == id } ?: return null
        val updated = current.with(calculateDistribution(amount, current.fundPercentage))
        db.sql.update("calculations", updated.toValues(), "id = ?", arrayOf(id))
        return updated
    }

    private fun Calculation.with(distribution: Distribution) = copy(
        amount = distribution.amount,
        envio21 = distribution.envio21,
        restante = distribution.restante,
        fondoLocal = distribution.fondoLocal,
        sostenimiento = distribution.sostenimiento,
        updatedAt = OffsetDateTime.now().toLocalIso(),
    )

    fun delete(id: String): Boolean = db.sql.delete("calculations", "id = ?", arrayOf(id)) > 0
}
