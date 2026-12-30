package com.diezapp.diezapp.data

import androidx.core.database.sqlite.transaction
import com.diezapp.diezapp.domain.Note
import com.diezapp.diezapp.domain.toLocalIso
import java.time.OffsetDateTime
import java.util.UUID

/** Las notas, en el orden en que las puso el usuario; las nuevas y las recién editadas van primero. */
class NoteRepository(private val db: AppDatabase) {
    private val columns = NOTE_COLUMNS.joinToString()

    fun list(): List<Note> =
        db.sql.select("SELECT $columns FROM notes ORDER BY sort_index") { it.toNote() }

    fun get(id: String): Note? =
        db.sql.select("SELECT $columns FROM notes WHERE id = ?", id) { it.toNote() }.firstOrNull()

    fun replaceAll(notes: List<Note>) = db.sql.transaction {
        delete("notes", null, null)
        notes.forEachIndexed { index, note ->
            insertOrThrow("notes", null, note.toValues().apply { put("sort_index", index) })
        }
    }

    fun add(content: String, title: String = "", format: String? = null): Note {
        val note = Note(
            id = UUID.randomUUID().toString(),
            title = title,
            content = content,
            createdAt = OffsetDateTime.now().toLocalIso(),
            format = format,
        )
        db.sql.transaction { replaceAll(listOf(note) + list()) }
        return note
    }

    /** Escribe solo esa nota (el editor guarda en cada tecla); null si ya no existe. */
    fun update(id: String, edit: (Note) -> Note): Note? {
        val current = get(id) ?: return null
        val updated = edit(current).copy(updatedAt = OffsetDateTime.now().toLocalIso())
        db.sql.transaction {
            update("notes", updated.toValues(), "id = ?", arrayOf(id))
            // El editor guarda en cada tecla: solo se reordena si aún no está arriba.
            val first = select("SELECT id FROM notes ORDER BY sort_index LIMIT 1") { it.getString(0) }
            if (first.firstOrNull() != id) move(id, 0)
        }
        return updated
    }

    /** Devuelve cuántas había. */
    fun delete(ids: Set<String>): Int = db.sql.transaction {
        ids.sumOf { delete("notes", "id = ?", arrayOf(it)) }
    }

    /** Pintar no es editar: `updated_at` no cambia. */
    fun setColor(ids: Set<String>, color: String?) = db.sql.transaction {
        replaceAll(list().map { if (it.id in ids) it.copy(color = color) else it })
    }

    fun move(id: String, newIndex: Int) = db.sql.transaction {
        val notes = list().toMutableList()
        val index = notes.indexOfFirst { it.id == id }
        if (index >= 0) {
            val note = notes.removeAt(index)
            notes.add(newIndex.coerceIn(0, notes.size), note)
            replaceAll(notes)
        }
    }
}
