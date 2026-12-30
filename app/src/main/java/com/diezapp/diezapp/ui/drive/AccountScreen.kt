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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.AccountCheck
import com.diezapp.diezapp.data.AccountStatus
import com.diezapp.diezapp.data.checkAccount
import com.diezapp.diezapp.data.freshToken
import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.AppState
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.DialogCancelButton
import com.diezapp.diezapp.ui.kit.DialogBodyText
import com.diezapp.diezapp.ui.kit.DialogPrimaryButton
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezDialog
import com.diezapp.diezapp.ui.kit.ScrollPage
import com.diezapp.diezapp.ui.nav.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<AccountStatus?>(null) }
    var folder by remember { mutableStateOf(account.folderName) }
    var attempt by remember { mutableIntStateOf(0) }
    var unlinking by remember { mutableStateOf(false) }

    fun current() = app.container.driveAccounts.list().firstOrNull { it.id == account.id } ?: account

    fun apply(check: AccountCheck) {
        status = check.status
        val stored = current()
        if (check.status == AccountStatus.VALID) {
            if (check.folderName != stored.folderName) {
                app.container.driveAccounts.setFolder(stored.id, stored.folderId, check.folderName)
            }
            folder = check.folderName
        } else if (check.status == AccountStatus.NO_FOLDER) {
            app.container.driveAccounts.setFolder(stored.id, null, null)
            folder = null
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
                token.takeUnless { check.status == AccountStatus.UNAUTHENTICATED }
            },
            onFolderChange = {
                folder = it
                status = if (it == null) AccountStatus.NO_FOLDER else AccountStatus.VALID
            },
        )
    }

    LaunchedEffect(attempt) {
        status = null
        val (check, _) = validate(app, current())
        apply(check)
        // El token ya está fresco: se adelanta la lista de carpetas.
        if (check.status == AccountStatus.VALID || check.status == AccountStatus.NO_FOLDER) picker.prefetch()
    }

    ScrollPage(top = 4.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            AccountHeader(account.email, status) { attempt++ }
            BackupCard {
                ActionCell(Icons.Outlined.Folder, "Carpeta de respaldo", folder ?: "Sin elegir") { picker.open() }
            }
            Spacer(Modifier.height(20.dp))
            BackupCard {
                ActionCell(
                    Icons.Filled.LinkOff,
                    "Desvincular cuenta",
                    "Las copias que ya están en Drive no se borran",
                    tone = Diez.colors.error,
                ) { unlinking = true }
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    picker.Dialogs()
    if (unlinking) {
        DiezDialog(
            "Desvincular cuenta",
            { unlinking = false },
            modal = true,
            actions = {
                DialogCancelButton("Cancelar") { unlinking = false }
                DialogPrimaryButton(
                    "Desvincular",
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

/** La cuenta y si puede hacer copias ahora; [status] null: aún se está comprobando. */
@Composable
private fun AccountHeader(email: String, status: AccountStatus?, onRetry: () -> Unit) {
    val colors = Diez.colors
    val (icon, message) = when (status) {
        null -> null to "Comprobando la cuenta…"
        AccountStatus.VALID -> Icons.Outlined.CloudDone to "Lista para hacer copias"
        AccountStatus.NO_FOLDER -> Icons.Outlined.FolderOff to "Elige una carpeta para hacer copias"
        // Sin red tampoco se puede renovar el acceso: por eso se nombran las dos causas.
        AccountStatus.UNAUTHENTICATED ->
            Icons.Outlined.PersonOff to "No se pudo entrar en la cuenta. Revisa tu conexión o vuelve a vincularla."
        AccountStatus.UNAVAILABLE ->
            Icons.Outlined.CloudOff to "No se pudo conectar con Google Drive. Revisa tu conexión."
        AccountStatus.FOLDER_UNAVAILABLE ->
            Icons.Outlined.FolderOff to "No se pudo comprobar la carpeta en Google Drive."
    }
    val (tint, background) = when (status) {
        null, AccountStatus.VALID -> colors.primary to colors.heroBg
        AccountStatus.NO_FOLDER -> colors.warning to colors.warningBg
        else -> colors.error to colors.errorBg
    }
    val failed = tint == colors.error
    Column(
        Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(64.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
            if (icon == null) {
                CircularProgressIndicator(Modifier.size(28.dp), tint, strokeWidth = 3.dp)
            } else {
                Icon(icon, null, Modifier.size(30.dp), tint = tint)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(email, fontSize = 20.sp, fontWeight = FontWeight.W700, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(
            message,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = if (failed || status == AccountStatus.NO_FOLDER) tint else colors.onSurfaceVariant,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
        if (failed) {
            Spacer(Modifier.height(16.dp))
            RetryButton(onRetry)
        }
    }
}

/** Una celda con su estado debajo del título. */
@Composable
internal fun DetailCell(
    icon: ImageVector,
    title: String,
    detail: String,
    detailColor: Color = Diez.colors.onSurfaceVariant,
    onClick: () -> Unit,
) {
    val colors = Diez.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = colors.primary)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                fontSize = 15.sp,
                fontWeight = FontWeight.W500,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(detail, color = detailColor, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Filled.ChevronRight, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
}

/** Una acción de la tarjeta: icono y texto del mismo color. */
@Composable
internal fun TintedCell(icon: ImageVector, title: String, tint: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = tint)
        Text(title, color = tint, fontSize = 15.sp, fontWeight = FontWeight.W500)
    }
}
