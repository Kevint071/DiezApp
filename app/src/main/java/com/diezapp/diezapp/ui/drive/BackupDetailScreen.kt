package com.diezapp.diezapp.ui.drive

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.BackupContent
import com.diezapp.diezapp.data.BackupFile
import com.diezapp.diezapp.data.DriveException
import com.diezapp.diezapp.data.DriveFile
import com.diezapp.diezapp.data.ImportMode
import com.diezapp.diezapp.data.freshToken
import com.diezapp.diezapp.data.importBackup
import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.domain.clock
import com.diezapp.diezapp.domain.formatBytes
import com.diezapp.diezapp.domain.fullDate
import com.diezapp.diezapp.domain.inLocalZone
import com.diezapp.diezapp.domain.parseDateTime
import com.diezapp.diezapp.domain.relativeLabel
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.DialogBodyText
import com.diezapp.diezapp.ui.kit.DialogCancelButton
import com.diezapp.diezapp.ui.kit.DialogPrimaryButton
import com.diezapp.diezapp.ui.kit.DialogSecondaryButton
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezDialog
import com.diezapp.diezapp.ui.kit.ProgressDialog
import com.diezapp.diezapp.ui.kit.ScrollPage
import com.diezapp.diezapp.ui.kit.ToastKind
import com.diezapp.diezapp.ui.nav.Routes
import com.diezapp.diezapp.ui.shareFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

private const val DB_MIME = "application/octet-stream"
private const val NO_ACCESS = "No se pudo renovar el acceso a Google Drive"

/** `google_drive_backup_detail_page.py`: una copia y lo que se puede hacer con ella. */
@Composable
fun BackupDetailScreen() {
    val app = LocalApp.current
    val copy = remember { app.driveCopy }
    AppScreen(Routes.GOOGLE_DRIVE_BACKUP_DETAIL) {
        if (copy != null) {
            CopyPage(copy.first, copy.second)
        } else {
            LaunchedEffect(Unit) { app.go(Routes.GOOGLE_DRIVE_HISTORY) }
        }
    }
}

private enum class Dialog { NONE, IMPORT, MODE, DELETE }

@Composable
private fun CopyPage(account: DriveAccount, file: DriveFile) {
    val app = LocalApp.current
    val context = LocalContext.current
    val colors = Diez.colors
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf(Dialog.NONE) }
    var content by remember { mutableStateOf<BackupContent?>(null) }
    var pending by remember { mutableStateOf<File?>(null) }
    /** Lo que se está haciendo mientras se importa; null si no se está importando. */
    var waiting by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<Float?>(null) }
    val name = file.name ?: "backup.db"

    fun fail(message: String, failure: Exception) =
        app.showToast(message, ToastKind.Error, failure.message)

    /** Ejecuta [block] con un token vigente, fuera del hilo principal. */
    suspend fun <T> withToken(block: (token: String) -> T): T = withContext(Dispatchers.IO) {
        val token = freshToken(account, app.container.driveAccounts, app.container.driveApi)
            ?: throw DriveException(NO_ACCESS)
        block(token)
    }

    suspend fun download(): File {
        // Los nombres de Drive admiten `/`: aquí solo vale el último tramo.
        val target = File(File(context.cacheDir, "share").apply { mkdirs() }, File(name).name)
        withToken { app.container.driveApi.download(it, file.id, target) }
        return target
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(DB_MIME)) { uri ->
        app.container.resumeRoute.release()
        val source = pending
        pending = null
        if (uri != null && source != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { context.copyTo(source, uri) }
                    app.showToast("Copia guardada correctamente", ToastKind.Success)
                } catch (failure: IOException) {
                    fail("No se pudo descargar la copia", failure)
                } catch (failure: SecurityException) {
                    fail("No se pudo descargar la copia", failure)
                } finally {
                    source.delete()
                }
            }
        }
    }

    fun save() {
        scope.launch {
            try {
                pending = download()
                app.container.resumeRoute.hold(Routes.GOOGLE_DRIVE)
                saver.launch(name)
            } catch (failure: IOException) {
                fail("No se pudo descargar la copia", failure)
            } catch (failure: DriveException) {
                fail("No se pudo descargar la copia", failure)
            }
        }
    }

    fun share() {
        scope.launch {
            try {
                shareFile(context, download(), DB_MIME, "Compartir copia de seguridad")
            } catch (failure: IOException) {
                fail("No se pudo compartir la copia", failure)
            } catch (failure: DriveException) {
                fail("No se pudo compartir la copia", failure)
            }
        }
    }

    fun read() {
        progress = null
        waiting = "Descargando la copia…"
        scope.launch {
            try {
                val downloaded = download()
                content = withContext(Dispatchers.IO) {
                    try {
                        BackupContent(BackupFile.readCalculations(downloaded), BackupFile.readNotes(downloaded))
                    } finally {
                        downloaded.delete()
                    }
                }
                dialog = Dialog.MODE
            } catch (failure: IOException) {
                fail("No se pudo importar la copia", failure)
            } catch (failure: RuntimeException) {
                // Sin conexión, sin acceso o el archivo no es una copia válida.
                fail("No se pudo importar la copia", failure)
            } finally {
                waiting = null
            }
        }
    }

    fun import(mode: ImportMode) {
        val backup = content ?: return
        progress = null
        waiting = "Guardando…"
        scope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    app.container.database.importBackup(backup, mode) { progress = it }
                }
            } catch (failure: RuntimeException) {
                fail("No se pudo importar la copia", failure)
                return@launch
            } finally {
                waiting = null
            }
            val conflicts = buildList {
                if (result.calculationConflicts > 0) add("${result.calculationConflicts} de cálculos")
                if (result.noteConflicts > 0) add("${result.noteConflicts} de notas")
            }
            if (conflicts.isNotEmpty()) {
                app.conflictsKind = if (result.calculationConflicts > 0) "calculations" else "notes"
                app.showToast(
                    "Se detectaron conflictos ${conflicts.joinToString(" y ")}. Puedes resolverlos en Conflictos.",
                    ToastKind.Warning,
                )
                app.go(Routes.SETTINGS_CONFLICTS)
            } else if (mode == ImportMode.REPLACE) {
                app.showToast(
                    "Reemplazados ${backup.calculations.size} cálculos y ${backup.notes.size} notas",
                    ToastKind.Success,
                )
            } else {
                app.showToast(
                    "Agregados ${result.calculations} cálculos y ${result.notes} notas nuevos",
                    ToastKind.Success,
                )
            }
        }
    }

    fun delete() {
        scope.launch {
            try {
                withToken { app.container.driveApi.trash(it, file.id) }
                app.showToast("Copia eliminada de Google Drive", ToastKind.Success)
                app.go(Routes.GOOGLE_DRIVE_HISTORY)
            } catch (failure: DriveException) {
                // Sin acceso se dice tal cual, sin el título genérico.
                if (failure.message == NO_ACCESS) {
                    app.showToast(NO_ACCESS, ToastKind.Error)
                } else {
                    fail("No se pudo eliminar la copia", failure)
                }
            }
        }
    }

    val moment = (file.createdTime?.ifEmpty { null } ?: file.modifiedTime)?.let(::parseDateTime)?.inLocalZone()
    ScrollPage(top = 4.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Column(
                Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(64.dp).background(colors.heroBg, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.CloudDone, null, Modifier.size(30.dp), tint = colors.primary)
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    moment?.let { relativeLabel(it) } ?: "Fecha desconocida",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.W700,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    moment?.let { "${fullDate(it)} a las ${clock(it)}" } ?: "Sin fecha registrada",
                    color = colors.onSurfaceVariant,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            }
            Label("Detalles")
            BackupCard(Modifier.padding(bottom = 16.dp)) {
                DetailRow("Tamaño", formatBytes(file.size))
                Hairline(18)
                DetailRow("Cuenta", account.email)
                Hairline(18)
                DetailRow("Archivo", name)
            }
            Label("Acciones")
            BackupCard {
                ActionCell(
                    Icons.Outlined.Restore,
                    "Restaurar en la app",
                    "Trae los cálculos y notas de esta copia",
                ) { dialog = Dialog.IMPORT }
                Hairline(18)
                ActionCell(Icons.Outlined.Download, "Descargar", "Guarda el archivo en este dispositivo", onClick = ::save)
                Hairline(18)
                ActionCell(Icons.Outlined.Share, "Compartir", "Envía la copia a otra app", onClick = ::share)
            }
            Spacer(Modifier.height(20.dp))
            BackupCard {
                ActionCell(
                    Icons.Outlined.DeleteOutline,
                    "Eliminar de Drive",
                    "Envía el archivo a la papelera de Google Drive",
                    tone = colors.error,
                ) { dialog = Dialog.DELETE }
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    waiting?.let { ProgressDialog("Importando", it, progress) }
    val close = { dialog = Dialog.NONE }
    when (dialog) {
        Dialog.NONE -> {}
        Dialog.IMPORT -> DiezDialog(
            "Importar copia",
            close,
            modal = true,
            actions = {
                DialogCancelButton("Cancelar", close)
                DialogPrimaryButton("Importar y agregar", {
                    close()
                    read()
                })
            },
        ) { DialogBodyText("Se agregarán los cálculos y notas que todavía no existan en la app.") }
        Dialog.MODE -> DiezDialog(
            "¿Cómo quieres importar?",
            close,
            modal = true,
            actions = {
                DialogCancelButton("Cancelar", close)
                DialogSecondaryButton("Mezclar y revisar conflictos", {
                    close()
                    import(ImportMode.MERGE)
                })
                DialogPrimaryButton(
                    "Reemplazar todo",
                    {
                        close()
                        import(ImportMode.REPLACE)
                    },
                    destructive = true,
                )
            },
        ) {
            DialogBodyText(
                "Mezclar conserva tus datos y permite resolver choques. " +
                    "Reemplazar todo borra el contenido actual de cálculos y notas.",
            )
        }
        Dialog.DELETE -> DiezDialog(
            "Eliminar copia",
            close,
            modal = true,
            actions = {
                DialogCancelButton("Cancelar", close)
                DialogPrimaryButton(
                    "Eliminar",
                    {
                        close()
                        delete()
                    },
                    destructive = true,
                )
            },
        ) { DialogBodyText("¿Quieres enviar «$name» a la papelera?") }
    }
}

private fun Context.copyTo(source: File, uri: Uri) {
    val output = contentResolver.openOutputStream(uri, "wt") ?: throw IOException()
    output.use { to -> source.inputStream().use { it.copyTo(to) } }
}

@Composable
private fun Label(text: String) {
    Text(
        text.uppercase(),
        Modifier.padding(start = 4.dp, top = 4.dp, bottom = 8.dp),
        color = Diez.colors.onSurfaceVariant,
        fontSize = 11.sp,
        fontWeight = FontWeight.W700,
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        Text(label, color = Diez.colors.onSurfaceVariant, fontSize = 13.sp)
        Text(
            value,
            Modifier.weight(1f),
            fontSize = 13.sp,
            fontWeight = FontWeight.W500,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ActionCell(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tone: Color? = null,
    onClick: () -> Unit,
) {
    val colors = Diez.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 13.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = tone ?: colors.primary)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                color = tone ?: MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.W500,
            )
            Text(subtitle, color = colors.onSurfaceVariant, fontSize = 12.sp)
        }
        Icon(Icons.Filled.ChevronRight, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
}
