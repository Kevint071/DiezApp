package com.diezapp.diezapp.data

import androidx.core.database.getStringOrNull
import androidx.core.database.sqlite.transaction
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.ConflictSet
import com.diezapp.diezapp.domain.Note
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    // Un REAL infinito es válido en SQLite y en json.dumps.
    allowSpecialFloatingPointValues = true
}

/** En caracteres, de hasta 4 bytes. */
private const val CHUNK = 400_000

/** Los conflictos de importación pendientes de un tipo. */
class ConflictStore<T> private constructor(
    private val db: AppDatabase,
    private val kind: String,
    private val serializer: KSerializer<ConflictSet<T>>,
) {
    /** La fila con solo el número: el bloque lleva también todo lo nuevo, y leerlo para contar congela. */
    private val countKind = "$kind:count"

    fun load(): ConflictSet<T> {
        // A trozos: Android no puede leer de una vez una fila de más de 2 MB.
        val payload = generateSequence(1) { it + CHUNK }.map { start ->
            db.sql.select("SELECT substr(payload, $start, $CHUNK) FROM pending_conflicts WHERE kind = ?", kind) {
                it.getStringOrNull(0)
            }.firstOrNull()
        }.takeWhile { !it.isNullOrEmpty() }.joinToString("")
        if (payload.isEmpty()) return ConflictSet()
        return runCatching { json.decodeFromString(serializer, payload) }.getOrElse {
            // Lo que no se puede leer tampoco cuenta.
            db.sql.delete("pending_conflicts", "kind = ?", arrayOf(countKind))
            ConflictSet()
        }
    }

    /** Sin conflictos no queda nada pendiente. */
    fun save(pending: ConflictSet<T>) {
        if (pending.conflicts.isEmpty()) return clear()
        val rows = listOf(kind to json.encodeToString(serializer, pending), countKind to "${pending.conflicts.size}")
        db.sql.transaction {
            rows.forEach { (row, value) ->
                execSQL("INSERT OR REPLACE INTO pending_conflicts (kind, payload) VALUES (?, ?)", arrayOf(row, value))
            }
        }
    }

    fun clear() {
        db.sql.delete("pending_conflicts", "kind IN (?, ?)", arrayOf(kind, countKind))
    }

    /** Sin la fila del número (pendientes de una versión anterior) se cuentan leyendo el bloque. */
    fun count(): Int = db.sql.select("SELECT payload FROM pending_conflicts WHERE kind = ?", countKind) {
        it.getInt(0)
    }.firstOrNull() ?: load().conflicts.size

    companion object {
        fun calculations(db: AppDatabase) =
            ConflictStore(db, "calculations", ConflictSet.serializer(Calculation.serializer()))

        fun notes(db: AppDatabase) =
            ConflictStore(db, "notes", ConflictSet.serializer(Note.serializer()))
    }
}
