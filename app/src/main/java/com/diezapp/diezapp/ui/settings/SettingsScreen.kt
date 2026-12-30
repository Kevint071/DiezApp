package com.diezapp.diezapp.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.domain.inLocalZone
import com.diezapp.diezapp.domain.relativeLabel
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DialogCancelButton
import com.diezapp.diezapp.ui.kit.DialogOptionPadding
import com.diezapp.diezapp.ui.kit.DialogPrimaryButton
import com.diezapp.diezapp.ui.kit.DiezDialog
import com.diezapp.diezapp.ui.kit.DiezTextField
import com.diezapp.diezapp.ui.kit.ScrollPage
import com.diezapp.diezapp.ui.kit.SettingsCell
import com.diezapp.diezapp.ui.nav.Routes

@Composable
fun SettingsScreen() {
    val app = LocalApp.current
    val backupSubtitle = remember {
        val conflicts = app.container.calculationConflicts.count() + app.container.noteConflicts.count()
        when (conflicts) {
            0 -> app.container.settings.lastBackupAt?.let { relativeLabel(it.inLocalZone()) }
            1 -> "1 conflicto"
            else -> "$conflicts conflictos"
        }
    }
    AppScreen(Routes.SETTINGS) {
        ScrollPage(top = 4.dp) {
            // Con los 18 de cada celda, los iconos y los títulos quedan a 24.
            Column(Modifier.padding(horizontal = 6.dp)) {
                SectionTitle("General")
                Preferences()
                SectionTitle("Datos")
                SettingsCell(Icons.Outlined.Cloud, "Copia de seguridad", backupSubtitle) { app.go(Routes.BACKUP) }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 4.dp),
        color = Diez.colors.onSurfaceVariant,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
internal fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Diez.colors.cardBg)
            .padding(vertical = 6.dp),
        content = content,
    )
}

@Composable
internal fun CellDivider() {
    Spacer(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(1.dp).background(Diez.colors.outline))
}

@Composable
private fun Preferences() {
    val app = LocalApp.current
    var themeDialog by remember { mutableStateOf(false) }
    var fundDialog by remember { mutableStateOf(false) }
    val light = app.settings.themeMode != "dark"
    SettingsCell(Icons.Outlined.Palette, "Tema", if (light) "Claro" else "Oscuro") { themeDialog = true }
    SettingsCell(Icons.Outlined.Savings, "Fondo local", "${app.settings.fundPercentage}%") { fundDialog = true }
    if (themeDialog) {
        fun pick(mode: String) {
            app.saveSettings(app.settings.copy(themeMode = mode))
            themeDialog = false
        }
        // `actions = {}`: en Flet un diálogo sin botones conserva el hueco de la barra.
        DiezDialog("Tema", { themeDialog = false }, contentPadding = DialogOptionPadding, actions = {}) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ThemeOption("Claro", Icons.Outlined.LightMode, light) { pick("light") }
                ThemeOption("Oscuro", Icons.Outlined.DarkMode, !light) { pick("dark") }
            }
        }
    }
    if (fundDialog) FundDialog { fundDialog = false }
}

@Composable
private fun ThemeOption(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val colors = Diez.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.primary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            Modifier.size(20.dp),
            tint = if (selected) colors.onPrimary else colors.onSurfaceVariant,
        )
        Text(
            label,
            color = if (selected) colors.onPrimary else colors.onSurface,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** El error del campo del fondo local, o `null` si [raw] es un porcentaje válido. */
internal fun percentageError(raw: String): String? {
    val value = raw.trim().toIntOrNull() ?: return "Ingresa un número válido"
    return if (value in 1..30) null else "Debe ser entre 1% y 30%"
}

@Composable
private fun FundDialog(onDismiss: () -> Unit) {
    val app = LocalApp.current
    val colors = Diez.colors
    var text by remember { mutableStateOf(app.settings.fundPercentage.toString()) }
    var error by remember { mutableStateOf<String?>(null) }

    fun save() {
        error = percentageError(text)
        if (error != null) return
        app.saveSettings(app.settings.copy(fundPercentage = text.trim().toInt()))
        onDismiss()
    }

    DiezDialog(
        "Aporte al fondo local",
        onDismiss,
        modal = true,
        actions = {
            DialogCancelButton("Cancelar", onDismiss)
            DialogPrimaryButton("Guardar", ::save)
        },
    ) {
        DiezTextField(
            value = text,
            onValueChange = {
                text = it
                error = if (it.isBlank()) null else percentageError(it)
            },
            label = "Porcentaje",
            borderColor = colors.inputBorder,
            focusedColor = colors.inputFocused,
            modifier = Modifier.fillMaxWidth(),
            suffix = "%",
            error = error,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
        )
    }
}
