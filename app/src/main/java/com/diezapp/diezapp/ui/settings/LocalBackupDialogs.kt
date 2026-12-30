package com.diezapp.diezapp.ui.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.diezapp.diezapp.data.BackupContent
import com.diezapp.diezapp.data.BackupFile
import com.diezapp.diezapp.data.ImportMode
import com.diezapp.diezapp.data.ImportResult
import com.diezapp.diezapp.data.importBackup
import com.diezapp.diezapp.data.readBackup
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.DialogBodyText
import com.diezapp.diezapp.ui.kit.DialogCancelButton
import com.diezapp.diezapp.ui.kit.DialogPrimaryButton
import com.diezapp.diezapp.ui.kit.DialogRadio
import com.diezapp.diezapp.ui.kit.DiezDialog
import com.diezapp.diezapp.ui.kit.ProgressDialog
import com.diezapp.diezapp.ui.kit.ToastKind
import com.diezapp.diezapp.ui.nav.Routes
import com.diezapp.diezapp.ui.shareFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val DB_MIME = "application/octet-stream"
private val BACKUP_NAME = DateTimeFormatter.ofPattern("'respaldo_'uuuu_MM_dd_HH_mm_ss'.db'", Locale.US)

internal enum class BackupTarget(val label: String) {
    NOTES("Notas"), CALCULATIONS("Cálculos"), BOTH("Ambas");

    val calculations get() = this != NOTES
    val notes get() = this != CALCULATIONS
}

/** El texto del aviso al terminar de importar. */
internal fun importMessage(content: BackupContent, result: ImportResult, mode: ImportMode): String {
    val messages = mutableListOf<String>()
    if (result.calculationConflicts > 0) {
        messages += "${result.calculationConflicts} conflictos de cálculos"
    } else if (content.calculations.isNotEmpty()) {
        messages += "${result.calculations} cálculos ${if (mode == ImportMode.REPLACE) "importados" else "nuevos agregados"}"
    }
    if (result.noteConflicts > 0) {
        messages += "${result.noteConflicts} conflictos de notas"
    } else if (content.notes.isNotEmpty()) {
        messages += "${result.notes} notas ${if (mode == ImportMode.REPLACE) "importadas" else "nuevas agregadas"}"
    }
    if (result.calculationConflicts + result.noteConflicts > 0) messages += "Resuélvelos abajo"
    return messages.joinToString(". ")
}

/** La carpeta que `FileProvider` deja compartir. */
private fun Context.shareDirectory() = File(cacheDir, "share").apply { mkdirs() }

/** `confirm_export`: comparte la copia o la guarda donde elija el selector del sistema. */
@Composable
internal fun rememberExport(): (BackupTarget, save: Boolean) -> Unit {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<File?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(DB_MIME)) { uri ->
        app.container.resumeRoute.release()
        val file = pending
        pending = null
        if (uri != null && file != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) { context.write(file, uri) }
                if (saved) {
                    app.showToast("Copia guardada correctamente", ToastKind.Success)
                } else {
                    app.showToast("No se pudo guardar la copia", ToastKind.Error)
                }
            }
        }
    }
    return { target, save ->
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                val calculations = if (target.calculations) app.container.calculations.list() else emptyList()
                val notes = if (target.notes) app.container.notes.list() else emptyList()
                if (calculations.isEmpty() && notes.isEmpty()) return@withContext null
                File(context.shareDirectory(), BACKUP_NAME.format(LocalDateTime.now())).also {
                    it.delete()
                    if (target.calculations) BackupFile.exportCalculations(it, calculations)
                    if (target.notes) BackupFile.exportNotes(it, notes)
                }
            }
            when {
                file == null -> app.showToast("No hay datos guardados para exportar", ToastKind.Warning)
                save -> {
                    pending = file
                    app.container.resumeRoute.hold(Routes.SETTINGS)
                    saver.launch(file.name)
                }
                else -> shareFile(context, file, DB_MIME, "Exportar copia de seguridad")
            }
        }
    }
}

private fun Context.write(file: File, uri: Uri): Boolean = try {
    contentResolver.openOutputStream(uri, "wt")?.use { output ->
        file.inputStream().use { it.copyTo(output) }
        true
    } ?: false
} catch (_: IOException) {
    false
} catch (_: SecurityException) {
    false
}

/** `confirm_import`: elige el archivo y lo importa. [onDone] corre si algo cambió. */
@Composable
internal fun rememberImport(onDone: () -> Unit): (BackupTarget, ImportMode) -> Unit {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Pair<BackupTarget, ImportMode>?>(null) }
    var importing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        app.container.resumeRoute.release()
        val (target, mode) = pending ?: return@rememberLauncherForActivityResult
        pending = null
        if (uri == null) return@rememberLauncherForActivityResult
        progress = null
        importing = true
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                // SQLite necesita un archivo propio; lo que llega es un flujo de otra app.
                val copy = File.createTempFile("import", ".db", context.cacheDir)
                try {
                    val input = context.contentResolver.openInputStream(uri) ?: throw IOException()
                    input.use { from -> copy.outputStream().use { from.copyTo(it) } }
                    val content = readBackup(copy, target.calculations, target.notes)
                    if (content.calculations.isEmpty() && content.notes.isEmpty()) {
                        content to null
                    } else {
                        content to app.container.database.importBackup(content, mode) { progress = it }
                    }
                } catch (_: IOException) {
                    null
                } catch (_: RuntimeException) {
                    // Archivo inválido o con filas que la base no admite.
                    null
                } finally {
                    copy.delete()
                }
            }
            importing = false
            if (outcome == null) {
                app.showToast("Archivo SQLite inválido", ToastKind.Error)
                return@launch
            }
            val (content, result) = outcome
            if (result == null) {
                app.showToast("El archivo no contiene datos para importar", ToastKind.Warning)
                return@launch
            }
            val conflicts = result.calculationConflicts + result.noteConflicts > 0
            app.showToast(
                importMessage(content, result, mode),
                if (conflicts) ToastKind.Warning else ToastKind.Success,
            )
            onDone()
        }
    }
    if (importing) {
        ProgressDialog("Importando", if (progress == null) "Leyendo la copia…" else "Guardando…", progress)
    }
    return { target, mode ->
        if ((target.calculations && app.container.calculationConflicts.count() > 0) ||
            (target.notes && app.container.noteConflicts.count() > 0)
        ) {
            app.showToast("Resuelve los conflictos antes de importar", ToastKind.Warning)
        } else {
            pending = target to mode
            app.container.resumeRoute.hold(Routes.SETTINGS)
            picker.launch(arrayOf("*/*"))
        }
    }
}

@Composable
internal fun ExportDialog(onDismiss: () -> Unit, onExport: (BackupTarget, save: Boolean) -> Unit) {
    var target by remember { mutableStateOf(BackupTarget.BOTH) }
    var save by remember { mutableStateOf(false) }
    DiezDialog(
        "Exportar",
        onDismiss,
        modal = true,
        actions = {
            DialogCancelButton("Cancelar", onDismiss)
            DialogPrimaryButton("Exportar", {
                onDismiss()
                onExport(target, save)
            })
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DialogBodyText("¿Qué deseas exportar?")
            TargetRadios(target) { target = it }
            DialogBodyText("¿Qué deseas hacer con el archivo?")
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DialogRadio("Compartir", !save) { save = false }
                DialogRadio("Guardar en el dispositivo", save) { save = true }
            }
        }
    }
}

@Composable
internal fun ImportDialog(onDismiss: () -> Unit, onImport: (BackupTarget, ImportMode) -> Unit) {
    var target by remember { mutableStateOf(BackupTarget.BOTH) }
    var mode by remember { mutableStateOf(ImportMode.MERGE) }
    DiezDialog(
        "Importar",
        onDismiss,
        modal = true,
        actions = {
            DialogCancelButton("Cancelar", onDismiss)
            DialogPrimaryButton("Aceptar", {
                onDismiss()
                onImport(target, mode)
            })
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DialogBodyText("¿Qué deseas importar?")
            TargetRadios(target) { target = it }
            Spacer(Modifier.height(4.dp))
            DialogBodyText("¿Cómo deseas importar?")
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DialogRadio("Reemplazar todo", mode == ImportMode.REPLACE) { mode = ImportMode.REPLACE }
                DialogRadio("Mezclar con existentes", mode == ImportMode.MERGE) { mode = ImportMode.MERGE }
            }
        }
    }
}

@Composable
private fun TargetRadios(selected: BackupTarget, onPick: (BackupTarget) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BackupTarget.entries.forEach { DialogRadio(it.label, it == selected) { onPick(it) } }
    }
}
