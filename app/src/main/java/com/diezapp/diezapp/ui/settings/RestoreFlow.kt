package com.diezapp.diezapp.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.diezapp.diezapp.data.BackupContent
import com.diezapp.diezapp.data.ImportMode
import com.diezapp.diezapp.data.ImportResult
import com.diezapp.diezapp.data.importBackup
import com.diezapp.diezapp.data.readBackup
import com.diezapp.diezapp.ui.AppState
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.DialogBodyText
import com.diezapp.diezapp.ui.kit.DialogCancelButton
import com.diezapp.diezapp.ui.kit.DialogPrimaryButton
import com.diezapp.diezapp.ui.kit.DialogRadio
import com.diezapp.diezapp.ui.kit.DiezDialog
import com.diezapp.diezapp.ui.kit.ProgressDialog
import com.diezapp.diezapp.ui.kit.ToastKind
import com.diezapp.diezapp.ui.nav.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

private enum class RestoreTarget(val label: String) {
    BOTH("Todo"), CALCULATIONS("Solo cálculos"), NOTES("Solo notas")
}

/** `120 cálculos y 1 nota` */
internal fun describeBackup(content: BackupContent): String {
    val calculations = content.calculations.size
    val notes = content.notes.size
    return "$calculations ${if (calculations == 1) "cálculo" else "cálculos"} y " +
        "$notes ${if (notes == 1) "nota" else "notas"}"
}

/** El texto del aviso al terminar de restaurar. */
internal fun restoreMessage(content: BackupContent, result: ImportResult, mode: ImportMode): String {
    val messages = mutableListOf<String>()
    if (result.calculationConflicts > 0) {
        messages += "${result.calculationConflicts} conflictos de cálculos"
    } else if (content.calculations.isNotEmpty()) {
        messages += "${result.calculations} cálculos ${if (mode == ImportMode.REPLACE) "restaurados" else "nuevos agregados"}"
    }
    if (result.noteConflicts > 0) {
        messages += "${result.noteConflicts} conflictos de notas"
    } else if (content.notes.isNotEmpty()) {
        messages += "${result.notes} notas ${if (mode == ImportMode.REPLACE) "restauradas" else "nuevas agregadas"}"
    }
    if (result.calculationConflicts + result.noteConflicts > 0) messages += "Resuélvelos para terminar"
    return messages.joinToString(". ")
}

/** Los conflictos nuevos pisarían a los pendientes, y con ellos lo que espera a entrar: primero se resuelven. */
private fun AppState.canRestore(): Boolean {
    val free = container.calculationConflicts.count() + container.noteConflicts.count() == 0
    if (!free) showToast("Resuelve los conflictos antes de restaurar", ToastKind.Warning)
    return free
}

/**
 * Restaura una copia, venga de donde venga: la lee, pregunta qué y cómo, y la guarda. `fetch` trae el
 * archivo a una copia privada, que se borra al leerla; `step` es lo que se muestra mientras tanto.
 */
@Composable
internal fun rememberRestore(): (step: String, fetch: suspend () -> File) -> Unit {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var content by remember { mutableStateOf<BackupContent?>(null) }
    /** Lo que se está haciendo; null si no hay nada en marcha. */
    var waiting by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<Float?>(null) }

    fun save(chosen: BackupContent, mode: ImportMode) {
        progress = null
        waiting = "Guardando…"
        scope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    app.container.database.importBackup(chosen, mode) { progress = it }
                }
            } catch (failure: RuntimeException) {
                // Filas que la base no admite.
                app.showToast("No se pudo restaurar la copia", ToastKind.Error, failure.message)
                return@launch
            } finally {
                waiting = null
            }
            val conflicts = result.calculationConflicts + result.noteConflicts > 0
            app.showToast(
                restoreMessage(chosen, result, mode),
                if (conflicts) ToastKind.Warning else ToastKind.Success,
            )
            if (conflicts) {
                app.conflictsKind = if (result.calculationConflicts > 0) "calculations" else "notes"
                app.go(Routes.SETTINGS_CONFLICTS)
            }
        }
    }

    waiting?.let { ProgressDialog("Restaurando", it, progress) }
    content?.let { read ->
        RestoreDialog(read, { content = null }) { chosen, mode ->
            content = null
            save(chosen, mode)
        }
    }
    return { step, fetch ->
        if (app.canRestore()) {
            progress = null
            waiting = step
            scope.launch {
                try {
                    val file = fetch()
                    val read = withContext(Dispatchers.IO) {
                        try {
                            readBackup(file, calculations = true, notes = true)
                        } finally {
                            file.delete()
                        }
                    }
                    if (read.calculations.isEmpty() && read.notes.isEmpty()) {
                        app.showToast("El archivo no es una copia válida o está vacío", ToastKind.Warning)
                    } else {
                        content = read
                    }
                } catch (failure: IOException) {
                    app.showToast("No se pudo abrir la copia", ToastKind.Error, failure.message)
                } catch (failure: RuntimeException) {
                    app.showToast("No se pudo abrir la copia", ToastKind.Error, failure.message)
                } finally {
                    waiting = null
                }
            }
        }
    }
}

/** Elige un archivo con el selector del sistema y lo restaura. */
@Composable
internal fun rememberRestoreFile(): () -> Unit {
    val app = LocalApp.current
    val context = LocalContext.current
    val restore = rememberRestore()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        app.container.resumeRoute.release()
        if (uri == null) return@rememberLauncherForActivityResult
        restore("Leyendo la copia…") {
            withContext(Dispatchers.IO) {
                // SQLite necesita un archivo propio; lo que llega es un flujo de otra app.
                val copy = File.createTempFile("import", ".db", context.cacheDir)
                try {
                    val input = context.contentResolver.openInputStream(uri) ?: throw IOException()
                    input.use { from -> copy.outputStream().use { from.copyTo(it) } }
                } catch (failure: Exception) {
                    copy.delete()
                    throw failure
                }
                copy
            }
        }
    }
    return {
        if (app.canRestore()) {
            app.container.resumeRoute.hold(Routes.BACKUP)
            picker.launch(arrayOf("*/*"))
        }
    }
}

@Composable
private fun RestoreDialog(
    content: BackupContent,
    onDismiss: () -> Unit,
    onRestore: (BackupContent, ImportMode) -> Unit,
) {
    var target by remember { mutableStateOf(RestoreTarget.BOTH) }
    var mode by remember { mutableStateOf(ImportMode.MERGE) }
    val chosen = BackupContent(
        if (target == RestoreTarget.NOTES) emptyList() else content.calculations,
        if (target == RestoreTarget.CALCULATIONS) emptyList() else content.notes,
    )
    val replace = mode == ImportMode.REPLACE
    DiezDialog(
        "Restaurar copia",
        onDismiss,
        modal = true,
        actions = {
            DialogCancelButton("Cancelar", onDismiss)
            DialogPrimaryButton("Restaurar", { onRestore(chosen, mode) }, destructive = replace)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DialogBodyText("Esta copia tiene ${describeBackup(content)}.")
            if (content.calculations.isNotEmpty() && content.notes.isNotEmpty()) {
                Column {
                    RestoreTarget.entries.forEach { DialogRadio(it.label, it == target) { target = it } }
                }
            }
            DialogBodyText("¿Qué hago con lo que ya tienes?")
            Column {
                DialogRadio("Mezclar", !replace) { mode = ImportMode.MERGE }
                DialogRadio("Reemplazar todo", replace) { mode = ImportMode.REPLACE }
            }
            DialogBodyText(
                if (replace) {
                    val lost = listOfNotNull(
                        "los cálculos".takeIf { chosen.calculations.isNotEmpty() },
                        "las notas".takeIf { chosen.notes.isNotEmpty() },
                    )
                    "Se borrarán ${lost.joinToString(" y ")} que hay ahora en la app."
                } else {
                    "Se agrega lo que falte. Si algo no coincide, eliges con qué versión quedarte."
                },
            )
        }
    }
}
