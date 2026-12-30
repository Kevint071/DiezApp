package com.diezapp.diezapp.ui.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Note
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.SyncProblem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.BackupFile
import com.diezapp.diezapp.data.BackupProgress
import com.diezapp.diezapp.data.BackupStatus
import com.diezapp.diezapp.data.MIN_BACKUP_INTERVAL
import com.diezapp.diezapp.domain.formatInterval
import com.diezapp.diezapp.domain.inLocalZone
import com.diezapp.diezapp.domain.relativeLabel
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.drive.BackupProgressDialog
import com.diezapp.diezapp.ui.kit.DialogCancelButton
import com.diezapp.diezapp.ui.kit.DialogOptionPadding
import com.diezapp.diezapp.ui.kit.DialogPrimaryButton
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezButton
import com.diezapp.diezapp.ui.kit.DiezDialog
import com.diezapp.diezapp.ui.kit.NumberWheel
import com.diezapp.diezapp.ui.kit.ProgressDialog
import com.diezapp.diezapp.ui.kit.ScrollPage
import com.diezapp.diezapp.ui.kit.SettingsCell
import com.diezapp.diezapp.ui.kit.WheelRowHeight
import com.diezapp.diezapp.ui.kit.WheelWidth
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

private enum class Choice { CREATE, RESTORE, CONFLICTS }

/** Todo lo de las copias: crearlas y restaurarlas, en Drive o en un archivo. */
@Composable
fun BackupScreen() {
    val app = LocalApp.current
    val colors = Diez.colors
    val container = app.container
    val accounts = remember { container.driveAccounts.list() }
    val ready = accounts.filter { !it.folderId.isNullOrEmpty() }
    val calculationConflicts = remember { container.calculationConflicts.count() }
    val noteConflicts = remember { container.noteConflicts.count() }
    val conflicts = calculationConflicts + noteConflicts
    // Sube al terminar una copia, para volver a leer la fecha.
    var version by remember { mutableIntStateOf(0) }
    val last = remember(version) { container.settings.lastBackupAt?.inLocalZone() }
    var choice by remember { mutableStateOf<Choice?>(null) }
    /** Null si no se está subiendo una copia a Drive. */
    var progress by remember { mutableStateOf<BackupProgress?>(null) }
    var hidden by remember { mutableStateOf(false) }

    val saveOrShare = rememberFileCopy()
    val restoreFile = rememberRestoreFile()

    fun upload() {
        progress = BackupProgress("Preparando la copia…")
        hidden = false
        // La copia sigue aunque se salga de la pantalla.
        container.background.launch {
            val result = runCatching {
                container.driveBackup.run(ready.map { it.id }.toSet()) { progress = it }
            }.getOrNull()
            withContext(Dispatchers.Main) {
                progress = null
                version++
                when (result?.status) {
                    BackupStatus.SKIPPED ->
                        app.showToast(result.message ?: "No hay cuentas configuradas", ToastKind.Warning)
                    BackupStatus.SUCCESS -> app.showToast("Copia de seguridad completada", ToastKind.Success)
                    BackupStatus.PARTIAL -> app.showToast("Copia parcial: alguna cuenta falló", ToastKind.Warning)
                    else -> app.showToast("No se pudo completar la copia de seguridad", ToastKind.Error)
                }
            }
        }
    }

    fun openConflicts(kind: String) {
        app.conflictsKind = kind
        app.go(Routes.SETTINGS_CONFLICTS)
    }

    AppScreen(Routes.BACKUP) {
        ScrollPage(top = 4.dp) {
            Column(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp)
                    .semantics(mergeDescendants = true) {},
                Arrangement.spacedBy(4.dp),
                Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.padding(bottom = 10.dp).size(64.dp).background(colors.heroBg, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (last == null) Icons.Outlined.Cloud else Icons.Outlined.CloudDone,
                        null,
                        Modifier.size(30.dp),
                        tint = colors.primary,
                    )
                }
                Text(
                    last?.let { relativeLabel(it).replaceFirstChar(Char::uppercaseChar) }
                        ?: "Aún no hay copias en Drive",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.W700,
                    textAlign = TextAlign.Center,
                )
                Text(
                    if (last == null) "Cada copia guarda todos tus cálculos y notas" else "Última copia en Drive",
                    color = colors.onSurfaceVariant,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            }
            Row(Modifier.padding(horizontal = 24.dp, vertical = 24.dp), Arrangement.spacedBy(12.dp)) {
                val uploading = progress != null
                DiezButton(
                    { if (uploading) hidden = false else choice = Choice.CREATE },
                    container = colors.primary,
                    content = colors.onPrimary,
                    modifier = Modifier.weight(1f),
                    radius = 12.dp,
                    horizontal = 12.dp,
                ) {
                    if (uploading) {
                        CircularProgressIndicator(Modifier.size(16.dp), colors.onPrimary, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.CloudUpload, null, Modifier.size(18.dp))
                    }
                    Text(
                        if (uploading) "Ver progreso" else "Crear copia",
                        Modifier.padding(vertical = 14.dp),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                DiezButton(
                    { choice = Choice.RESTORE },
                    container = Color.Transparent,
                    content = colors.primary,
                    modifier = Modifier.weight(1f).border(1.dp, colors.outline, RoundedCornerShape(12.dp)),
                    radius = 12.dp,
                    horizontal = 12.dp,
                ) {
                    Icon(Icons.Outlined.Restore, null, Modifier.size(18.dp))
                    Text("Restaurar", Modifier.padding(vertical = 14.dp), fontWeight = FontWeight.SemiBold)
                }
            }
            // Con los 18 de cada celda, los iconos quedan a 24 como los botones.
            Column(Modifier.padding(start = 6.dp, end = 6.dp, bottom = 24.dp)) {
                if (conflicts > 0) {
                    SettingsCell(
                        Icons.Outlined.SyncProblem,
                        "$conflicts ${if (conflicts == 1) "conflicto" else "conflictos"} por resolver",
                    ) {
                        when {
                            noteConflicts == 0 -> openConflicts("calculations")
                            calculationConflicts == 0 -> openConflicts("notes")
                            else -> choice = Choice.CONFLICTS
                        }
                    }
                }
                FrequencyCell()
                SettingsCell(
                    Icons.Outlined.AccountCircle,
                    "Cuentas de Google",
                    if (accounts.isEmpty()) "Ninguna" else "${accounts.size}",
                ) { app.go(Routes.GOOGLE_DRIVE) }
            }
        }
    }

    progress?.let { if (!hidden) BackupProgressDialog(it) { hidden = true } }
    val close = { choice = null }
    when (choice) {
        null -> {}
        Choice.CREATE -> OptionsDialog("Crear copia", close) {
            DialogOption(
                "Google Drive",
                Icons.Outlined.Cloud,
                when {
                    accounts.isEmpty() -> "Conecta una cuenta primero"
                    ready.isEmpty() -> "Elige una carpeta en tu cuenta"
                    else -> ready.joinToString(" y ") { it.email }
                },
            ) {
                close()
                if (ready.isEmpty()) app.go(Routes.GOOGLE_DRIVE) else upload()
            }
            DialogOption("Guardar en el teléfono", Icons.Outlined.Smartphone, "Elige dónde dejar el archivo") {
                close()
                saveOrShare(true)
            }
            DialogOption("Compartir", Icons.Outlined.Share, "Envía el archivo a otra app") {
                close()
                saveOrShare(false)
            }
        }
        Choice.RESTORE -> OptionsDialog("Restaurar desde", close) {
            if (accounts.isEmpty()) {
                DialogOption("Google Drive", Icons.Outlined.Cloud, "Conecta una cuenta primero") {
                    close()
                    app.go(Routes.GOOGLE_DRIVE)
                }
            }
            accounts.forEach { account ->
                DialogOption("Google Drive", Icons.Outlined.Cloud, account.email) {
                    close()
                    app.driveAccountId = account.id
                    app.go(Routes.GOOGLE_DRIVE_HISTORY)
                }
            }
            DialogOption("Un archivo", Icons.Outlined.FolderOpen, "Una copia guardada o que te enviaron") {
                close()
                restoreFile()
            }
        }
        Choice.CONFLICTS -> OptionsDialog("Resolver conflictos", close) {
            DialogOption("Cálculos", Icons.Outlined.Calculate, "$calculationConflicts pendientes") {
                close()
                openConflicts("calculations")
            }
            DialogOption("Notas", Icons.AutoMirrored.Outlined.Note, "$noteConflicts pendientes") {
                close()
                openConflicts("notes")
            }
        }
    }
}

@Composable
private fun OptionsDialog(title: String, onDismiss: () -> Unit, options: @Composable () -> Unit) {
    DiezDialog(title, onDismiss, contentPadding = DialogOptionPadding, actions = {}) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { options() }
    }
}

@Composable
private fun DialogOption(label: String, icon: ImageVector, subtitle: String, onClick: () -> Unit) {
    val colors = Diez.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
        Column {
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = colors.onSurfaceVariant, fontSize = 12.sp)
        }
    }
}

@Composable
private fun FrequencyCell() {
    val app = LocalApp.current
    val colors = Diez.colors
    var interval by remember { mutableStateOf(app.container.settings.backupIntervalSeconds) }
    var editing by remember { mutableStateOf(false) }
    SettingsCell(Icons.Outlined.Schedule, "Copia automática", formatInterval(interval)) { editing = true }
    if (!editing) return
    var days by remember { mutableIntStateOf(interval / 86400) }
    var hours by remember { mutableIntStateOf(interval % 86400 / 3600) }
    var minutes by remember { mutableIntStateOf(interval % 3600 / 60) }
    val total = days * 86400 + hours * 3600 + minutes * 60
    val tooShort = total < MIN_BACKUP_INTERVAL
    /** Se intentó guardar así: el aviso se queda hasta que la frecuencia valga. */
    var rejected by remember { mutableStateOf(false) }
    if (!tooShort) rejected = false
    val title = "Copiar en Drive cada"
    DiezDialog(
        title,
        { editing = false },
        // Más grande que el de los demás diálogos, para destacar sobre los nombres de las ruedas.
        header = { Text(title, color = colors.onSurface, fontSize = 21.sp, fontWeight = FontWeight.Bold) },
        actions = {
            DialogCancelButton("Cancelar") { editing = false }
            DialogPrimaryButton("Guardar", {
                if (tooShort) {
                    rejected = true
                } else {
                    app.container.settings.backupIntervalSeconds = total
                    interval = total
                    editing = false
                }
            })
        },
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.SpaceEvenly) {
            listOf("Días", "Horas", "Minutos").forEach {
                Text(
                    it,
                    // La rueda ya dice su nombre a TalkBack.
                    Modifier.width(WheelWidth).clearAndSetSemantics {},
                    color = colors.onSurface,
                    // En dp, como los números: «Minutos» tiene que caber en el ancho de su rueda.
                    fontSize = with(LocalDensity.current) { 17.dp.toSp() },
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.fillMaxWidth().height(WheelRowHeight)
                    .background(colors.primary.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
            )
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                // Los días no dan la vuelta: un giro de más desde 0 dejaría un año entero sin copias.
                NumberWheel("Días", 366, days, loop = false) { days = it }
                NumberWheel("Horas", 24, hours) { hours = it }
                NumberWheel("Minutos", 60, minutes) { minutes = it }
            }
        }
        AnimatedVisibility(rejected) {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(18.dp), tint = colors.error)
                Text("Elige 8 horas o más", color = colors.error, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/** La copia en un archivo: la guarda donde elija el selector del sistema o la comparte. */
@Composable
private fun rememberFileCopy(): (save: Boolean) -> Unit {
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
    var preparing by remember { mutableStateOf(false) }
    if (preparing) ProgressDialog("Copia de seguridad", "Preparando la copia…", null)
    return { save ->
        preparing = true
        scope.launch {
            val file = try {
                withContext(Dispatchers.IO) {
                    val calculations = app.container.calculations.list()
                    val notes = app.container.notes.list()
                    if (calculations.isEmpty() && notes.isEmpty()) return@withContext null
                    // La carpeta que `FileProvider` deja compartir.
                    val directory = File(context.cacheDir, "share").apply { mkdirs() }
                    File(directory, BACKUP_NAME.format(LocalDateTime.now())).also {
                        it.delete()
                        BackupFile.exportCalculations(it, calculations)
                        BackupFile.exportNotes(it, notes)
                    }
                }
            } finally {
                preparing = false
            }
            when {
                file == null -> app.showToast("Aún no hay cálculos ni notas que copiar", ToastKind.Warning)
                save -> {
                    pending = file
                    app.container.resumeRoute.hold(Routes.BACKUP)
                    saver.launch(file.name)
                }
                else -> shareFile(context, file, DB_MIME, "Compartir copia de seguridad")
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
