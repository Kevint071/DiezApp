package com.diezapp.diezapp.data

import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.diezapp.diezapp.domain.AppSettings
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.Conflict
import com.diezapp.diezapp.domain.ConflictSet
import com.diezapp.diezapp.domain.Indicators
import com.diezapp.diezapp.domain.Note
import com.diezapp.diezapp.domain.NoteCard
import com.diezapp.diezapp.domain.generalTotals
import com.diezapp.diezapp.domain.inLocalZone
import com.diezapp.diezapp.domain.notePreview
import com.diezapp.diezapp.domain.parseDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
import java.time.YearMonth
import kotlin.concurrent.thread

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
        assertEquals(AppSettings("dark", 1), settings.load())
        settings.save(AppSettings("light", 12))
        settings.save(AppSettings("light", 15))
        assertEquals(AppSettings("light", 15), settings.load())

        // Sin elegir nada, cada 20 horas.
        assertEquals(72_000, settings.backupIntervalSeconds)
        assertNull(settings.lastBackupAt)
        val at = OffsetDateTime.parse("2026-08-17T12:00:00Z")
        settings.backupIntervalSeconds = 3600
        settings.lastBackupAt = at
        assertEquals(3600, settings.backupIntervalSeconds)
        assertEquals(at.toInstant(), settings.lastBackupAt!!.toInstant())

        db.setSetting("backup_interval_seconds", "no-es-número")
        db.setSetting("last_backup_success_at", "no-es-fecha")
        db.setSetting("fund_percentage", "x")
        assertEquals(72_000, settings.backupIntervalSeconds)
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

    /** Leer el historial por páginas da lo mismo que ordenar y agrupar la lista entera. */
    @Test
    fun historyPagesMatchSortingEverything() {
        val random = kotlin.random.Random(10)
        val offsets = listOf("Z", "-05:00", "+09:00", "")
        val stored = (0 until 400).map {
            val date = "%d-%02d-%02d".format(random.nextInt(2024, 2027), random.nextInt(1, 13), random.nextInt(1, 29))
            // Pocas horas distintas, para que haya empates.
            val time = "T%02d:30:00".format(random.nextInt(24)) + offsets.random(random)
            calc("c$it", 1000.0 + it, if (it % 40 == 0) "no-es-fecha" else if (it % 41 == 0) date else date + time)
        }
        val original = java.util.TimeZone.getDefault()
        try {
            for (zone in listOf("America/Bogota", "Asia/Tokyo", "America/Havana", "UTC")) {
                java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(zone))
                calculations.replaceAll(stored)
                val ranges = List(20) {
                    val first = LocalDate.of(2024, 1, 1).plusDays(random.nextLong(1000))
                    first to first.plusDays(random.nextLong(90))
                }
                for (range in ranges + null) {
                    val expected = stored.map { it to parseDateTime(it.createdAt)?.inLocalZone() }
                        .sortedByDescending { it.second?.toInstant() }
                        .filter { (_, date) ->
                            range == null || date != null && date.toLocalDate() in range.first..range.second
                        }
                        .groupBy({ (_, date) -> date?.let(YearMonth::from) }, { it.first })
                    val months = calculations.months(range)
                    assertEquals("$zone $range", expected.keys.toList(), months.map { it.month })
                    if (range != null) {
                        val all = expected.values.flatten()
                        val summary = calculations.summary(range.first, range.second)
                        assertEquals("$zone $range", all.size to all.sumOf { it.amount }, summary)
                    }
                    months.forEach { month ->
                        val items = expected.getValue(month.month)
                        assertEquals(items.size, month.count)
                        assertEquals(items.sumOf { it.amount }, month.total, 0.0)
                        assertEquals(items, calculations.ofMonth(month))
                        assertEquals(items, items.indices.step(7).flatMap { calculations.ofMonth(month, it, 7) })
                    }
                }
            }
        } finally {
            java.util.TimeZone.setDefault(original)
        }
    }

    /** Detalle Balances contra las salidas de la app Python (assets/summary.json). */
    @Test
    fun balancesMatchPython() {
        val json = InstrumentationRegistry.getInstrumentation().context.assets.open("summary.json")
            .reader().use { Json.parseToJsonElement(it.readText()).jsonObject }
        calculations.replaceAll(Json.decodeFromJsonElement(json.getValue("calculations")))

        fun assertTotals(message: String, expected: JsonElement?, actual: Indicators) {
            val totals = expected!!.jsonObject.mapValues { it.value.jsonPrimitive.double }
            assertEquals("$message amount", totals.getValue("amount"), actual.amount, 0.0)
            assertEquals("$message sostenimiento", totals.getValue("sostenimiento"), actual.sostenimiento, 0.0)
            assertEquals("$message envio", totals.getValue("envio_21"), actual.envio21, 0.0)
            assertEquals("$message fondo", totals.getValue("fondo_local"), actual.fondoLocal, 0.0)
        }

        for (case in json.getValue("months").jsonArray.map { it.jsonObject }) {
            val month = YearMonth.of(
                case.getValue("year").jsonPrimitive.int,
                case.getValue("month").jsonPrimitive.int,
            )
            val ids = case.getValue("ids").jsonArray.map { it.jsonPrimitive.content }
            val balance = calculations.balance(month)
            assertEquals("$month", ids, calculations.balanceRows(month).map { it.id })
            assertEquals("$month", ids.size, balance.count)
            assertTotals("$month", case["totals"], balance.totals)
        }
        for (case in json.getValue("selections").jsonArray.map { it.jsonObject }) {
            val months = case.getValue("months").jsonArray.map {
                YearMonth.of(it.jsonArray[0].jsonPrimitive.int, it.jsonArray[1].jsonPrimitive.int)
            }
            assertTotals("$months", case["general"], generalTotals(months.map { calculations.balance(it).totals }))
        }
    }

    /** El mes es el escrito en la fecha, sea cual sea su zona, y en el orden guardado al revés. */
    @Test
    fun balancesUseTheOriginalZone() {
        val random = kotlin.random.Random(10)
        val offsets = listOf("Z", "-05:00", "+09:00", "+18:00", "-18:00", "")
        val stored = (0 until 600).map {
            // Pegadas al cambio de mes, que es donde la zona decide.
            val day = LocalDate.of(2026, random.nextInt(1, 13), 1).minusDays(random.nextLong(2))
            val time = listOf("T00:00:00", "T12:30:00", "T23:59:59.999999").random(random)
            calc("c$it", 1000.0 + it, if (it % 50 == 0) "2026-13-01" else if (it % 51 == 0) "$day" else "$day$time" + offsets.random(random))
        }
        calculations.replaceAll(stored)
        var month = YearMonth.of(2025, 11)
        while (month <= YearMonth.of(2027, 1)) {
            val expected = stored.filter { c -> parseDateTime(c.createdAt)?.let(YearMonth::from) == month }.asReversed()
            assertEquals("$month", expected, calculations.balanceRows(month))
            assertEquals("$month", expected.size, calculations.balance(month).count)
            assertEquals("$month", expected.sumOf { it.amount }, calculations.balance(month).totals.amount, 0.0)
            month = month.plusMonths(1)
        }
    }

    /** Una base de la versión anterior, sin `moment`: al abrirla no pierde ni cambia nada. */
    @Test
    fun existingDatabaseIsUpgradedInPlace() {
        val file = File(dir, "previous.db")
        val stored = listOf(
            calc("abril", createdAt = "2026-04-02T12:00:00-05:00"),
            calc("nada", createdAt = "no-es-fecha"),
            calc("diciembre", createdAt = "2026-12-15T12:00:00-05:00"),
        )
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            old.execSQL("CREATE TABLE calculations $CALCULATIONS_SCHEMA")
            stored.forEachIndexed { index, calculation ->
                old.insertOrThrow("calculations", null, calculation.toValues().apply { put("sort_index", index) })
            }
        }
        repeat(2) {
            AppDatabase(file).use { upgraded ->
                val repository = CalculationRepository(upgraded)
                assertEquals(stored, repository.list())
                assertEquals(
                    listOf("diciembre", "abril", "nada"),
                    repository.months().flatMap(repository::ofMonth).map { it.id },
                )
            }
        }
    }

    /** La copia de Drive conserva la tabla de siempre: `moment` es solo de este móvil. */
    @Test
    fun snapshotKeepsTheOriginalTable() {
        val stored = listOf(calc("2"), calc("1"), calc("3", createdAt = "2026-12-15T12:00:00-05:00"))
        calculations.replaceAll(stored)
        val snapshot = db.snapshot(dir)
        assertEquals(stored, BackupFile.readCalculations(snapshot))
        SQLiteDatabase.openDatabase(snapshot.path, null, SQLiteDatabase.OPEN_READONLY).use { raw ->
            assertEquals(
                CALCULATION_COLUMNS + "sort_index",
                raw.select("PRAGMA table_info(calculations)") { it.getString(1) },
            )
            val extra = raw.select("SELECT name FROM sqlite_master WHERE name LIKE 'calculations_%'") { it.getString(0) }
            assertEquals(emptyList<String>(), extra)
        }
        assertEquals(stored, calculations.list())
        assertEquals(3, calculations.months().sumOf { it.count })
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

    private fun card(note: Note) = NoteCard(
        note.id, note.title, notePreview(note.content, note.format), note.createdAt, note.updatedAt, note.color,
    )

    /** Tocar solo las filas que cambian deja lo mismo que reescribir la lista entera. */
    @Test
    fun arrangingNotesMatchesRewritingTheWholeList() {
        val random = kotlin.random.Random(10)
        val expected = (0 until 12).map { note("n$it") }.toMutableList()
        notes.replaceAll(expected)
        repeat(400) { round ->
            val at = if (expected.isEmpty()) -1 else random.nextInt(expected.size)
            when (if (at < 0) 0 else random.nextInt(6)) {
                0 -> expected.add(0, notes.add("texto $round", "T$round"))
                1 -> {
                    val saved = expected.removeAt(at)
                    val format = "[{\"k\":\"bullet\"}]".takeIf { random.nextBoolean() }
                    expected.add(0, notes.update(saved.id) { it.copy(content = "editada $round", format = format) }!!)
                }
                2, 3 -> {
                    // También fuera de los límites, como «Subir» en la primera.
                    val to = random.nextInt(-1, expected.size + 2)
                    val moved = expected.removeAt(at)
                    expected.add(to.coerceIn(0, expected.size), moved)
                    notes.move(moved.id, to)
                }
                4 -> {
                    val color = listOf("red", "blue", null).random(random)
                    val ids = expected.shuffled(random).take(3).map { it.id }.toSet()
                    expected.replaceAll { if (it.id in ids) it.copy(color = color) else it }
                    notes.setColor(ids, color)
                }
                else -> assertEquals(1, notes.delete(setOf(expected.removeAt(at).id)))
            }
            assertEquals("ronda $round", expected, notes.list())
            if (random.nextInt(3) == 0) notes.fillPreviews()
            // Un resumen guardado nunca es el de antes de editar: o falta o está al día.
            val cards = notes.cards().map { it.copy(preview = it.preview ?: notes.preview(it.id)) }
            assertEquals("ronda $round", expected.map(::card), cards)
        }
    }

    /** Con muchas notas, cada cambio escribe un puñado de filas y la lista no lee los textos. */
    @Test
    fun changingOneNoteLeavesTheRestAlone() {
        // En una transacción, para que lo cuente la conexión que escribe.
        fun written() = db.sql.transaction { select("SELECT total_changes()") { it.getInt(0) }.single() }
        fun assertWrites(rows: Int, change: () -> Unit) {
            val before = written()
            change()
            assertEquals(rows, written() - before)
        }
        notes.replaceAll(List(200) { note("n$it") })
        notes.fillPreviews()
        assertWrites(1) { notes.add("nueva") }
        assertWrites(1) { notes.setColor(setOf("n7"), "red") }
        // La nota y su sitio; después, solo la nota.
        assertWrites(2) { notes.update("n150") { it.copy(content = "a") } }
        assertWrites(1) { notes.update("n150") { it.copy(content = "ab") } }
        assertWrites(1) { notes.move("n199", 0) }
        assertWrites(3) { notes.move("n10", notes.list().indexOfFirst { it.id == "n10" } + 2) }
        // Los resúmenes pendientes: el de la nueva y el de la editada.
        assertWrites(2) { notes.fillPreviews() }
        assertWrites(0) { notes.fillPreviews() }
        // Al salir de la pantalla se deja a medias, y sigue la próxima vez.
        notes.replaceAll(List(5) { note("n$it") })
        var rows = 0
        assertThrows(IllegalStateException::class.java) { notes.fillPreviews { check(++rows < 4) } }
        assertEquals(2, notes.cards().count { it.preview == null })
        assertWrites(2) { notes.fillPreviews() }

        for (query in listOf(
            "SELECT id FROM notes WHERE preview IS NULL",
            "SELECT id FROM notes ORDER BY sort_index LIMIT 1",
            "SELECT ${NOTE_CARD_COLUMNS.joinToString()} FROM notes ORDER BY sort_index",
        )) {
            val plan = db.sql.select("EXPLAIN QUERY PLAN $query") { it.getString(3) }.joinToString()
            assertTrue("$query: $plan", "COVERING INDEX notes_card" in plan && "TEMP B-TREE" !in plan)
        }
    }

    @Test
    fun searchFindsTitlesAndWholeTexts() {
        val stored = listOf(
            Note("a", "ÁRBOL", "x".repeat(5000) + " canción", "2026-08-17"),
            Note("b", "Compra", "100% de Árboles_", "2026-08-17"),
            Note("c", "", "nada", "2026-08-17"),
        )
        notes.replaceAll(stored)
        assertEquals(setOf("a", "b"), notes.search(" árbol "))
        assertEquals(setOf("a"), notes.search("CIÓN"))
        // Para LIKE serían comodines.
        assertEquals(setOf("b"), notes.search("%"))
        assertEquals(setOf("b"), notes.search("_"))
        assertEquals(setOf("a", "b"), notes.search("arbol"))
        assertEquals(setOf("b"), notes.search("100 dé, arboles"))
        assertEquals(emptySet<String>(), notes.search("arbolito"))
        // Al seguir escribiendo se deja a medias.
        var rows = 0
        assertThrows(IllegalStateException::class.java) { notes.search("a") { check(++rows < 2) } }
        assertEquals(2, rows)
    }

    /** Una base de la versión anterior, sin `preview`; y la copia de Drive vuelve a esa tabla. */
    @Test
    fun previewsStayOnThisPhone() {
        val file = File(dir, "previous.db")
        val stored = listOf(
            note("b", "uno\ndos\ntres").copy(format = "[{\"k\":\"bullet\"}]", color = "red"),
            note("a", ""),
        )
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            old.execSQL("CREATE TABLE notes $NOTES_SCHEMA")
            stored.forEachIndexed { index, note ->
                old.insertOrThrow("notes", null, note.toValues().apply { put("sort_index", index) })
            }
        }
        repeat(2) {
            AppDatabase(file).use { upgraded ->
                val repository = NoteRepository(upgraded)
                assertEquals(stored, repository.list())
                repository.fillPreviews()
                assertEquals(stored.map(::card), repository.cards())
                assertEquals("• uno\ndos", repository.cards().first().preview)
            }
        }
        AppDatabase(file).use { upgraded ->
            val added = NoteRepository(upgraded).add("nueva")
            val snapshot = upgraded.snapshot(dir)
            assertEquals(listOf(added) + stored, BackupFile.readNotes(snapshot))
            SQLiteDatabase.openDatabase(snapshot.path, null, SQLiteDatabase.OPEN_READONLY).use { raw ->
                assertEquals(NOTE_COLUMNS.toSet() + "sort_index", raw.columnsOf("notes"))
                val extra = raw.select("SELECT name FROM sqlite_master WHERE name LIKE 'notes_%'") { it.getString(0) }
                assertEquals(emptyList<String>(), extra)
            }
        }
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

    /** Se cuentan en varias pantallas, y el bloque puede llevar miles de notas nuevas. */
    @Test
    fun countingPendingConflictsDoesNotReadThem() {
        val store = ConflictStore.notes(db)
        store.save(ConflictSet(listOf(Conflict(note("1"), note("1", "otro")))))
        db.sql.execSQL("UPDATE pending_conflicts SET payload = 'ilegible' WHERE kind = 'notes'")
        assertEquals(1, store.count())
        // Al no poder leerlos deja de contarlos: nada queda bloqueado por conflictos que no se ven.
        assertEquals(ConflictSet<Note>(), store.load())
        assertEquals(0, store.count())
    }

    /** Los que dejó pendientes una versión anterior no tienen el número aparte. */
    @Test
    fun conflictsSavedWithoutANumberStillCount() {
        val store = ConflictStore.notes(db)
        store.save(ConflictSet(listOf(Conflict(note("1"), note("1", "otro")))))
        db.sql.delete("pending_conflicts", "kind <> 'notes'", null)
        assertEquals(1, store.count())
    }

    @Test
    fun backupRoundTrip() {
        val file = File(dir, "backup.db")
        val calcs = listOf(calc("calc-1").copy(updatedAt = "2026-08-18T10:00:00-05:00"), calc("calc-2"))
        val saved = listOf(
            note("note-1").copy(format = "[{\"k\":\"h1\"}]", color = "yellow"),
            note("note-2"),
        )
        db.importBackup(BackupContent(calcs, saved), ImportMode.REPLACE)
        // Dos veces sobre el mismo archivo: la segunda lo sustituye.
        repeat(2) { BackupFile.export(db, file) }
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
    fun exportNeitherWaitsForWhoIsWritingNorTakesUnfinishedWrites() {
        val file = File(dir, "backup.db")
        notes.add("guardada")
        db.sql.transaction {
            notes.add("a medias")
            val export = thread { BackupFile.export(db, file) }
            export.join(10_000)
            assertEquals("la exportación se quedó esperando", false, export.isAlive)
        }
        assertEquals(listOf("guardada"), BackupFile.readNotes(file).map { it.content })
    }

    /** Las filas viejas con huecos se restauran igual que se leen en la app. */
    @Test
    fun exportKeepsOldRowsWithMissingValues() {
        val file = File(dir, "backup.db")
        db.sql.execSQL("INSERT INTO calculations (id, amount) VALUES ('viejo', 5)")
        db.sql.execSQL("INSERT INTO notes (id, content) VALUES ('vieja', 'solo texto')")
        BackupFile.export(db, file)
        assertEquals(calculations.list(), BackupFile.readCalculations(file))
        assertEquals(notes.list(), BackupFile.readNotes(file))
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
        val content = BackupContent(listOf(calc("1"), calc("2")), listOf(note("a", "x".repeat(9000))))
        db.importBackup(content, ImportMode.REPLACE)
        BackupFile.export(db, good)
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
        db.importBackup(BackupContent(listOf(calc("1"))), ImportMode.REPLACE)
        BackupFile.export(db, file)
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

    /** Más filas de las que caben en una sentencia, con huecos y fechas inválidas. */
    @Test
    fun importWritesManyRowsAndReportsProgress() {
        fun date(i: Int) = if (i % 50 == 0) "no-es-fecha" else "2026-%02d-10T10:00:00Z".format(i % 12 + 1)
        val calcs = List(1000) { i ->
            calc("c$i", 1000.5 + i, date(i)).copy(updatedAt = "2026-08-18".takeIf { i % 3 == 0 })
        }
        val many = List(1000) { i -> note("n$i", "ñ😀 '$i'").copy(color = "red".takeIf { i % 2 == 0 }) }
        val seen = mutableListOf<Float>()
        db.importBackup(BackupContent(calcs.take(300), many.take(300)), ImportMode.REPLACE)
        notes.fillPreviews()
        val result = db.importBackup(BackupContent(calcs, many), ImportMode.MERGE) { seen += it }
        assertEquals(ImportResult(calculations = 700, notes = 700), result)
        assertEquals(calcs, calculations.list())
        assertEquals(many, notes.list())
        assertEquals(calcs.map { momentOf(it.createdAt) }, db.sql.select("SELECT moment FROM calculations ORDER BY sort_index") {
            if (it.isNull(0)) null else it.getLong(0)
        })
        // Las que ya estaban no se reescriben: conservan su resumen.
        assertEquals(700, notes.cards().count { it.preview == null })
        assertEquals(seen.sorted(), seen)
        assertTrue(seen.first() > 0f && seen.size > 10)
        assertEquals(1f, seen.last(), 0f)
    }

    /** Lo pendiente ocupa más de los 2 MB que Android lee de una fila. */
    @Test
    fun bigPendingImportCanBeReadBack() {
        val pending = ConflictSet(
            listOf(Conflict(note("1"), note("1", "otro"))),
            List(20) { note("n$it", "añ😀".repeat(70_000)) },
        )
        ConflictStore.notes(db).save(pending)
        assertEquals(pending, ConflictStore.notes(db).load())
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
