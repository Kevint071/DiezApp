package com.diezapp.diezapp.data

import android.database.sqlite.SQLiteDatabase
import androidx.core.database.getLongOrNull
import androidx.core.database.getStringOrNull
import androidx.core.database.sqlite.transaction
import com.diezapp.diezapp.domain.Note
import com.diezapp.diezapp.domain.NoteCard
import com.diezapp.diezapp.domain.TextSearch
import com.diezapp.diezapp.domain.notePreview
import com.diezapp.diezapp.domain.toLocalIso
import java.time.OffsetDateTime
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/** Las notas, en el orden en que las puso el usuario; las nuevas y las recién editadas van primero. */
class NoteRepository(private val db: AppDatabase) {
    private val columns = NOTE_COLUMNS.joinToString()
    private val cardColumns = NOTE_CARD_COLUMNS.joinToString()

    fun list(): List<Note> =
        db.sql.select("SELECT $columns FROM notes ORDER BY sort_index") { it.toNote() }

    fun get(id: String): Note? =
        db.sql.select("SELECT $columns FROM notes WHERE id = ?", id) { it.toNote() }.firstOrNull()

    /** Lo mismo que [list], pero solo con lo que se ve en la lista. */
    fun cards(): List<NoteCard> =
        db.sql.select("SELECT $cardColumns FROM notes ORDER BY sort_index") { it.toNoteCard() }

    fun preview(id: String): String = db.sql.select("SELECT content, format FROM notes WHERE id = ?", id) {
        notePreview(it.getStringOrNull(0).orEmpty(), it.getStringOrNull(1))
    }.firstOrNull().orEmpty()

    /**
     * Guardar una nota deja su `preview` en null; se calcula aquí y no en cada tecla. Con muchas
     * pendientes tarda: va fuera del hilo principal, y [onRow] puede lanzar para dejarlo a medias.
     */
    fun fillPreviews(onRow: () -> Unit = {}) =
        db.sql.select("SELECT id FROM notes WHERE preview IS NULL") { it.getString(0) }.forEach { id ->
            onRow()
            // Una transacción por nota, para no hacer esperar a quien quiera guardar.
            db.sql.transaction {
                execSQL("UPDATE notes SET preview = ? WHERE id = ?", arrayOf(preview(id), id))
            }
        }

    /**
     * Los ids de las notas con [query] en el título o el contenido (ver [TextSearch]). Lee todos
     * los textos: también fuera del hilo principal, y [onRow] también puede lanzar.
     */
    fun search(query: String, onRow: () -> Unit = {}): Set<String> {
        val search = TextSearch(query)
        // En Kotlin y no con LIKE, que no sabe que «Á» y «a» son la misma letra.
        return db.sql.select("SELECT id, title, content FROM notes") { row ->
            onRow()
            row.getString(0).takeIf {
                (1..2).any { column -> search.matches(row.getStringOrNull(column).orEmpty()) }
            }
        }.filterNotNull().toSet()
    }

    /** [onRows] recibe cuántas van guardadas. */
    fun replaceAll(notes: List<Note>, onRows: (Int) -> Unit = {}) = db.sql.transaction {
        delete("notes", null, null)
        insertAll(notes, 0, onRows)
    }

    /** Las pone al final, sin tocar las que ya están. */
    fun addAll(notes: List<Note>, onRows: (Int) -> Unit = {}) = db.sql.transaction {
        val last = select("SELECT max(sort_index) FROM notes") { it.getLongOrNull(0) }.single() ?: -1
        insertAll(notes, last + 1, onRows)
    }

    private fun SQLiteDatabase.insertAll(notes: List<Note>, first: Long, onRows: (Int) -> Unit) =
        insertAll("notes", notes, onRows) { index, note ->
            note.toValues().apply { put("sort_index", first + index) }
        }

    fun add(content: String, title: String = "", format: String? = null): Note {
        val note = Note(
            id = UUID.randomUUID().toString(),
            title = title,
            content = content,
            createdAt = OffsetDateTime.now().toLocalIso(),
            format = format,
        )
        db.sql.transaction {
            // Baja de la primera (hasta negativo) sin mover a las demás.
            val first = select("SELECT min(sort_index) FROM notes") { it.getLongOrNull(0) }.single() ?: 1
            insertOrThrow("notes", null, note.toValues().apply { put("sort_index", first - 1) })
        }
        return note
    }

    /** Escribe solo esa nota (el editor guarda en cada tecla); null si ya no existe. */
    fun update(id: String, edit: (Note) -> Note): Note? {
        val current = get(id) ?: return null
        val updated = edit(current).copy(updatedAt = OffsetDateTime.now().toLocalIso())
        db.sql.transaction {
            update("notes", updated.toValues().apply { putNull("preview") }, "id = ?", arrayOf(id))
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
        ids.forEach { execSQL("UPDATE notes SET color = ? WHERE id = ?", arrayOf(color, it)) }
    }

    fun move(id: String, newIndex: Int) = db.sql.transaction {
        val order = select("SELECT id, sort_index FROM notes ORDER BY sort_index") {
            it.getString(0) to it.getLong(1)
        }
        val from = order.indexOfFirst { it.first == id }
        if (from < 0) return@transaction
        val to = newIndex.coerceIn(0, order.lastIndex)
        fun place(note: String, index: Long) =
            execSQL("UPDATE notes SET sort_index = ? WHERE id = ?", arrayOf<Any>(index, note))
        when (to) {
            from -> Unit
            // A una punta va sin mover a las demás.
            0 -> place(id, order.first().second - 1)
            order.lastIndex -> place(id, order.last().second + 1)
            // En medio, las que hay entre los dos sitios se corren uno.
            else -> {
                val moved = order.map { it.first }.toMutableList().apply { add(to, removeAt(from)) }
                for (i in min(from, to)..max(from, to)) place(moved[i], order[i].second)
            }
        }
    }
}
