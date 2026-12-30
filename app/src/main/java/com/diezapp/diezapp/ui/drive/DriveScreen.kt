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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.MAX_DRIVE_ACCOUNTS
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezButton
import com.diezapp.diezapp.ui.kit.DiezIconButton
import com.diezapp.diezapp.ui.kit.ScrollPage
import com.diezapp.diezapp.ui.kit.ToastKind
import com.diezapp.diezapp.ui.nav.Routes

/** `settings_google_drive_section.py`: las cuentas vinculadas. */
@Composable
fun DriveScreen() {
    val app = LocalApp.current
    val context = LocalContext.current
    val colors = Diez.colors
    val accounts = remember { app.container.driveAccounts.list() }

    fun link() {
        val url = app.container.driveLink.start()
        if (url == null) {
            app.showToast("Ya hay $MAX_DRIVE_ACCOUNTS cuentas vinculadas", ToastKind.Warning)
        } else if (!context.openBrowser(url)) {
            app.showToast("No se pudo completar la vinculación", ToastKind.Error)
        }
    }

    fun open(id: String) {
        app.driveAccountId = id
        app.go(Routes.GOOGLE_DRIVE_ACCOUNT)
    }

    AppScreen(Routes.GOOGLE_DRIVE) {
        ScrollPage(top = 4.dp) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                Column(
                    Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 18.dp),
                    Arrangement.spacedBy(4.dp),
                ) {
                    Text("Tus cuentas", color = colors.onSurface, fontSize = 22.sp, fontWeight = FontWeight.W600)
                    Text(
                        if (accounts.isEmpty()) {
                            "Aún no hay cuentas vinculadas"
                        } else {
                            "${accounts.size} de $MAX_DRIVE_ACCOUNTS cuentas vinculadas"
                        },
                        color = colors.onSurfaceVariant,
                        fontSize = 13.sp,
                    )
                }
                if (accounts.size < MAX_DRIVE_ACCOUNTS) {
                    Box(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (accounts.isEmpty()) {
                            LinkButton("Conectar Google", Icons.Outlined.AccountCircle, filled = true, ::link)
                        } else {
                            LinkButton("Añadir cuenta", Icons.Filled.Add, filled = false, ::link)
                        }
                    }
                }
                accounts.forEachIndexed { index, account ->
                    Row(
                        Modifier.fillMaxWidth().clickable { open(account.id) }
                            .padding(horizontal = 4.dp, vertical = 14.dp),
                        Arrangement.spacedBy(10.dp),
                        Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.AccountCircle, null, Modifier.size(26.dp), tint = colors.primary)
                        Text(
                            account.email,
                            Modifier.weight(1f),
                            color = colors.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.W500,
                        )
                        DiezIconButton(Icons.Filled.ChevronRight, "Ver cuenta", { open(account.id) }, iconSize = 20.dp)
                    }
                    if (index < accounts.lastIndex) {
                        Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
                    }
                }
            }
        }
    }
}

/** `ft.FilledButton` y `ft.OutlinedButton` con icono. */
@Composable
private fun LinkButton(text: String, icon: ImageVector, filled: Boolean, onClick: () -> Unit) {
    val colors = Diez.colors
    val content = if (filled) MaterialTheme.colorScheme.onPrimary else colors.primary
    DiezButton(
        onClick,
        container = if (filled) colors.primary else Color.Transparent,
        content = content,
        modifier = if (filled) Modifier else Modifier.border(1.dp, colors.outline, RoundedCornerShape(20.dp)),
        horizontal = 0.dp,
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 24.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.size(18.dp))
            Text(text)
        }
    }
}

private fun Context.openBrowser(url: String): Boolean = try {
    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    true
} catch (_: ActivityNotFoundException) {
    false
}
