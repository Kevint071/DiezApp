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
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.automirrored.outlined.Note
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.SyncProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
    AppScreen(Routes.SETTINGS) {
        ScrollPage(top = 4.dp) {
            Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle("General")
                Preferences()
                SectionTitle("Exportar e importar")
                LocalBackup()
                SectionTitle("Nube")
                Card {
                    SettingsCell(Icons.Outlined.Cloud, "Copias de seguridad", "Google Drive") {
                        app.go(Routes.GOOGLE_DRIVE)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = Diez.colors.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
    Spacer(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(1.dp).background(Diez.colors.divider))
}

@Composable
private fun Preferences() {
    val app = LocalApp.current
    var themeDialog by remember { mutableStateOf(false) }
    var fundDialog by remember { mutableStateOf(false) }
    val light = app.settings.themeMode != "dark"
    Card {
        SettingsCell(Icons.Outlined.Palette, "Tema", if (light) "Claro" else "Oscuro") { themeDialog = true }
        CellDivider()
        SettingsCell(Icons.Outlined.Savings, "Fondo local", "${app.settings.fundPercentage}%") { fundDialog = true }
    }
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

@Composable
private fun LocalBackup() {
    val app = LocalApp.current
    var exportDialog by remember { mutableStateOf(false) }
    var importDialog by remember { mutableStateOf(false) }
    var conflictsDialog by remember { mutableStateOf(false) }
    // Sube tras importar, para volver a contar los conflictos.
    var version by remember { mutableIntStateOf(0) }
    val calculationConflicts = remember(version) { app.container.calculationConflicts.count() }
    val noteConflicts = remember(version) { app.container.noteConflicts.count() }
    val total = calculationConflicts + noteConflicts

    val export = rememberExport()
    val import = rememberImport { version++ }

    fun openConflicts(kind: String) {
        app.conflictsKind = kind
        app.go(Routes.SETTINGS_CONFLICTS)
    }

    Card {
        SettingsCell(Icons.Outlined.FileDownload, "Exportar", "SQLite") { exportDialog = true }
        CellDivider()
        SettingsCell(Icons.Outlined.FileUpload, "Importar", "SQLite") { importDialog = true }
        CellDivider()
        SettingsCell(
            Icons.Outlined.SyncProblem,
            "Conflictos",
            if (total > 0) "$total pendientes" else "Sin conflictos",
        ) {
            when {
                calculationConflicts > 0 && noteConflicts > 0 -> conflictsDialog = true
                calculationConflicts > 0 -> openConflicts("calculations")
                noteConflicts > 0 -> openConflicts("notes")
            }
        }
    }
    if (exportDialog) ExportDialog({ exportDialog = false }, export)
    if (importDialog) ImportDialog({ importDialog = false }, import)
    if (conflictsDialog) {
        DiezDialog(
            "Resolver conflictos",
            { conflictsDialog = false },
            contentPadding = DialogOptionPadding,
            actions = {},
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ConflictOption("Cálculos", Icons.Outlined.Calculate, "$calculationConflicts pendientes") {
                    conflictsDialog = false
                    openConflicts("calculations")
                }
                ConflictOption("Notas", Icons.AutoMirrored.Outlined.Note, "$noteConflicts pendientes") {
                    conflictsDialog = false
                    openConflicts("notes")
                }
            }
        }
    }
}

@Composable
private fun ConflictOption(label: String, icon: ImageVector, subtitle: String, onClick: () -> Unit) {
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
