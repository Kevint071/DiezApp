package com.diezapp.diezapp.data

import android.database.sqlite.SQLiteDatabase
import androidx.core.database.getStringOrNull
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
    private val columns = CALCULATION_COLUMNS.joinToString()

    fun list(): List<Calculation> =
        db.sql.select("SELECT $columns FROM calculations ORDER BY sort_index") { it.toCalculation() }

    fun get(id: String): Calculation? =
        db.sql.select("SELECT $columns FROM calculations WHERE id = ?", id) { it.toCalculation() }.firstOrNull()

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
            val index = makeRoom(createdAt)
            insertOrThrow("calculations", null, calculation.toValues().apply { put("sort_index", index) })
        }
        return calculation
    }

    /** El `sort_index` libre justo antes del primer cálculo que no sea posterior a [createdAt]. */
    private fun SQLiteDatabase.makeRoom(createdAt: OffsetDateTime): Long {
        var previous: Long? = null
        val next = rawQuery("SELECT sort_index, created_at FROM calculations ORDER BY sort_index", null).use {
            while (it.moveToNext()) {
                val date = it.getStringOrNull(1)?.let(::parseDateTime)
                if (date?.isAfter(createdAt) == false) return@use it.getLong(0)
                previous = it.getLong(0)
            }
            null
        }
        if (next == null) return (previous ?: -1) + 1
        // Lo normal es que vaya el primero: baja de él (hasta negativo) sin mover a los demás.
        if (previous == null) return next - 1
        execSQL("UPDATE calculations SET sort_index = sort_index + 1 WHERE sort_index >= ?", arrayOf(next))
        return next
    }

    /** Recalcula con el porcentaje con el que se guardó; null si ya no existe. */
    fun update(id: String, amount: Double): Calculation? {
        val current = get(id) ?: return null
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
