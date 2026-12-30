package com.diezapp.diezapp.ui.drive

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.AccountCheck
import com.diezapp.diezapp.data.AccountStatus
import com.diezapp.diezapp.data.BackupStatus
import com.diezapp.diezapp.data.checkAccount
import com.diezapp.diezapp.data.freshToken
import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.domain.formatInterval
import com.diezapp.diezapp.domain.parseInterval
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.AppState
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.DialogCancelButton
import com.diezapp.diezapp.ui.kit.DialogBodyText
import com.diezapp.diezapp.ui.kit.DialogPrimaryButton
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezButton
import com.diezapp.diezapp.ui.kit.DiezDialog
import com.diezapp.diezapp.ui.kit.DiezTextField
import com.diezapp.diezapp.ui.kit.ScrollPage
import com.diezapp.diezapp.ui.kit.SettingsCell
import com.diezapp.diezapp.ui.kit.ToastKind
import com.diezapp.diezapp.ui.nav.Routes
import com.diezapp.diezapp.ui.settings.Card
import com.diezapp.diezapp.ui.settings.CellDivider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** `ft.Colors.RED_600` y el rojo al 14 % de los avisos. */
internal val DangerRed = Color(0xFFE53935)
internal val DangerBackground = Color(0x24F44336)

@Composable
fun DriveAccountScreen() {
    val app = LocalApp.current
    val account = remember { app.container.driveAccounts.list().firstOrNull { it.id == app.driveAccountId } }
    AppScreen(Routes.GOOGLE_DRIVE_ACCOUNT) {
        if (account == null) Text("Cuenta no encontrada") else AccountPage(account)
    }
}

/** Renueva el token si hace falta y comprueba la cuenta y su carpeta. */
private suspend fun validate(app: AppState, account: DriveAccount): Pair<AccountCheck, String?> =
    withContext(Dispatchers.IO) {
        val container = app.container
        try {
            val token = freshToken(account, container.driveAccounts, container.driveApi)
                ?: return@withContext AccountCheck(AccountStatus.UNAUTHENTICATED) to null
            checkAccount(container.driveApi, token, account.email, account.folderId) to token
        } catch (_: RuntimeException) {
            AccountCheck(AccountStatus.UNAVAILABLE) to null
        }
    }

@Composable
private fun AccountPage(account: DriveAccount) {
    val app = LocalApp.current
    val colors = Diez.colors
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<AccountStatus?>(null) }
    var folderLabel by remember { mutableStateOf(account.folderName ?: "No hay carpeta configurada") }
    var unlinking by remember { mutableStateOf(false) }

    fun current() = app.container.driveAccounts.list().firstOrNull { it.id == account.id } ?: account

    fun apply(check: AccountCheck) {
        status = check.status
        val stored = current()
        if (check.status == AccountStatus.VALID) {
            if (check.folderName != stored.folderName) {
                app.container.driveAccounts.setFolder(stored.id, stored.folderId, check.folderName)
            }
            folderLabel = check.folderName.orEmpty()
        } else if (check.status == AccountStatus.NO_FOLDER) {
            app.container.driveAccounts.setFolder(stored.id, null, null)
            folderLabel = "No hay carpeta configurada"
        }
    }

    val picker = remember {
        FolderPicker(
            app,
            account.id,
            scope,
            authenticate = {
                val (check, token) = validate(app, current())
                apply(check)
                if (token == null || check.status == AccountStatus.UNAUTHENTICATED) {
                    app.showToast("No se pudo autenticar la cuenta", ToastKind.Error)
                    null
                } else {
                    token
                }
            },
            onPicked = { folderLabel = "Carpeta: $it" },
        )
    }

    LaunchedEffect(Unit) {
        val (check, _) = validate(app, account)
        apply(check)
        // El token ya está fresco: se adelanta la lista de carpetas.
        if (check.status == AccountStatus.VALID || check.status == AccountStatus.NO_FOLDER) picker.prefetch()
    }

    ScrollPage(top = 4.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Spacer(Modifier.height(16.dp))
            HeaderCard(account.email, status)
            SectionLabel("Configuración")
            Card {
                FrequencyCell()
                CellDivider()
                ManualBackup(account.id)
                CellDivider()
                SettingsCell(Icons.Outlined.History, "Copias realizadas") { app.go(Routes.GOOGLE_DRIVE_HISTORY) }
            }
            SectionLabel("Almacenamiento")
            Card {
                Row(
                    Modifier.fillMaxWidth().clickable { picker.open() }.padding(horizontal = 18.dp, vertical = 14.dp),
                    Arrangement.spacedBy(14.dp),
                    Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Folder, null, Modifier.size(22.dp), tint = colors.primary)
                    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                        Text("Carpeta de respaldo", fontSize = 15.sp, fontWeight = FontWeight.W500)
                        Text(
                            folderLabel,
                            color = colors.onSurfaceVariant,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = colors.onSurfaceVariant)
                }
            }
            SectionLabel("Cuenta")
            Card {
                DangerCell(Icons.Filled.LinkOff, "Desvincular cuenta") { unlinking = true }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    picker.Dialogs()
    if (unlinking) {
        DiezDialog(
            "Desvincular cuenta",
            { unlinking = false },
            modal = true,
            actions = {
                DialogCancelButton("No") { unlinking = false }
                DialogPrimaryButton(
                    "Sí",
                    {
                        unlinking = false
                        app.container.driveAccounts.remove(account.id)
                        app.go(Routes.GOOGLE_DRIVE)
                    },
                    destructive = true,
                )
            },
        ) { DialogBodyText("¿Seguro que quieres desvincular ${account.email}?") }
    }
}

@Composable
private fun HeaderCard(email: String, status: AccountStatus?) {
    val colors = Diez.colors
    val (label, tint, background) = when (status) {
        null -> Triple("Verificando...", colors.onSurfaceVariant, colors.divider)
        AccountStatus.VALID, AccountStatus.NO_FOLDER -> Triple("En línea", colors.primary, colors.heroBg)
        AccountStatus.UNAUTHENTICATED -> Triple("Sin autenticación", DangerRed, DangerBackground)
        else -> Triple("Sin conexión", DangerRed, DangerBackground)
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.cardBg).padding(18.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).background(colors.heroBg, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.AccountCircle, null, Modifier.size(28.dp), tint = colors.primary)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
            Text(email, fontSize = 16.sp, fontWeight = FontWeight.W600, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(
                Modifier.background(background, RoundedCornerShape(20.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                Arrangement.spacedBy(6.dp),
                Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).background(tint, CircleShape))
                Text(label, color = tint, fontSize = 13.sp, fontWeight = FontWeight.W600)
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp),
        color = Diez.colors.onSurfaceVariant,
        fontSize = 11.sp,
        fontWeight = FontWeight.W600,
    )
}

@Composable
private fun DangerCell(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = DangerRed)
        Text(title, color = DangerRed, fontSize = 15.sp, fontWeight = FontWeight.W500)
    }
}

@Composable
private fun FrequencyCell() {
    val app = LocalApp.current
    val colors = Diez.colors
    var interval by remember { mutableStateOf(app.container.settings.backupIntervalSeconds) }
    var editing by remember { mutableStateOf(false) }
    SettingsCell(Icons.Outlined.Schedule, "Frecuencia", formatInterval(interval)) { editing = true }
    if (!editing) return
    val seconds = interval ?: 0
    var days by remember { mutableStateOf((seconds / 86400).toString()) }
    var hours by remember { mutableStateOf((seconds % 86400 / 3600).toString()) }
    var minutes by remember { mutableStateOf((seconds % 3600 / 60).toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    DiezDialog(
        "Frecuencia de respaldo",
        { editing = false },
        actions = {
            DialogCancelButton("Cancelar") { editing = false }
            DialogPrimaryButton("Guardar", {
                val (total, message) = parseInterval(days, hours, minutes)
                error = message
                if (total != null) {
                    app.container.settings.backupIntervalSeconds = total
                    interval = total
                    editing = false
                }
            })
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val number = KeyboardOptions(keyboardType = KeyboardType.Number)
            for ((label, value, change) in listOf(
                Triple("Días", days) { it: String -> days = it },
                Triple("Horas", hours) { it: String -> hours = it },
                Triple("Minutos", minutes) { it: String -> minutes = it },
            )) {
                DiezTextField(
                    value,
                    change,
                    label,
                    colors.inputBorder,
                    colors.inputFocused,
                    Modifier.weight(1f),
                    keyboardOptions = number,
                )
            }
        }
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = colors.error, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ManualBackup(accountId: String) {
    val app = LocalApp.current
    val colors = Diez.colors
    var confirming by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }

    fun backup() {
        running = true
        // La copia sigue aunque se salga de la pantalla.
        app.container.background.launch {
            val result = runCatching { app.container.driveBackup.run(setOf(accountId)) }.getOrNull()
            withContext(Dispatchers.Main) {
                running = false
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

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.CloudUpload, null, Modifier.size(22.dp), tint = colors.primary)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text("Respaldo manual", fontSize = 15.sp, fontWeight = FontWeight.W500)
            Text("Guarda una copia en tus cuentas vinculadas", color = colors.onSurfaceVariant, fontSize = 12.sp)
        }
        DiezButton(
            { confirming = true },
            container = MaterialTheme.colorScheme.secondaryContainer,
            content = MaterialTheme.colorScheme.onSecondaryContainer,
            radius = 10.dp,
            enabled = !running,
            horizontal = 12.dp,
        ) {
            if (running) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Outlined.CloudUpload, null, Modifier.size(18.dp))
            }
            Text("Respaldar ahora", fontSize = 13.sp, fontWeight = FontWeight.W600)
        }
    }
    if (confirming) {
        DiezDialog(
            "Respaldar ahora",
            { confirming = false },
            modal = true,
            actions = {
                DialogCancelButton("Cancelar") { confirming = false }
                DialogPrimaryButton("Respaldar", {
                    confirming = false
                    backup()
                })
            },
        ) { DialogBodyText("¿Harás un backup seguro?") }
    }
}
