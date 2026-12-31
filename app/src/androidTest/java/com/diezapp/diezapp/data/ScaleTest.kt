package com.diezapp.diezapp.data

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.Note
import com.diezapp.diezapp.domain.calculateDistribution
import com.diezapp.diezapp.domain.serializeDelta
import com.diezapp.diezapp.domain.toLocalIso
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.OutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.random.Random

/**
 * Medición de escala, no una regresión: imprime tiempo y heap de cada paso en logcat (etiqueta ESCALA).
 * Cada tamaño se lanza en su propio proceso: `-e class ...ScaleTest#scale200k`.
 */
@RunWith(AndroidJUnit4::class)
class ScaleTest {
    private val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "scaletest")
    private lateinit var db: AppDatabase

    @Before
    fun open() {
        dir.deleteRecursively()
        dir.mkdirs()
        db = AppDatabase(File(dir, "app.db"))
    }

    @After
    fun close() {
        db.close()
        dir.deleteRecursively()
    }

    @Test
    fun scale100k() = measure(100_000)

    @Test
    fun scale200k() = measure(200_000)

    private fun measure(size: Int) {
        val repo = CalculationRepository(db)
        val runtime = Runtime.getRuntime()
        log("tamaño=$size tope_heap=${runtime.maxMemory() / MB} MB")

        step("importar REPLACE") {
            db.importBackup(BackupContent(generate(size), emptyList()), ImportMode.REPLACE)
        }
        val months = step("meses del historial") { repo.months() }
        log("meses=${months.size} mayor_mes=${months.maxOf { it.count }}")
        val paged = step("leer historial por páginas") {
            months.sumOf { month ->
                var read = 0
                var offset = 0
                while (offset < month.count) {
                    read += repo.ofMonth(month, offset, 50).size
                    offset += 50
                }
                read
            }
        }
        assertEquals(size, paged)
        step("list() completo") { repo.list().size }

        val copy = File(dir, "copia.db")
        step("exportar copia .db") { BackupFile.export(db, copy) }
        log("copia.db=${copy.length() / MB} MB")

        var restored: List<Calculation>? = step("leer copia .db") { BackupFile.readCalculations(copy) }
        assertEquals(size, restored!!.size)
        step("restaurar MERGE (mismos datos)") {
            db.importBackup(BackupContent(restored!!, emptyList()), ImportMode.MERGE)
        }
        restored = null

        val snapshot = step("copia Drive (snapshot)") { db.snapshot(dir) }
        log("snapshot=${snapshot.length() / MB} MB")
        step("subida a Drive") { upload(snapshot) }

        val pdf = step("PDF") {
            writeCalculationsPdf(
                dir,
                repo.months().asReversed().asSequence().flatMap { repo.ofMonth(it).asReversed() },
                LocalDate.of(2024, 1, 1) to LocalDate.of(2026, 12, 31),
            )
        }
        // Sin releer el PDF: leerlo entero aquí llevó al emulador a matar el proceso.
        log("pdf=${pdf.length() / MB} MB páginas esperadas=${(size + 11) / 12}")
    }

    @Test
    fun notes10k() = measureNotes(10_000)

    @Test
    fun notes50k() = measureNotes(50_000)

    @Test
    fun notes100k() = measureNotes(100_000)

    private fun measureNotes(size: Int) {
        val repo = NoteRepository(db)
        log("notas=$size tope_heap=${Runtime.getRuntime().maxMemory() / MB} MB")

        // Por lotes, para que generar los datos no cuente como memoria de la app.
        step("guardar en lotes de 5000") {
            (0 until size).chunked(5_000).forEach { chunk -> repo.addAll(chunk.map { note(it, size) }) }
        }
        step("calcular vistas previas (segundo plano)") { repo.fillPreviews() }
        // En el hilo principal cada vez que se abre la pestaña Notas.
        assertEquals(size, attempt("abrir pestaña Notas") { repo.cards().size })
        assertEquals(1, attempt("buscar una palabra") { repo.search("aguja").size })
        // La última de la lista: al editarla sube arriba.
        attempt("editar una nota de abajo") { repo.update("n${size - 1}") { it.copy(title = "editada") } }
        attempt("list() completo") { repo.list().size }

        val copy = File(dir, "copia.db")
        attempt("exportar copia .db") { BackupFile.export(db, copy) }?.let {
            log("copia.db=${copy.length() / MB} MB")
        }
        val snapshot = attempt("copia Drive (snapshot)") { db.snapshot(dir) } ?: return
        log("snapshot=${snapshot.length() / MB} MB")
        attempt("subida a Drive") { upload(snapshot) }
        // La copia de Drive sirve para restaurar aunque exportar el .db no haya podido.
        var restored = attempt("leer copia (restaurar)") { BackupFile.readNotes(snapshot) } ?: return
        assertEquals(size, restored.size)
        attempt("restaurar MERGE (mismos datos)") {
            db.importBackup(BackupContent(emptyList(), restored), ImportMode.MERGE)
        }
        restored = emptyList()
        attempt("restaurar REPLACE") {
            db.importBackup(BackupContent(emptyList(), BackupFile.readNotes(snapshot)), ImportMode.REPLACE)
        }
    }

    /** Unos 600 caracteres de media; una de cada tres con formato. */
    private fun note(i: Int, size: Int): Note {
        val words = "ofrenda diezmo culto semana iglesia reunión pastor hermanos fondo local "
        val body = words.repeat(16).take(100 + (i * 37) % 1_000) + if (i == size / 2) " aguja" else ""
        val (content, format) = if (i % 3 != 0) {
            body to null
        } else {
            serializeDelta(
                buildJsonArray {
                    addJsonObject { put("insert", "$body\n") }
                    addJsonObject {
                        put("insert", "importante")
                        putJsonObject("attributes") { put("bold", true) }
                    }
                    addJsonObject { put("insert", "\n") }
                },
            )
        }
        return Note("n$i", "Nota $i", content, "2025-01-01T10:00:00-05:00", format = format)
    }

    /** [DriveApi.upload] de verdad; en vez de la red, lee el cuerpo de la petición y lo tira. */
    private fun upload(file: File) {
        DriveApi { request ->
            val sent = request.open().use { it.copyTo(object : OutputStream() { override fun write(b: Int) = Unit }) }
            assertEquals(request.length, sent)
            HttpResponse(200, """{"id":"x"}""".encodeToByteArray())
        }.upload("t", "f", file, file.name)
    }

    /** Como [step], pero sin memoria anota el fallo y deja seguir con los demás pasos. */
    private fun <T> attempt(name: String, block: () -> T): T? = try {
        step(name, block)
    } catch (error: OutOfMemoryError) {
        null
    }

    private fun generate(size: Int): List<Calculation> {
        val random = Random(10)
        val start = LocalDateTime.of(2024, 1, 1, 0, 0)
        return List(size) { i ->
            val distribution = calculateDistribution(random.nextInt(1_000, 5_000_000) / 100.0, 10)
            val createdAt = start.plusMinutes(random.nextLong(0, 2 * 365 * 24 * 60L))
                .atOffset(ZoneOffset.ofHours(-5)).toLocalIso()
            Calculation(
                "c$i", createdAt, distribution.amount, distribution.envio21, distribution.restante,
                distribution.fondoLocal, distribution.sostenimiento, 10,
            )
        }
    }

    /** Tiempo y heap usado (con basura aún no recogida: cota superior) mientras dura [block]. */
    private fun <T> step(name: String, block: () -> T): T {
        val runtime = Runtime.getRuntime()
        System.gc()
        val base = runtime.totalMemory() - runtime.freeMemory()
        val peak = AtomicLong(base)
        val running = AtomicBoolean(true)
        val sampler = thread(isDaemon = true) {
            while (running.get()) {
                // Con el heap lleno este hilo también puede quedarse sin memoria, y eso mataba el proceso.
                runCatching {
                    peak.accumulateAndGet(runtime.totalMemory() - runtime.freeMemory()) { a, b -> maxOf(a, b) }
                    Thread.sleep(5)
                }
            }
        }
        val start = System.nanoTime()
        try {
            return block()
        } catch (error: OutOfMemoryError) {
            log("$name: OUT_OF_MEMORY")
            throw error
        } finally {
            running.set(false)
            sampler.join()
            val ms = (System.nanoTime() - start) / 1_000_000
            log("$name: $ms ms, pico heap +${(peak.get() - base) / MB} MB")
        }
    }

    private fun log(line: String) {
        Log.i(TAG, line)
    }

    private companion object {
        const val TAG = "ESCALA"
        const val MB = 1024L * 1024L
    }
}
