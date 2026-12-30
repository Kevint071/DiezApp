package com.diezapp.diezapp.data

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.diezapp.diezapp.domain.AppSettings
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.Conflict
import com.diezapp.diezapp.domain.ConflictSet
import com.diezapp.diezapp.domain.Note
import com.diezapp.diezapp.domain.parseDateTime
import kotlinx.serialization.json.JsonArray
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.OffsetDateTime

/** Los tests de Python de la capa de datos, sobre el SQLite de Android. */
@RunWith(AndroidJUnit4::class)
class DataTest {
    private val dir =
        File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "datatest")
    private lateinit var db: AppDatabase
    private val calculations get() = CalculationRepository(db)
    private val notes get() = NoteRepository(db)

    @Before
    fun open() {
        dir.deleteRecursively()
        db = AppDatabase(File(dir, "app.db"))
    }

    @After
    fun close() {
        db.close()
        dir.deleteRecursively()
    }

    private fun calc(id: String, amount: Double = 1000.0, createdAt: String = "2026-08-17T10:00:00Z") =
        Calculation(id, createdAt, amount, 210.0, 790.0, 79.0, 711.0, 10)

    private fun note(id: String, content: String = id) =
        Note(id, "Título $id", content, "2026-08-17T10:00:00-05:00")

    @Test
    fun settingsAndBackupSchedule() {
        val settings = SettingsRepository(db)
        assertEquals(AppSettings("light", 1), settings.load())
        settings.save(AppSettings("dark", 12))
        settings.save(AppSettings("dark", 15))
        assertEquals(AppSettings("dark", 15), settings.load())

        assertNull(settings.backupIntervalSeconds)
        assertNull(settings.lastBackupAt)
        val at = OffsetDateTime.parse("2026-08-17T12:00:00Z")
        settings.backupIntervalSeconds = 3600
        settings.lastBackupAt = at
        assertEquals(3600, settings.backupIntervalSeconds)
        assertEquals(at.toInstant(), settings.lastBackupAt!!.toInstant())

        db.setSetting("backup_interval_seconds", "no-es-número")
        db.setSetting("last_backup_success_at", "no-es-fecha")
        db.setSetting("fund_percentage", "x")
        assertNull(settings.backupIntervalSeconds)
        assertNull(settings.lastBackupAt)
        assertEquals(1, settings.load().fundPercentage)
    }

    @Test
    fun calculationsKeepTheStoredOrder() {
        calculations.replaceAll(listOf(calc("1"), calc("2")))
        assertEquals(listOf(calc("1"), calc("2")), calculations.list())
    }

    @Test
    fun failedReplaceAllKeepsWhatThereWas() {
        calculations.replaceAll(listOf(calc("1")))
        assertThrows(RuntimeException::class.java) {
            calculations.replaceAll(listOf(calc("2"), calc("2")))
        }
        assertEquals(listOf(calc("1")), calculations.list())
    }

    @Test
    fun calculationLifecycle() {
        val saved = calculations.add(1000.0, 10)
        assertEquals(
            listOf(210.0, 79.0, 711.0),
            listOf(saved.envio21, saved.fondoLocal, saved.sostenimiento),
        )
        assertEquals(LocalDate.now(), parseDateTime(saved.createdAt)!!.toLocalDate())
        assertEquals(listOf(saved), calculations.list())

        val updated = calculations.update(saved.id, 2000.0)!!
        assertEquals(
            listOf(420.0, 158.0, 1422.0),
            listOf(updated.envio21, updated.fondoLocal, updated.sostenimiento),
        )
        assertEquals(10, updated.fundPercentage)
        assertEquals(saved.createdAt, updated.createdAt)
        assertNotNull(updated.updatedAt)
        assertEquals(listOf(updated), calculations.list())

        assertNull(calculations.update("missing", 1.0))
        assertThrows(IllegalArgumentException::class.java) { calculations.update(saved.id, -1.0) }
        assertTrue(calculations.delete(saved.id))
        assertEquals(false, calculations.delete(saved.id))
    }

    @Test
    fun backDatedCalculationIsPlacedByDate() {
        val newest = calculations.add(1000.0, 10, LocalDate.of(2026, 5, 10))
        val oldest = calculations.add(1000.0, 10, LocalDate.of(2026, 1, 10))
        val middle = calculations.add(1000.0, 10, LocalDate.of(2026, 3, 10))
        assertEquals(listOf(newest, middle, oldest), calculations.list())
        assertEquals(LocalDate.of(2026, 3, 10), parseDateTime(middle.createdAt)!!.toLocalDate())
    }

    /** Insertar una fila deja el mismo orden que reescribir la lista entera, aunque estuviera desordenada. */
    @Test
    fun addingPlacesLikeRewritingTheWholeList() {
        val random = kotlin.random.Random(10)
        val expected = (0 until 30).map {
            val month = random.nextInt(1, 13)
            calc("s$it", createdAt = if (it % 7 == 0) "no-es-fecha" else "2026-%02d-10T10:00:00Z".format(month))
        }.toMutableList()
        calculations.replaceAll(expected)
        repeat(200) {
            if (random.nextInt(4) == 0) {
                assertTrue(calculations.delete(expected.removeAt(random.nextInt(expected.size)).id))
            } else {
                val date = LocalDate.of(2026, random.nextInt(1, 13), random.nextInt(1, 29))
                val saved = calculations.add(1000.0, 10, date)
                val moment = parseDateTime(saved.createdAt)!!
                val index = expected.indexOfFirst { parseDateTime(it.createdAt)?.isAfter(moment) == false }
                expected.add(if (index < 0) expected.size else index, saved)
                assertEquals(saved, calculations.get(saved.id))
            }
            assertEquals(expected, calculations.list())
        }
    }

    @Test
    fun notesAreArrangedByHand() {
        val first = notes.add("uno", "Nota 1", format = "[{\"k\":\"h1\"}]")
        val second = notes.add("dos")
        val third = notes.add("tres")
        fun ids() = notes.list().map { it.id }
        assertEquals(listOf(third.id, second.id, first.id), ids())
        assertEquals(first, notes.get(first.id))
        assertNull(notes.get("missing"))

        val edited = notes.update(first.id) { it.copy(content = "uno editado") }!!
        assertNotNull(edited.updatedAt)
        assertEquals(first.format, notes.get(first.id)!!.format)
        // La recién editada sube; las demás conservan su orden.
        assertEquals(listOf(first.id, third.id, second.id), ids())
        notes.update(first.id) { it.copy(format = null) }
        assertNull(notes.get(first.id)!!.format)
        assertNull(notes.update("missing") { it })

        notes.move(third.id, 2)
        notes.move("missing", 1)
        assertEquals(listOf(first.id, second.id, third.id), ids())
        notes.setColor(setOf(second.id, third.id), "blue")
        notes.setColor(setOf(third.id), null)
        assertEquals("blue", notes.get(second.id)!!.color)
        assertNull(notes.get(second.id)!!.updatedAt)
        assertNull(notes.get(third.id)!!.color)

        assertEquals(2, notes.delete(setOf(first.id, third.id, "missing")))
        assertEquals(listOf(second.id), ids())
    }

    @Test
    fun driveAccountsAreIndependent() {
        val accounts = DriveAccountRepository(db)
        val a = accounts.add("a@example.com", "tok1", "ref1", 3600)
        val b = accounts.add("b@example.com", "tok2", "ref2", 3600)
        accounts.updateTokens(a, "tok1-new", "", 7200)
        accounts.setFolder(b, "folder-b", "Folder B")
        val byId = accounts.list().associateBy { it.id }
        assertEquals("tok1-new" to "ref1", byId[a]!!.accessToken to byId[a]!!.refreshToken)
        assertEquals("tok2" to "ref2", byId[b]!!.accessToken to byId[b]!!.refreshToken)
        assertEquals("folder-b", byId[b]!!.folderId)
        accounts.updateTokens(a, "tok1-newer", "ref1-new", 7200)
        assertEquals("ref1-new", accounts.list().first { it.id == a }.refreshToken)
        accounts.remove(a)
        assertEquals(listOf(b), accounts.list().map { it.id })
        assertEquals(1, accounts.count())
    }

    @Test
    fun backupHistoryIsNewestFirst() {
        val history = BackupHistoryRepository(db)
        val older = OffsetDateTime.parse("2026-08-17T10:00:00Z")
        history.save(older, older, "ok", JsonArray(emptyList()))
        history.save(older.plusDays(1), older.plusDays(1), "error", JsonArray(emptyList()))
        assertEquals(listOf("error", "ok"), history.list().map { it.status })
        assertEquals(1, history.list(limit = 1).size)
    }

    @Test
    fun conflictsAreStoredByKind() {
        val store = ConflictStore.notes(db)
        val pending = ConflictSet(listOf(Conflict(note("1"), note("1", "otro"))), listOf(note("2")))
        store.save(pending)
        store.save(pending)
        assertEquals(pending, store.load())
        assertEquals(1, store.count())
        assertEquals(0, ConflictStore.calculations(db).count())
        store.clear()
        assertEquals(ConflictSet<Note>(), store.load())
    }

    @Test
    fun backupRoundTrip() {
        val file = File(dir, "backup.db")
        val calcs = listOf(calc("calc-1").copy(updatedAt = "2026-08-18T10:00:00-05:00"), calc("calc-2"))
        val saved = listOf(
            note("note-1").copy(format = "[{\"k\":\"h1\"}]", color = "yellow"),
            note("note-2"),
        )
        BackupFile.exportCalculations(file, calcs)
        BackupFile.exportNotes(file, saved)
        assertEquals(calcs, BackupFile.readCalculations(file))
        assertEquals(saved, BackupFile.readNotes(file))
        assertEquals(false, File("${file.path}-wal").exists())
        // Ni la tabla de Android ni ninguna otra: lo mismo que escribe Flet.
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { raw ->
            val tables = raw.select("SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name") {
                it.getString(0)
            }
            assertEquals(listOf("calculations", "notes"), tables)
        }
    }

    @Test
    fun invalidBackupIsRejectedAndLeftInPlace() {
        val file = File(dir, "invalid.db")
        val garbage = "not a sqlite backup".repeat(100).toByteArray()
        file.writeBytes(garbage)
        assertThrows(InvalidBackupException::class.java) { BackupFile.readNotes(file) }
        assertThrows(InvalidBackupException::class.java) { readBackup(file, true, false) }
        assertEquals(BackupContent(), readBackup(file, true, true))
        assertArrayEquals(garbage, file.readBytes())
        val missing = File(dir, "no-existe.db")
        assertThrows(InvalidBackupException::class.java) { BackupFile.readNotes(missing) }
        assertEquals(false, missing.exists())
    }

    @Test
    fun oldBackupsAndMissingTables() {
        val file = File(dir, "old.db")
        SQLiteDatabase.openOrCreateDatabase(file, null).use {
            it.execSQL("CREATE TABLE notes (id TEXT PRIMARY KEY, title TEXT, content TEXT, created_at TEXT)")
            it.execSQL("INSERT INTO notes VALUES ('note-1', 'Antigua', 'Contenido', '2025-01-01')")
        }
        val old = listOf(Note("note-1", "Antigua", "Contenido", "2025-01-01"))
        assertEquals(old, BackupFile.readNotes(file))
        assertEquals(BackupContent(notes = old), readBackup(file, calculations = true, notes = true))
        assertThrows(InvalidBackupException::class.java) {
            readBackup(file, calculations = true, notes = false)
        }
    }

    @Test
    fun mangledBackupsOnlyFailAsInvalid() {
        val good = File(dir, "good.db")
        BackupFile.exportCalculations(good, listOf(calc("1"), calc("2")))
        BackupFile.exportNotes(good, listOf(note("a", "x".repeat(9000))))
        val bytes = good.readBytes()
        val random = kotlin.random.Random(10)
        val file = File(dir, "mangled.db")
        repeat(2000) { round ->
            val mangled = if (round % 3 == 0) {
                bytes.copyOf(random.nextInt(bytes.size))
            } else {
                bytes.copyOf().also { copy ->
                    repeat(random.nextInt(1, 40)) {
                        copy[random.nextInt(copy.size)] = random.nextInt(256).toByte()
                    }
                }
            }
            file.writeBytes(mangled)
            try {
                BackupFile.readCalculations(file)
                BackupFile.readNotes(file)
            } catch (_: InvalidBackupException) {
                // Lo esperado; cualquier otra excepción rompe el test.
            }
            assertTrue("ronda $round: el archivo desapareció", file.exists())
        }
    }

    /** El caso que abortaba el proceso: un byte no UTF-8 en el nombre de una tabla. */
    @Test
    fun nonUtf8SchemaIsRejectedWithoutCrashing() {
        val file = File(dir, "schema.db")
        BackupFile.exportCalculations(file, listOf(calc("1")))
        val bytes = file.readBytes()
        bytes[String(bytes, Charsets.ISO_8859_1).indexOf("calculations") + 9] = 0x97.toByte()
        file.writeBytes(bytes)
        assertThrows(InvalidBackupException::class.java) { BackupFile.readCalculations(file) }
    }

    /** Un esquema que ocupa un árbol de varias páginas y desborda: no puede dar falsos positivos. */
    @Test
    fun schemaCheckWalksTheWholeSchema() {
        val file = File(dir, "big.db")
        val longColumns = (1..200).joinToString { "columna_$it TEXT" }
        SQLiteDatabase.openOrCreateDatabase(file, null).use {
            it.disableWriteAheadLogging()
            it.execSQL("PRAGMA page_size = 512")
            it.execSQL("VACUUM")
            repeat(100) { i -> it.execSQL("CREATE TABLE tabla_$i (id TEXT)") }
            it.execSQL("CREATE TABLE larga ($longColumns)")
        }
        assertEquals(512, file.readBytes().let { it[16] * 256 + it[17] })
        assertTrue(hasAsciiSchema(file))
        // El mismo carácter al final de un SQL que solo cabe en páginas de desbordamiento.
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("ALTER TABLE larga ADD COLUMN señal TEXT")
        }
        assertEquals(false, hasAsciiSchema(file))
    }

    @Test
    fun snapshotLeavesTheGoogleTokensBehind() {
        val accounts = DriveAccountRepository(db)
        val id = accounts.add("a@example.com", "SECRETO-acceso-viejo", "SECRETO-refresco", 3600)
        // Al renovar, el token viejo queda en espacio libre: tampoco puede viajar.
        accounts.updateTokens(id, "SECRETO-acceso-nuevo", "", 3600)
        val snapshot = db.snapshot(dir)
        assertEquals(false, String(snapshot.readBytes(), Charsets.ISO_8859_1).contains("SECRETO"))
        AppDatabase(snapshot).use { copy ->
            val copied = DriveAccountRepository(copy).list().single()
            assertEquals("a@example.com" to "", copied.email to copied.refreshToken)
        }
        // El móvil conserva los suyos.
        assertEquals("SECRETO-refresco", accounts.list().single().refreshToken)
    }

    @Test
    fun damagedDatabaseIsNotDeleted() {
        val file = File(dir, "damaged.db")
        val garbage = "esto no es una base de datos".repeat(200).toByteArray()
        file.writeBytes(garbage)
        assertThrows(RuntimeException::class.java) { AppDatabase(file) }
        assertArrayEquals(garbage, file.readBytes())
    }

    @Test
    fun dataSurvivesReopening() {
        calculations.replaceAll(listOf(calc("1")))
        val saved = notes.add("hola")
        db.close()
        db = AppDatabase(File(dir, "app.db"))
        assertEquals(listOf(calc("1")), calculations.list())
        assertEquals(listOf(saved), notes.list())
    }

    @Test
    fun snapshotIsOneFileWithTheCurrentData() {
        calculations.replaceAll(listOf(calc("2"), calc("1")))
        notes.replaceAll(listOf(note("a"), note("b")))
        // El orden guardado deja de coincidir con el de las filas.
        db.sql.execSQL("UPDATE notes SET sort_index = 5 WHERE id = 'a'")
        val copy = File(dir, "copia.db")
        val snapshot = db.snapshot(dir)
        assertTrue(snapshot.name.matches(Regex("backup_\\d{8}_\\d{6}\\.db")))
        assertEquals(false, File("${snapshot.path}-wal").exists())
        snapshot.copyTo(copy)
        assertEquals(listOf(calc("2"), calc("1")), BackupFile.readCalculations(copy))
        assertEquals(listOf(note("b"), note("a")), BackupFile.readNotes(copy))
        // La base en uso sigue funcionando.
        assertEquals(2, calculations.list().size)
    }

    @Test
    fun importReplacesEverything() {
        calculations.replaceAll(listOf(calc("viejo")))
        val result = db.importBackup(
            BackupContent(listOf(calc("2"), calc("1")), listOf(note("n"))),
            ImportMode.REPLACE,
        )
        assertEquals(ImportResult(calculations = 2, notes = 1), result)
        assertEquals(listOf(calc("2"), calc("1")), calculations.list())
        assertEquals(listOf(note("n")), notes.list())
    }

    @Test
    fun importMergeWaitsForTheConflicts() {
        calculations.replaceAll(listOf(calc("a")))
        notes.replaceAll(listOf(note("n")))
        val result = db.importBackup(
            BackupContent(listOf(calc("a", 5.0), calc("b")), listOf(note("n"), note("m"))),
            ImportMode.MERGE,
        )
        assertEquals(ImportResult(calculations = 1, notes = 1, calculationConflicts = 1), result)
        assertEquals(listOf(calc("a")), calculations.list())
        assertEquals(listOf(note("n"), note("m")), notes.list())
        assertEquals(
            ConflictSet(listOf(Conflict(calc("a"), calc("a", 5.0))), listOf(calc("b"))),
            ConflictStore.calculations(db).load(),
        )
        assertEquals(0, ConflictStore.notes(db).count())
    }
}
