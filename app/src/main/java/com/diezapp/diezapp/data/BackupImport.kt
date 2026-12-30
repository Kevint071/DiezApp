package com.diezapp.diezapp.data

import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.Note
import com.diezapp.diezapp.domain.calculationsDiffer
import com.diezapp.diezapp.domain.notesDiffer
import com.diezapp.diezapp.domain.planMerge
import java.io.File

enum class ImportMode { REPLACE, MERGE }

data class BackupContent(
    val calculations: List<Calculation> = emptyList(),
    val notes: List<Note> = emptyList(),
)

/** Cuántos entraron (o esperan a entrar) y cuántos conflictos quedaron, por tipo. */
data class ImportResult(
    val calculations: Int = 0,
    val notes: Int = 0,
    val calculationConflicts: Int = 0,
    val noteConflicts: Int = 0,
)

/**
 * Lee lo pedido de una copia. Pidiendo una sola cosa, lanza [InvalidBackupException] si no se
 * puede leer. Pidiendo ambas no lanza nunca: lo que falle queda vacío, aunque fallen las dos
 * (como en Flet, que entonces dice que el archivo no contiene datos).
 */
fun readBackup(file: File, calculations: Boolean, notes: Boolean): BackupContent {
    fun <T> read(wanted: Boolean, table: (File) -> List<T>): List<T> = when {
        !wanted -> emptyList()
        calculations && notes -> try {
            table(file)
        } catch (_: InvalidBackupException) {
            emptyList()
        }
        else -> table(file)
    }
    return BackupContent(
        read(calculations, BackupFile::readCalculations),
        read(notes, BackupFile::readNotes),
    )
}

/**
 * Importa [content]. Al mezclar, si hay conflictos de un tipo no se toca nada de ese tipo:
 * lo nuevo espera en el [ConflictStore] hasta resolverlos. [onProgress] recibe de 0 a 1 lo que va,
 * en el hilo que importa.
 */
fun AppDatabase.importBackup(
    content: BackupContent,
    mode: ImportMode,
    onProgress: (Float) -> Unit = {},
): ImportResult {
    var result = ImportResult()
    val total = (content.calculations.size + content.notes.size).toFloat()
    if (content.calculations.isNotEmpty()) {
        val repository = CalculationRepository(this)
        val (added, conflicts) = importInto(
            content.calculations, mode, repository::list, repository::replaceAll, repository::addAll,
            ConflictStore.calculations(this), Calculation::id, ::calculationsDiffer,
        ) { onProgress(it / total) }
        result = result.copy(calculations = added, calculationConflicts = conflicts)
    }
    if (content.notes.isNotEmpty()) {
        val repository = NoteRepository(this)
        val (added, conflicts) = importInto(
            content.notes, mode, repository::list, repository::replaceAll, repository::addAll,
            ConflictStore.notes(this), Note::id, ::notesDiffer,
        ) { onProgress((content.calculations.size + it) / total) }
        result = result.copy(notes = added, noteConflicts = conflicts)
    }
    return result
}

private fun <T> importInto(
    imported: List<T>,
    mode: ImportMode,
    list: () -> List<T>,
    replaceAll: (List<T>, onRows: (Int) -> Unit) -> Unit,
    addAll: (List<T>, onRows: (Int) -> Unit) -> Unit,
    store: ConflictStore<T>,
    id: (T) -> String,
    differ: (T, T) -> Boolean,
    onRows: (Int) -> Unit,
): Pair<Int, Int> {
    if (mode == ImportMode.REPLACE) {
        replaceAll(imported, onRows)
        return imported.size to 0
    }
    val plan = planMerge(list(), imported, id, differ)
    // Lo que ya estaba cuenta como hecho.
    val skipped = imported.size - plan.pendingAdd.size
    if (plan.conflicts.isEmpty()) addAll(plan.pendingAdd) { onRows(skipped + it) } else store.save(plan)
    return plan.pendingAdd.size to plan.conflicts.size
}
