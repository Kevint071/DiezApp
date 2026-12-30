package com.diezapp.diezapp.data

import android.database.sqlite.SQLiteDatabase
import androidx.core.database.getLongOrNull
import androidx.core.database.sqlite.transaction
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.Distribution
import com.diezapp.diezapp.domain.Indicators
import com.diezapp.diezapp.domain.calculateDistribution
import com.diezapp.diezapp.domain.toLocalIso
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/** Un mes del historial en hora local; [month] es null para los cálculos sin fecha válida. */
class CalculationMonth(val month: YearMonth?, val count: Int, val total: Double, internal val where: String)

/** Lo que suma un mes en Detalle Balances. */
class MonthBalance(val month: YearMonth, val count: Int, val totals: Indicators)

/** El historial, del más nuevo al más antiguo. */
class CalculationRepository(private val db: AppDatabase) {
    private val columns = CALCULATION_COLUMNS.joinToString()

    fun list(): List<Calculation> =
        db.sql.select("SELECT $columns FROM calculations ORDER BY sort_index") { it.toCalculation() }

    fun get(id: String): Calculation? =
        db.sql.select("SELECT $columns FROM calculations WHERE id = ?", id) { it.toCalculation() }.firstOrNull()

    /** Los meses con cálculos, del más nuevo al más antiguo; con [range], solo lo de esos días. */
    fun months(range: Pair<LocalDate, LocalDate>? = null): List<CalculationMonth> = buildList {
        val zone = ZoneId.systemDefault()
        val start = range?.let { startOf(it.first) } ?: Long.MIN_VALUE
        var end = range?.let { startOf(it.second.plusDays(1)) } ?: Long.MAX_VALUE
        while (true) {
            val newest = long("SELECT max(moment) FROM calculations WHERE moment >= $start AND moment < $end") ?: break
            val month = YearMonth.from(Instant.ofEpochSecond(newest.floorDiv(1_000_000L)).atZone(zone))
            // Nunca después de `newest`: cada vuelta avanza aunque la zona haga algo raro.
            val from = maxOf(start, minOf(newest, startOf(month.atDay(1))))
            group(month, "moment >= $from AND moment < $end")?.let(::add)
            end = from
        }
        if (range == null) group(null, "moment IS NULL")?.let(::add)
    }

    private fun startOf(day: LocalDate) = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toMicros()

    /** Cuántos cálculos hay entre dos días locales, ambos incluidos, y cuánto suman. */
    fun summary(first: LocalDate, last: LocalDate): Pair<Int, Double> = db.sql.select(
        "SELECT count(*), sum(amount) FROM calculations " +
            "WHERE moment >= ${startOf(first)} AND moment < ${startOf(last.plusDays(1))}",
    ) { it.getInt(0) to it.getDouble(1) }.single()

    private fun group(month: YearMonth?, where: String): CalculationMonth? =
        db.sql.select("SELECT count(*), sum(amount) FROM calculations WHERE $where") {
            CalculationMonth(month, it.getInt(0), it.getDouble(1), where)
        }.single().takeIf { it.count > 0 }

    /** Un trozo de [month], del más nuevo al más antiguo; sin [limit], el mes entero. */
    fun ofMonth(month: CalculationMonth, offset: Int = 0, limit: Int = month.count): List<Calculation> =
        db.sql.select(
            "SELECT $columns FROM calculations WHERE ${month.where} " +
                "ORDER BY moment DESC, sort_index LIMIT $limit OFFSET $offset",
        ) { it.toCalculation() }

    fun balance(month: YearMonth): MonthBalance = db.sql.select(
        "SELECT count(*), sum(amount), sum(sostenimiento), sum(envio_21), sum(fondo_local) " +
            "FROM calculations WHERE ${inOriginalZone(month)}",
    ) {
        MonthBalance(
            month,
            it.getInt(0),
            Indicators(it.getDouble(1), it.getDouble(2), it.getDouble(3), it.getDouble(4)),
        )
    }.single()

    /** Los cálculos de [balance], del más antiguo al más nuevo según el orden guardado. */
    fun balanceRows(month: YearMonth): List<Calculation> = db.sql.select(
        "SELECT $columns FROM calculations WHERE ${inOriginalZone(month)} ORDER BY sort_index DESC, rowid DESC",
    ) { it.toCalculation() }

    /**
     * A propósito con la zona ORIGINAL de la fecha, no la local (el historial sí usa la local): es el
     * mes escrito en el texto. El rango de `moment`, con las 18 h que puede desviarse una zona, solo
     * está para que SQLite use el índice.
     */
    private fun inOriginalZone(month: YearMonth): String {
        fun startOf(month: YearMonth) = month.atDay(1).atStartOfDay(ZoneOffset.UTC)
        val from = startOf(month).minusHours(18).toInstant().toMicros()
        val until = startOf(month.plusMonths(1)).plusHours(18).toInstant().toMicros()
        return "moment >= $from AND moment < $until AND substr(created_at, 1, 7) = '$month'"
    }

    private fun long(query: String): Long? =
        db.sql.select(query) { it.getLongOrNull(0) }.firstOrNull()

    /** [onRows] recibe cuántos van guardados. */
    fun replaceAll(calculations: List<Calculation>, onRows: (Int) -> Unit = {}) = db.sql.transaction {
        delete("calculations", null, null)
        insertAll(calculations, 0, onRows)
    }

    /** Los pone al final, sin tocar los que ya están. */
    fun addAll(calculations: List<Calculation>, onRows: (Int) -> Unit = {}) = db.sql.transaction {
        insertAll(calculations, (long("SELECT max(sort_index) FROM calculations") ?: -1) + 1, onRows)
    }

    private fun SQLiteDatabase.insertAll(calculations: List<Calculation>, first: Long, onRows: (Int) -> Unit) {
        // Entender las fechas es de lo más lento: se reparte entre los núcleos.
        val moments = calculations.parallelStream().map { momentOf(it.createdAt) }.toArray()
        insertAll("calculations", calculations, onRows) { index, calculation ->
            calculation.toRow(first + index, moments[index] as Long?)
        }
    }

    private fun Calculation.toRow(index: Long, moment: Long?) = toValues().apply {
        put("sort_index", index)
        put("moment", moment)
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
        val moment = createdAt.toInstant().toMicros()
        db.sql.transaction { insertOrThrow("calculations", null, calculation.toRow(makeRoom(moment), moment)) }
        return calculation
    }

    /** El `sort_index` libre justo antes del primer cálculo que no sea posterior a [moment]. */
    private fun SQLiteDatabase.makeRoom(moment: Long): Long {
        val next = long("SELECT min(sort_index) FROM calculations WHERE moment <= $moment")
            ?: return (long("SELECT max(sort_index) FROM calculations") ?: -1) + 1
        // Lo normal es que vaya el primero: baja de él (hasta negativo) sin mover a los demás.
        if (next == long("SELECT min(sort_index) FROM calculations")) return next - 1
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
