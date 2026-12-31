package com.diezapp.diezapp.ui.drive

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.AccountCheck
import com.diezapp.diezapp.data.AccountStatus
import com.diezapp.diezapp.data.DriveStorage
import com.diezapp.diezapp.data.checkAccount
import com.diezapp.diezapp.data.freshToken
import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.domain.formatBytes
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.AppState
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.DialogCancelButton
import com.diezapp.diezapp.ui.kit.DialogBodyText
import com.diezapp.diezapp.ui.kit.DialogPrimaryButton
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezDialog
import com.diezapp.diezapp.ui.kit.ScrollPage
import com.diezapp.diezapp.ui.kit.eased
import com.diezapp.diezapp.ui.kit.progress
import com.diezapp.diezapp.ui.nav.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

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
    var storage by remember { mutableStateOf<DriveStorage?>(null) }
    /** No cabe otra copia en la cuenta. */
    var full by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var unlinking by remember { mutableStateOf(false) }

    fun current() = app.container.driveAccounts.list().firstOrNull { it.id == account.id } ?: account

    fun apply(check: AccountCheck) {
        status = check.status
        storage = check.storage
        full = check.storage?.let { it.free < app.container.copySize } ?: false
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
        AccountHeader(account.email, status, full) { attempt++ }
        // Con los 18 de cada fila, los iconos quedan a 24.
        Column(Modifier.padding(start = 6.dp, end = 6.dp, bottom = 24.dp)) {
            // Mientras se comprueba guarda el sitio, para que las filas no salten.
            val shown = storage.takeIf { status != null }
            if (status == null || shown != null) StorageRow(shown, full && shown != null)
            ActionCell(Icons.Outlined.Folder, "Carpeta de respaldo", folder ?: "Sin elegir") { picker.open() }
            ActionCell(
                Icons.Filled.LinkOff,
                "Desvincular cuenta",
                "Las copias que ya están en Drive no se borran",
                tone = Diez.colors.error,
            ) { unlinking = true }
            // Mientras vuelve a comprobar se queda, para que no parpadee.
            if (full && (status == null || status == AccountStatus.VALID)) {
                Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
                    RetryButton("Comprobar espacio") { attempt++ }
                }
            }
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

/** Lo que queda libre en la cuenta, en rojo si [full]; [storage] null: aún se está comprobando. */
@Composable
private fun StorageRow(storage: DriveStorage?, full: Boolean) {
    val colors = Diez.colors
    // La barra se llena y, si no cabe, se va poniendo roja.
    val used by animateFloatAsState(
        if (storage == null) 0f else (storage.used.toFloat() / storage.limit).coerceIn(0f, 1f),
        tween(900),
        label = "used",
    )
    val tint by animateColorAsState(if (full) colors.error else colors.primary, tween(900), label = "tint")
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 18.dp, vertical = 13.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Cloud, null, Modifier.size(22.dp), tint = tint)
        Column(Modifier.weight(1f)) {
            Text("Almacenamiento", fontSize = 15.sp, fontWeight = FontWeight.W500)
            LinearProgressIndicator(
                { used },
                // El texto de abajo ya lo dice.
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp).height(6.dp).clearAndSetSemantics {},
                color = tint,
                trackColor = colors.outline,
                drawStopIndicator = {},
            )
            Text(
                if (storage == null) {
                    "Comprobando…"
                } else {
                    "${formatBytes("${storage.free}")} libres de ${formatBytes("${storage.limit}")}"
                },
                color = if (full) colors.error else colors.onSurfaceVariant,
                fontSize = 12.sp,
            )
        }
    }
}

/** La nube sin espacio: se tacha con una x trazo a trazo, se sacude y suelta una onda. */
@Composable
private fun NoSpaceBadge() {
    val colors = Diez.colors
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) { time.animateTo(1f, tween(1200, easing = LinearEasing)) }
    Box(
        Modifier
            .size(64.dp)
            .graphicsLayer {
                // Tres vaivenes que se van apagando.
                val shake = progress(time.value, 0.45f, 0.85f)
                translationX = 7.dp.toPx() * (1f - shake) * sin(6 * PI * shake).toFloat()
            }
            .drawBehind {
                val ripple = progress(time.value, 0.45f, 1f)
                if (ripple > 0f && ripple < 1f) {
                    val radius = size.minDimension / 2 + 18.dp.toPx() * ripple
                    drawCircle(colors.error, radius, alpha = 0.6f * (1f - ripple), style = Stroke(2.dp.toPx()))
                }
                drawCircle(colors.errorBg)
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.Cloud, null, Modifier.size(36.dp), tint = colors.error)
        Canvas(Modifier.size(36.dp)) {
            // El hueco de la nube queda un poco por debajo del centro.
            val middle = Offset(center.x, size.height * 0.53f)
            val arm = size.width * 0.11f
            listOf(Offset(-arm, -arm) to 0.05f, Offset(arm, -arm) to 0.25f).forEach { (corner, from) ->
                val shown = eased(time.value, from, from + 0.25f)
                if (shown > 0f) {
                    val start = middle + corner
                    val end = lerp(start, middle - corner, shown)
                    drawLine(colors.error, start, end, 2.5.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}

/**
 * La cuenta y si puede hacer copias ahora; [status] null: aún se está comprobando.
 * Con [full] no está lista aunque la carpeta valga.
 */
@Composable
private fun AccountHeader(email: String, status: AccountStatus?, full: Boolean, onRetry: () -> Unit) {
    val colors = Diez.colors
    val noSpace = full && status == AccountStatus.VALID
    val (icon, message) = when (status) {
        null -> null to "Comprobando la cuenta…"
        AccountStatus.VALID -> if (noSpace) {
            Icons.Outlined.Cloud to "No queda espacio en Google Drive"
        } else {
            Icons.Outlined.CloudDone to "Lista para hacer copias"
        }
        AccountStatus.NO_FOLDER -> Icons.Outlined.FolderOff to "Elige una carpeta para hacer copias"
        // Sin red tampoco se puede renovar el acceso: por eso se nombran las dos causas.
        AccountStatus.UNAUTHENTICATED ->
            Icons.Outlined.PersonOff to "No se pudo entrar en la cuenta. Revisa tu conexión o vuelve a vincularla."
        AccountStatus.UNAVAILABLE ->
            Icons.Outlined.CloudOff to "No se pudo conectar con Google Drive. Revisa tu conexión."
        AccountStatus.FOLDER_UNAVAILABLE ->
            Icons.Outlined.FolderOff to "No se pudo comprobar la carpeta en Google Drive."
    }
    val (tint, background) = when {
        noSpace -> colors.error to colors.errorBg
        status == null || status == AccountStatus.VALID -> colors.primary to colors.heroBg
        status == AccountStatus.NO_FOLDER -> colors.warning to colors.warningBg
        else -> colors.error to colors.errorBg
    }
    val failed = tint == colors.error
    Column(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (noSpace) {
            NoSpaceBadge()
        } else {
            Box(Modifier.size(64.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
                if (icon == null) {
                    CircularProgressIndicator(Modifier.size(28.dp), tint, strokeWidth = 3.dp)
                } else {
                    Icon(icon, null, Modifier.size(30.dp), tint = tint)
                }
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
        // Sin espacio el botón va abajo del todo.
        if (failed && !noSpace) {
            Spacer(Modifier.height(16.dp))
            RetryButton(onClick = onRetry)
        }
    }
}

/** Una acción: icono y texto del mismo color. */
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
