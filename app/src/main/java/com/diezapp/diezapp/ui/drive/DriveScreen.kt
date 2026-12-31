package com.diezapp.diezapp.ui.drive

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.MAX_DRIVE_ACCOUNTS
import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezButton
import com.diezapp.diezapp.ui.kit.EmptyState
import com.diezapp.diezapp.ui.kit.ScrollPage
import com.diezapp.diezapp.ui.kit.ToastKind
import com.diezapp.diezapp.ui.kit.artClock
import com.diezapp.diezapp.ui.nav.Routes

/** `settings_google_drive_section.py`: las cuentas vinculadas. */
@Composable
fun DriveScreen() {
    val app = LocalApp.current
    val context = LocalContext.current
    val colors = Diez.colors
    // Se vuelve a leer al acabar la búsqueda: la cuenta nueva puede haber estrenado carpeta.
    val accounts = remember(app.searchingFolder) { app.container.driveAccounts.list() }

    fun link() {
        val url = app.container.driveLink.start()
        if (url == null) {
            app.showToast("Ya hay $MAX_DRIVE_ACCOUNTS cuentas vinculadas", ToastKind.Warning)
        } else if (!context.openBrowser(url)) {
            app.showToast("No se pudo completar la vinculación", ToastKind.Error)
        }
    }

    AppScreen(Routes.GOOGLE_DRIVE) {
        if (accounts.isEmpty()) {
            EmptyState(
                "Guarda tus copias en Google Drive",
                action = {
                    DiezButton(::link, container = colors.primary, content = colors.onPrimary, radius = 12.dp) {
                        Icon(Icons.Outlined.AccountCircle, null, Modifier.size(18.dp))
                        Text("Conectar Google", Modifier.padding(vertical = 14.dp), fontWeight = FontWeight.SemiBold)
                    }
                },
            ) { DriveArt(artClock(7000), Modifier.size(220.dp, 150.dp)) }
            return@AppScreen
        }
        ScrollPage(top = 4.dp) {
            // Con los 18 de cada fila, los círculos quedan a 24.
            Column(Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 24.dp)) {
                accounts.forEachIndexed { index, account ->
                    AccountRow(account, if (index % 2 == 0) colors.chartEnvio else colors.chartFondo) {
                        app.driveAccountId = account.id
                        app.go(Routes.GOOGLE_DRIVE_ACCOUNT)
                    }
                }
                if (accounts.size < MAX_DRIVE_ACCOUNTS) AddRow(::link)
            }
        }
    }
}

@Composable
private fun AccountRow(account: DriveAccount, tint: Color, onClick: () -> Unit) {
    val colors = Diez.colors
    val ready = !account.folderId.isNullOrEmpty()
    FlatRow(onClick) {
        Badge(tint) {
            Text(
                account.email.take(1).uppercase(),
                // El correo ya se lee al lado.
                Modifier.clearAndSetSemantics {},
                // En dp: tiene que caber en el círculo.
                fontSize = with(LocalDensity.current) { 17.dp.toSp() },
                fontWeight = FontWeight.W700,
            )
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(
                account.email,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when {
                    !ready -> "Elige una carpeta para hacer copias"
                    account.folderName.isNullOrEmpty() -> "Carpeta configurada"
                    else -> "Copias en «${account.folderName}»"
                },
                color = if (ready) colors.onSurfaceVariant else colors.warning,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.Filled.ChevronRight, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
}

@Composable
private fun AddRow(onClick: () -> Unit) {
    val colors = Diez.colors
    FlatRow(onClick) {
        Badge(colors.outline) { Icon(Icons.Filled.Add, null, Modifier.size(22.dp), tint = colors.primary) }
        Text("Añadir cuenta", color = colors.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun FlatRow(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
        content,
    )
}

/** El círculo que abre una fila. */
@Composable
private fun Badge(tint: Color, content: @Composable () -> Unit) {
    Box(
        Modifier.size(42.dp).background(tint.copy(alpha = 0.16f), CircleShape).border(2.dp, tint, CircleShape),
        contentAlignment = Alignment.Center,
    ) { content() }
}

private fun Context.openBrowser(url: String): Boolean = try {
    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    true
} catch (_: ActivityNotFoundException) {
    false
}
