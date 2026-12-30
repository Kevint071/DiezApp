package com.diezapp.diezapp.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.Note
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Las copias de assets/cruzada las escribe el código de la app Flet.
 * La exportación de vuelta queda en files/cruzada.
 */
@RunWith(AndroidJUnit4::class)
class CrossTest {
    @Serializable
    private data class Expected(val calculations: List<Calculation>, val notes: List<Note>)

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val out = File(instrumentation.targetContext.filesDir, "cruzada")

    private fun asset(name: String): File {
        val file = File(instrumentation.targetContext.cacheDir, name)
        instrumentation.context.assets.open("cruzada/$name").use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        return file
    }

    @Test
    fun importsWhatFletExportsWithoutLosingAnythingAndExportsItBack() {
        out.deleteRecursively()
        out.mkdirs()
        for (name in listOf("v040", "apk10", "drive")) {
            val expected = Json.decodeFromString<Expected>(asset("$name.json").readText())
            AppDatabase(File(out, "$name-app.db")).use { db ->
                val content = readBackup(asset("$name.db"), calculations = true, notes = true)
                db.importBackup(content, ImportMode.REPLACE)
                val calculations = CalculationRepository(db).list()
                val notes = NoteRepository(db).list()
                assertEquals("$name cálculos", expected.calculations, calculations)
                assertEquals("$name notas", expected.notes, notes)

                val export = File(out, "$name-kotlin.db")
                BackupFile.exportCalculations(export, calculations)
                BackupFile.exportNotes(export, notes)
                db.snapshot(out).renameTo(File(out, "$name-snapshot.db"))
            }
        }
    }
}
