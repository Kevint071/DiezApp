package com.diezapp.diezapp.ui.conflicts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.ConflictStore
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.ConflictSet
import com.diezapp.diezapp.domain.Note
import com.diezapp.diezapp.domain.applyResolutions
import com.diezapp.diezapp.domain.conflictDate
import com.diezapp.diezapp.domain.formatCurrency
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.AppState
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezButton
import com.diezapp.diezapp.ui.kit.ScrollPage
import com.diezapp.diezapp.ui.kit.ToastKind
import com.diezapp.diezapp.ui.kit.ink
import com.diezapp.diezapp.ui.nav.Routes
import com.diezapp.diezapp.ui.nav.screens

/** Lo elegido en un tipo de conflicto; sobrevive a ir y volver del detalle. */
class ConflictChoices {
    var fingerprint: List<String> = emptyList()
    val useImported = mutableSetOf<Int>()
    val resolved = mutableSetOf<Int>()

    fun reset(ids: List<String> = emptyList()) {
        fingerprint = ids
        useImported.clear()
        resolved.clear()
    }
}

/** Una de las dos versiones, ya como texto. */
private class Version(
    val fields: List<Pair<String, String>>,
    val createdAt: String,
    val updatedAt: String?,
)

private fun Calculation.version() = Version(
    listOf(
        "Monto" to formatCurrency(amount),
        "Envio (21%)" to formatCurrency(envio21),
        "Fondo local" to formatCurrency(fondoLocal),
        "Sostenimiento" to formatCurrency(sostenimiento),
        "Porcentaje fondo" to "$fundPercentage%",
    ),
    createdAt,
    updatedAt,
)

private fun Note.version() = Version(listOf("Título" to title, "Contenido" to content), createdAt, updatedAt)

/** Los conflictos pendientes del tipo elegido, con las elecciones al día. */
private fun AppState.loadConflicts(): List<Pair<Version, Version>> {
    val ids: List<String>
    val versions: List<Pair<Version, Version>>
    if (conflictsKind == "notes") {
        val conflicts = container.noteConflicts.load().conflicts
        ids = conflicts.map { it.existing.id }
        versions = conflicts.map { it.existing.version() to it.imported.version() }
    } else {
        val conflicts = container.calculationConflicts.load().conflicts
        ids = conflicts.map { it.existing.id }
        versions = conflicts.map { it.existing.version() to it.imported.version() }
    }
    val choices = choices()
    if (ids != choices.fingerprint) choices.reset(ids)
    return versions
}

private fun AppState.choices() = conflictChoices.getOrPut(conflictsKind) { ConflictChoices() }

private fun <T> apply(
    choices: ConflictChoices,
    store: ConflictStore<T>,
    list: () -> List<T>,
    replaceAll: (List<T>) -> Unit,
    id: (T) -> String,
): Pair<String, ToastKind> {
    val pending: ConflictSet<T> = store.load()
    val (items, left) = applyResolutions(list(), pending, choices.resolved, choices.useImported, id)
    val applied = pending.conflicts.size - left.conflicts.size
    replaceAll(items)
    // Sin conflictos, `save` borra lo pendiente.
    store.save(left)
    return if (left.conflicts.isEmpty()) {
        "$applied conflictos resueltos, ${pending.pendingAdd.size} nuevos agregados" to ToastKind.Success
    } else {
        "$applied resueltos, ${left.conflicts.size} pendientes" to ToastKind.Warning
    }
}

private fun AppState.applyChoices() {
    val (message, kind) = if (conflictsKind == "notes") {
        val notes = container.notes
        apply(choices(), container.noteConflicts, notes::list, notes::replaceAll, Note::id)
    } else {
        val calculations = container.calculations
        apply(
            choices(), container.calculationConflicts, calculations::list, calculations::replaceAll,
            Calculation::id,
        )
    }
    showToast(message, kind)
    choices().reset()
    go(Routes.SETTINGS)
}

private fun AppState.discard() {
    if (conflictsKind == "notes") container.noteConflicts.clear() else container.calculationConflicts.clear()
    showToast("Importación descartada")
    choices().reset()
    go(Routes.SETTINGS)
}

@Composable
fun ConflictsScreen() {
    val app = LocalApp.current
    val conflicts = remember { app.loadConflicts() }
    val resolved = remember { app.choices().resolved.toSet() }
    val title = if (app.conflictsKind == "notes") {
        "Resolver conflictos de notas"
    } else {
        screens.getValue(Routes.SETTINGS_CONFLICTS).title
    }
    AppScreen(Routes.SETTINGS_CONFLICTS, title, compact = true) {
        if (conflicts.isEmpty()) NoConflicts() else Grid(conflicts.size, resolved)
    }
}

@Composable
private fun NoConflicts() {
    val colors = Diez.colors
    Column(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 80.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.CheckCircleOutline, contentDescription = null, Modifier.size(48.dp), colors.primary)
        Spacer(Modifier.height(12.dp))
        Text("Sin conflictos", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "No hay conflictos pendientes por resolver",
            color = colors.onSurfaceVariant,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Grid(count: Int, resolved: Set<Int>) {
    val app = LocalApp.current
    val colors = Diez.colors
    ScrollPage(top = 8.dp, modifier = Modifier.padding(bottom = 24.dp)) {
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                Modifier.padding(bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(44.dp).background(colors.primary.copy(alpha = 0.1f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.SyncProblem, contentDescription = null, Modifier.size(22.dp), colors.primary)
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "$count conflicto${if (count > 1) "s" else ""}",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("Toca cada número para comparar", color = colors.onSurfaceVariant, fontSize = 13.sp)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                (0 until count).chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { index ->
                            Tile(index, index in resolved) {
                                app.conflictIndex = index
                                app.go(Routes.SETTINGS_CONFLICT_DETAIL)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "${resolved.size} de $count resueltos",
                color = if (resolved.size == count) colors.primary else colors.onSurfaceVariant,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            // El contenedor `expand` vacío de Flet: no mide nada, pero cuenta para la separación.
            Spacer(Modifier)
            val enabled = resolved.isNotEmpty()
            val disabledInk = colors.onSurface.copy(alpha = 0.38f)
            DiezButton(
                onClick = { app.applyChoices() },
                container = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.12f),
                content = if (enabled) colors.onPrimary else disabledInk,
                modifier = Modifier.fillMaxWidth(),
                radius = 12.dp,
                enabled = enabled,
                elevation = if (enabled) 1.dp else 0.dp,
                horizontal = 20.dp,
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, Modifier.size(18.dp))
                Text("Aplicar cambios", Modifier.padding(vertical = 14.dp), fontWeight = FontWeight.SemiBold)
            }
            DiezButton(
                onClick = { app.discard() },
                container = Color.Transparent,
                content = colors.primary,
                modifier = Modifier.fillMaxWidth().border(1.dp, colors.outline, RoundedCornerShape(12.dp)),
                radius = 12.dp,
                horizontal = 20.dp,
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, Modifier.size(18.dp))
                Text("Descartar importación", Modifier.padding(vertical = 14.dp), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun Tile(index: Int, resolved: Boolean, onClick: () -> Unit) {
    val colors = Diez.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .size(72.dp)
            .clip(shape)
            .background(if (resolved) colors.primary.copy(alpha = 0.08f) else colors.cardBg)
            .then(if (resolved) Modifier.border(2.dp, colors.primary, shape) else Modifier)
            .ink(colors.primary, onClick = onClick)
            .semantics { stateDescription = if (resolved) "Resuelto" else "Pendiente" },
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "${index + 1}",
            color = if (resolved) colors.primary else colors.onSurface,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
        Icon(
            if (resolved) Icons.Rounded.CheckCircle else Icons.Outlined.Circle,
            contentDescription = null,
            Modifier.size(14.dp),
            tint = if (resolved) colors.primary else colors.onSurfaceVariant,
        )
    }
}

@Composable
fun ConflictDetailScreen() {
    val app = LocalApp.current
    val colors = Diez.colors
    val conflicts = remember { app.loadConflicts() }
    val index = remember { app.conflictIndex?.takeIf { it in conflicts.indices } }
    if (index == null) {
        LaunchedEffect(Unit) { app.go(Routes.SETTINGS_CONFLICTS) }
        return
    }
    var imported by remember { mutableStateOf(index in app.choices().useImported) }
    val (current, incoming) = conflicts[index]
    val blocks = app.conflictsKind == "notes"

    AppScreen(
        Routes.SETTINGS_CONFLICT_DETAIL,
        title = "Conflicto ${index + 1}",
        compact = true,
        actions = {
            DiezButton(
                onClick = {
                    val choices = app.choices()
                    if (imported) choices.useImported += index else choices.useImported -= index
                    choices.resolved += index
                    app.go(Routes.SETTINGS_CONFLICTS)
                },
                container = if (colors.isDark) Color(0xFF34D399) else Color(0xFF059669),
                content = if (colors.isDark) Color(0xFF064E3B) else Color.White,
                modifier = Modifier.padding(end = 12.dp),
                radius = 10.dp,
                horizontal = 16.dp,
            ) {
                Text("Guardar", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        },
    ) {
        ScrollPage(top = 8.dp, modifier = Modifier.padding(bottom = 24.dp)) {
            Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                VersionCard("Version actual", current, !imported, blocks) { imported = false }
                VersionCard("Version importada", incoming, imported, blocks) { imported = true }
            }
        }
    }
}

@Composable
private fun VersionCard(title: String, version: Version, chosen: Boolean, blocks: Boolean, onClick: () -> Unit) {
    val colors = Diez.colors
    val shape = RoundedCornerShape(16.dp)
    val updated = !version.updatedAt.isNullOrEmpty()
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.cardBg)
            .border(2.dp, if (chosen) colors.primary else Color.Transparent, shape)
            .ink(colors.onSurface, role = Role.RadioButton, onClick = onClick)
            .semantics { selected = chosen }
            .padding(start = 2.dp, end = 2.dp, top = 18.dp, bottom = 14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Icon(
                if (chosen) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                Modifier.size(22.dp),
                tint = if (chosen) colors.primary else colors.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        version.fields.forEach { (label, value) ->
            if (blocks) TextBlock(label, value) else ValueRow(label, value)
        }
        ValueRow(
            if (updated) "Modificada" else "Creada",
            conflictDate(if (updated) version.updatedAt.orEmpty() else version.createdAt),
        )
    }
}

@Composable
private fun ValueRow(label: String, value: String) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, color = Diez.colors.onSurfaceVariant, fontSize = 13.sp)
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        RowLine()
    }
}

@Composable
private fun TextBlock(label: String, value: String) {
    Column {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(label, color = Diez.colors.onSurfaceVariant, fontSize = 13.sp)
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        RowLine()
    }
}

@Composable
private fun RowLine() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Diez.colors.divider))
}
