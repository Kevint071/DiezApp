package com.diezapp.diezapp.ui.drive

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.MAX_DRIVE_ACCOUNTS
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezButton
import com.diezapp.diezapp.ui.kit.ScrollPage
import com.diezapp.diezapp.ui.kit.ToastKind
import com.diezapp.diezapp.ui.nav.Routes
import com.diezapp.diezapp.ui.settings.Card
import com.diezapp.diezapp.ui.settings.CellDivider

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
        ScrollPage(top = 4.dp) {
            Column(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 24.dp),
                Arrangement.spacedBy(16.dp),
            ) {
                Column(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (accounts.isEmpty()) {
                            "Aún no hay cuentas vinculadas"
                        } else {
                            "${accounts.size} de $MAX_DRIVE_ACCOUNTS cuentas vinculadas"
                        },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (accounts.isEmpty()) {
                            "Conecta una para guardar tus copias en Google Drive"
                        } else {
                            "Las copias se guardan en el Drive de cada cuenta"
                        },
                        color = colors.onSurfaceVariant,
                        fontSize = 13.sp,
                    )
                }
                if (accounts.isEmpty()) {
                    DiezButton(
                        ::link,
                        container = colors.primary,
                        content = colors.onPrimary,
                        modifier = Modifier.fillMaxWidth(),
                        radius = 12.dp,
                    ) {
                        Icon(Icons.Outlined.AccountCircle, null, Modifier.size(18.dp))
                        Text("Conectar Google", Modifier.padding(vertical = 14.dp), fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Card {
                        accounts.forEachIndexed { index, account ->
                            if (index > 0) CellDivider()
                            val ready = !account.folderId.isNullOrEmpty()
                            DetailCell(
                                Icons.Outlined.AccountCircle,
                                account.email,
                                when {
                                    !ready -> "Elige una carpeta para hacer copias"
                                    account.folderName.isNullOrEmpty() -> "Carpeta configurada"
                                    else -> "Copias en «${account.folderName}»"
                                },
                                detailColor = if (ready) colors.onSurfaceVariant else colors.warning,
                            ) {
                                app.driveAccountId = account.id
                                app.go(Routes.GOOGLE_DRIVE_ACCOUNT)
                            }
                        }
                        if (accounts.size < MAX_DRIVE_ACCOUNTS) {
                            CellDivider()
                            TintedCell(Icons.Filled.Add, "Añadir cuenta", colors.primary, ::link)
                        }
                    }
                }
            }
        }
    }
}

private fun Context.openBrowser(url: String): Boolean = try {
    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    true
} catch (_: ActivityNotFoundException) {
    false
}
