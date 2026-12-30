package com.diezapp.diezapp.data

import android.content.ContentValues
import android.database.Cursor
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.getStringOrNull
import androidx.core.database.sqlite.transaction
import com.diezapp.diezapp.domain.parseDateTime
import java.io.Closeable
import java.io.File
import java.time.Instant

private const val SCHEMA_VERSION = 6

/** Sin un manejador propio, Android BORRA el archivo cuando lo ve dañado. */
private val KEEP_FILE = DatabaseErrorHandler { }

/** Abre sin las tablas propias de Android, para que las copias sean iguales a las de Flet. */
internal fun openSqlite(file: File, create: Boolean): SQLiteDatabase {
    var flags = SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS
    if (create) flags = flags or SQLiteDatabase.CREATE_IF_NECESSARY
    return SQLiteDatabase.openDatabase(file.path, null, flags, KEEP_FILE)
}

internal fun <T> SQLiteDatabase.select(
    sql: String,
    vararg args: String,
    map: (Cursor) -> T,
): List<T> = rawQuery(sql, args).use { cursor ->
    buildList { while (cursor.moveToNext()) add(map(cursor)) }
}

internal fun SQLiteDatabase.columnsOf(table: String): Set<String> =
    select("PRAGMA table_info($table)") { it.getString(1) }.toSet()

/** Los parámetros que admite una sentencia en el SQLite de los Android viejos. */
private const val MAX_PARAMETERS = 999

/**
 * Inserta [items] con muchas filas por sentencia: de una en una, 100 mil tardan unas seis veces más.
 * [values] da las mismas columnas para todas, y [onRows] recibe cuántas van.
 */
internal fun <T> SQLiteDatabase.insertAll(
    table: String,
    items: List<T>,
    onRows: (Int) -> Unit = {},
    values: (index: Int, item: T) -> ContentValues,
) {
    if (items.isEmpty()) return
    val columns = values(0, items[0]).keySet().toList()
    val row = columns.joinToString(prefix = "(", postfix = ")") { "?" }
    val size = MAX_PARAMETERS / columns.size
    for (start in items.indices step size) {
        val end = minOf(start + size, items.size)
        val args = (start until end).flatMap { index ->
            val rowValues = values(index, items[index])
            columns.map { rowValues.get(it) }
        }
        execSQL(
            "INSERT INTO $table (${columns.joinToString()}) VALUES " + List(end - start) { row }.joinToString(),
            args.toTypedArray(),
        )
        onRows(end)
    }
}

/** Las columnas de la app Flet; la base local añade `moment` (ver [AppDatabase.fillMoments]). */
internal const val CALCULATIONS_SCHEMA =
    "(id TEXT PRIMARY KEY, created_at TEXT, amount REAL, envio_21 REAL, " +
        "restante REAL, fondo_local REAL, sostenimiento REAL, fund_percentage INTEGER, " +
        "updated_at TEXT, sort_index INTEGER)"

/** Igual con las notas: la base local añade `preview` (ver [NoteRepository.cards]). */
internal const val NOTES_SCHEMA =
    "(id TEXT PRIMARY KEY, title TEXT, content TEXT, created_at TEXT, " +
        "updated_at TEXT, sort_index INTEGER, format TEXT, color TEXT)"

internal fun Instant.toMicros(): Long = epochSecond * 1_000_000 + nano / 1000

/** Una fecha guardada, en microsegundos desde 1970; null si no es una fecha. */
internal fun momentOf(createdAt: String): Long? = parseDateTime(createdAt)?.toInstant()?.toMicros()

/**
 * La base local, con las mismas tablas que `schema.py` de la app Flet. Lanza si el archivo está
 * dañado (y lo deja donde está), para que la UI muestre «Error al iniciar la app».
 */
class AppDatabase(val file: File) : Closeable {
    val sql: SQLiteDatabase

    init {
        file.parentFile?.mkdirs()
        sql = openSqlite(file, create = true)
        try {
            sql.enableWriteAheadLogging()
            sql.execSQL("PRAGMA synchronous = NORMAL")
            createSchema()
            fillMoments()
            addPreviews()
        } catch (error: RuntimeException) {
            sql.close()
            throw error
        }
    }

    private fun createSchema() {
        listOf(
            "schema_version (version INTEGER NOT NULL)",
            "calculations $CALCULATIONS_SCHEMA",
            "notes $NOTES_SCHEMA",
            "settings (key TEXT PRIMARY KEY, value TEXT)",
            "pending_conflicts (kind TEXT PRIMARY KEY, payload TEXT)",
            "gdrive_accounts (id TEXT PRIMARY KEY, google_account_email TEXT, display_label TEXT, " +
                "folder_id TEXT, folder_name TEXT, access_token TEXT, refresh_token TEXT, " +
                "token_expiry_at TEXT, created_at TEXT)",
            "backup_history (id TEXT PRIMARY KEY, started_at TEXT, finished_at TEXT, " +
                "status TEXT, details TEXT)",
        ).forEach { sql.execSQL("CREATE TABLE IF NOT EXISTS $it") }
        sql.execSQL(
            "INSERT INTO schema_version (version) SELECT $SCHEMA_VERSION " +
                "WHERE NOT EXISTS (SELECT 1 FROM schema_version)",
        )
    }

    /**
     * `moment` es `created_at` como número: SQLite no sabe ordenar esos textos, que mezclan zonas.
     * Al abrir se rellena lo que falte; solo quedan en null las filas sin una fecha válida.
     */
    private fun fillMoments() {
        if ("moment" !in sql.columnsOf("calculations")) {
            sql.execSQL("ALTER TABLE calculations ADD COLUMN moment INTEGER")
        }
        sql.execSQL("CREATE INDEX IF NOT EXISTS calculations_moment ON calculations (moment, amount)")
        val missing = sql.select("SELECT rowid, created_at FROM calculations WHERE moment IS NULL") {
            it.getLong(0) to it.getStringOrNull(1)?.let(::momentOf)
        }.filter { it.second != null }
        if (missing.isEmpty()) return
        sql.transaction {
            compileStatement("UPDATE calculations SET moment = ? WHERE rowid = ?").use { update ->
                missing.forEach { (row, moment) ->
                    update.bindLong(1, moment!!)
                    update.bindLong(2, row)
                    update.executeUpdateDelete()
                }
            }
        }
    }

    /** El índice lleva la tarjeta entera: la lista se lee sin pasar por el texto de las notas. */
    private fun addPreviews() {
        if ("preview" !in sql.columnsOf("notes")) sql.execSQL("ALTER TABLE notes ADD COLUMN preview TEXT")
        sql.execSQL(
            "CREATE INDEX IF NOT EXISTS notes_card ON notes " +
                "(sort_index, id, title, preview, created_at, updated_at, color)",
        )
    }

    /** Si hay algún cálculo o alguna nota. */
    fun hasContent(): Boolean =
        sql.select("SELECT EXISTS (SELECT 1 FROM calculations) OR EXISTS (SELECT 1 FROM notes)") { it.getInt(0) == 1 }
            .single()

    fun getSetting(key: String): String? =
        sql.select("SELECT value FROM settings WHERE key = ?", key) { it.getString(0) }.firstOrNull()

    fun setSetting(key: String, value: String) {
        // El SQLite de Android 7 no tiene ON CONFLICT DO UPDATE.
        sql.execSQL("INSERT OR REPLACE INTO settings (key, value) VALUES (?, ?)", arrayOf(key, value))
    }

    override fun close() = sql.close()
}
