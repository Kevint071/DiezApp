package com.diezapp.diezapp.data

import androidx.core.database.getStringOrNull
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
    fun load(): ConflictSet<T> {
        // A trozos: Android no puede leer de una vez una fila de más de 2 MB.
        val payload = generateSequence(1) { it + CHUNK }.map { start ->
            db.sql.select("SELECT substr(payload, $start, $CHUNK) FROM pending_conflicts WHERE kind = ?", kind) {
                it.getStringOrNull(0)
            }.firstOrNull()
        }.takeWhile { !it.isNullOrEmpty() }.joinToString("")
        if (payload.isEmpty()) return ConflictSet()
        return runCatching { json.decodeFromString(serializer, payload) }.getOrDefault(ConflictSet())
    }

    /** Sin conflictos no queda nada pendiente. */
    fun save(pending: ConflictSet<T>) {
        if (pending.conflicts.isEmpty()) return clear()
        db.sql.execSQL(
            "INSERT OR REPLACE INTO pending_conflicts (kind, payload) VALUES (?, ?)",
            arrayOf(kind, json.encodeToString(serializer, pending)),
        )
    }

    fun clear() {
        db.sql.delete("pending_conflicts", "kind = ?", arrayOf(kind))
    }

    fun count(): Int = load().conflicts.size

    companion object {
        fun calculations(db: AppDatabase) =
            ConflictStore(db, "calculations", ConflictSet.serializer(Calculation.serializer()))

        fun notes(db: AppDatabase) =
            ConflictStore(db, "notes", ConflictSet.serializer(Note.serializer()))
    }
}
