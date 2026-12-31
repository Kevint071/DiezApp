package com.diezapp.diezapp.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.Note
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class InvalidBackupException(cause: Throwable) :
    IllegalArgumentException("Archivo de respaldo inválido", cause)

private val SNAPSHOT_NAME = DateTimeFormatter.ofPattern("'backup_'uuuuMMdd_HHmmss'.db'", Locale.US)

/** Las copias `.db` que la app exporta e importa, con el mismo formato que la app Flet. */
object BackupFile {
    /**
     * La copia .db. SQLite pasa las filas de [source] al archivo sin cargarlas en memoria. Cada tabla
     * es una sola sentencia: sale entera de un instante y, con WAL, no frena a quien escribe.
     */
    fun export(source: AppDatabase, file: File) {
        file.delete()
        openSqlite(file, create = true).use { db ->
            // Sin WAL: la copia tiene que ser un solo archivo.
            db.disableWriteAheadLogging()
            db.execSQL("ATTACH DATABASE ? AS app", arrayOf(source.file.path))
            db.copyTable(
                "calculations",
                "id TEXT PRIMARY KEY, created_at TEXT, amount REAL, envio_21 REAL, restante REAL, " +
                    "fondo_local REAL, sostenimiento REAL, fund_percentage INTEGER, updated_at TEXT",
                CALCULATION_COLUMNS,
            )
            db.copyTable(
                "notes",
                "id TEXT PRIMARY KEY, title TEXT, content TEXT, created_at TEXT, updated_at TEXT, " +
                    "format TEXT, color TEXT",
                NOTE_COLUMNS,
            )
        }
    }

    private fun SQLiteDatabase.copyTable(table: String, schema: String, columns: List<String>) {
        val names = columns.joinToString()
        execSQL("CREATE TABLE $table ($schema)")
        execSQL("INSERT INTO $table ($names) SELECT $names FROM app.$table ORDER BY sort_index")
    }

    /** [file] tiene que ser una copia privada: SQLite puede escribir en él al abrirlo. */
    fun readCalculations(file: File): List<Calculation> =
        read(file, "calculations", CALCULATION_COLUMNS, setOf("updated_at")) { it.toCalculation() }

    fun readNotes(file: File): List<Note> =
        read(file, "notes", NOTE_COLUMNS, setOf("updated_at", "format", "color")) { it.toNote() }

    private fun <T> read(
        file: File,
        table: String,
        columns: List<String>,
        /** Las que faltan en copias de versiones viejas. */
        optional: Set<String>,
        map: (Cursor) -> T,
    ): List<T> = try {
        // Antes de que Android lo abra: ver hasAsciiSchema.
        require(hasAsciiSchema(file)) { "$file" }
        openSqlite(file, create = false).use { db ->
            val present = db.columnsOf(table)
            val selected = columns.joinToString {
                if (it in optional && it !in present) "NULL" else it
            }
            // La copia de Drive es la base entera: su orden está en sort_index, no en las filas.
            val order = if ("sort_index" in present) "sort_index, rowid" else "rowid"
            db.select("SELECT $selected FROM $table ORDER BY $order", map = map)
        }
    } catch (error: RuntimeException) {
        throw InvalidBackupException(error)
    }
}

/** Rehace [table] con [schema]: se queda sin las columnas ni los índices que solo usa este móvil. */
private fun SQLiteDatabase.keepOnly(table: String, schema: String, columns: List<String>) {
    val kept = (columns + "sort_index").joinToString()
    execSQL("CREATE TABLE ${table}_copy $schema")
    execSQL("INSERT INTO ${table}_copy ($kept) SELECT $kept FROM $table ORDER BY rowid")
    execSQL("DROP TABLE $table")
    execSQL("ALTER TABLE ${table}_copy RENAME TO $table")
}

/** La base en un solo archivo dentro de [directory] y sin los tokens de Google, para Drive. */
fun AppDatabase.snapshot(directory: File, now: LocalDateTime = LocalDateTime.now()): File {
    val target = File(directory, SNAPSHOT_NAME.format(now))
    val wal = File("${file.path}-wal")
    val targetWal = File("${target.path}-wal")
    File("${target.path}-shm").delete()
    targetWal.delete()
    // Dentro de la transacción nadie escribe ni hace checkpoint mientras se copia.
    sql.transaction {
        file.copyTo(target, overwrite = true)
        if (wal.exists()) wal.copyTo(targetWal)
    }
    try {
        openSqlite(target, create = false).use { copy ->
            // Se vuelca el WAL dentro de la copia.
            copy.disableWriteAheadLogging()
            copy.select("PRAGMA journal_mode = DELETE") { it.getString(0) }
            // Sin esperar al disco: es una copia temporal, y con la espera el VACUUM tarda muchísimo.
            copy.execSQL("PRAGMA synchronous = OFF")
            copy.execSQL("UPDATE gdrive_accounts SET access_token = NULL, refresh_token = NULL")
            // La copia lleva las tablas de Flet, sin `moment`, `preview` ni sus índices.
            copy.transaction {
                keepOnly("calculations", CALCULATIONS_SCHEMA, CALCULATION_COLUMNS)
                keepOnly("notes", NOTES_SCHEMA, NOTE_COLUMNS)
            }
            // Rehace el archivo: los valores borrados siguen en las páginas libres.
            copy.execSQL("VACUUM")
        }
    } catch (error: RuntimeException) {
        // No puede quedar una copia a medio limpiar.
        target.delete()
        targetWal.delete()
        throw error
    }
    return target
}
