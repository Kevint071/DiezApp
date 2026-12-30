package com.diezapp.diezapp.data

import android.database.Cursor
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import java.io.Closeable
import java.io.File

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
        } catch (error: RuntimeException) {
            sql.close()
            throw error
        }
    }

    private fun createSchema() {
        listOf(
            "schema_version (version INTEGER NOT NULL)",
            "calculations (id TEXT PRIMARY KEY, created_at TEXT, amount REAL, envio_21 REAL, " +
                "restante REAL, fondo_local REAL, sostenimiento REAL, fund_percentage INTEGER, " +
                "updated_at TEXT, sort_index INTEGER)",
            "notes (id TEXT PRIMARY KEY, title TEXT, content TEXT, created_at TEXT, " +
                "updated_at TEXT, sort_index INTEGER, format TEXT, color TEXT)",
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

    fun getSetting(key: String): String? =
        sql.select("SELECT value FROM settings WHERE key = ?", key) { it.getString(0) }.firstOrNull()

    fun setSetting(key: String, value: String) {
        // El SQLite de Android 7 no tiene ON CONFLICT DO UPDATE.
        sql.execSQL("INSERT OR REPLACE INTO settings (key, value) VALUES (?, ?)", arrayOf(key, value))
    }

    override fun close() = sql.close()
}
