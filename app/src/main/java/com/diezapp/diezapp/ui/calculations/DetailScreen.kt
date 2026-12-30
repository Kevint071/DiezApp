package com.diezapp.diezapp.ui.calculations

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Event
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.Distribution
import com.diezapp.diezapp.domain.calculateDistribution
import com.diezapp.diezapp.domain.clock
import com.diezapp.diezapp.domain.formatCurrency
import com.diezapp.diezapp.domain.formatThousands
import com.diezapp.diezapp.domain.formatTypedAmount
import com.diezapp.diezapp.domain.fullDate
import com.diezapp.diezapp.domain.inLocalZone
import com.diezapp.diezapp.domain.parseAmount
import com.diezapp.diezapp.domain.parseDateTime
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.BaseTextStyle
import com.diezapp.diezapp.ui.kit.DialogCancelButton
import com.diezapp.diezapp.ui.kit.DialogBodyText
import com.diezapp.diezapp.ui.kit.DialogPrimaryButton
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezButton
import com.diezapp.diezapp.ui.kit.DiezDialog
import com.diezapp.diezapp.ui.kit.DiezIconButton
import com.diezapp.diezapp.ui.kit.DistributionBreakdown
import com.diezapp.diezapp.ui.kit.ScrollDivider
import com.diezapp.diezapp.ui.kit.ToastKind
import com.diezapp.diezapp.ui.nav.LeaveGuardEffect
import com.diezapp.diezapp.ui.nav.go
import com.diezapp.diezapp.ui.nav.screens

private val WEEKDAYS = listOf("Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom")
private val AmountStyle = BaseTextStyle.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold)

/** `Mié, 8 de octubre de 2026 a las 10:32`. */
private fun createdLabel(value: String): String {
    val moment = parseDateTime(value)?.inLocalZone() ?: return "Sin fecha"
    return "${WEEKDAYS[moment.dayOfWeek.value - 1]}, ${fullDate(moment)} a las ${clock(moment)}"
}

private fun Calculation.distribution() =
    Distribution(amount, envio21, restante, fondoLocal, sostenimiento)

/** `calculation_detail_page.py`. [route] es el detalle del historial o el de la vista previa. */
@Composable
fun CalculationDetailScreen(route: String) {
    val app = LocalApp.current
    var calculation by remember {
        mutableStateOf(app.container.calculations.list().firstOrNull { it.id == app.calculationId })
    }
    val current = calculation
    if (current == null) {
        // Ya no existe: a la lista.
        LaunchedEffect(Unit) { app.nav.go(screens.getValue(route).back!!) }
        return
    }
    val colors = Diez.colors
    var editing by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf(TextFieldValue()) }
    var deleting by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf<(() -> Unit)?>(null) }
    val focus = remember { FocusRequester() }
    val amount = parseAmount(field.text)

    fun blocked(message: String): Boolean {
        val conflicts = app.container.calculationConflicts.count() > 0
        if (conflicts) app.showToast(message, ToastKind.Warning)
        return conflicts
    }

    /** True si guardó. */
    fun save(): Boolean {
        if (blocked("Resuelve los conflictos antes de editar")) return false
        val value = parseAmount(field.text)?.takeIf { it.isFinite() } ?: return false
        calculation = app.container.calculations.update(current.id, value) ?: return false
        editing = false
        return true
    }

    LeaveGuardEffect(app.guard, onBack = { app.go(screens.getValue(route).back!!) }) { proceed ->
        if (editing && parseAmount(field.text) != calculation?.amount) leaving = proceed else proceed()
    }

    AppScreen(
        route,
        actions = {
            if (!editing) {
                DiezIconButton(
                    Icons.Outlined.Edit,
                    "Editar",
                    onClick = {
                        if (!blocked("Resuelve los conflictos antes de editar")) {
                            val text = formatThousands(current.amount)
                            field = TextFieldValue(text, TextRange(text.length))
                            editing = true
                        }
                    },
                    tint = colors.edit,
                    iconSize = 20.dp,
                )
                DiezIconButton(
                    Icons.Outlined.Delete,
                    "Eliminar",
                    onClick = { if (!blocked("Resuelve los conflictos antes de eliminar")) deleting = true },
                    tint = colors.error,
                    iconSize = 20.dp,
                )
                Spacer(Modifier.width(4.dp))
            }
        },
    ) {
        val scroll = rememberScrollState()
        Column(Modifier.padding(top = 4.dp)) {
            ScrollDivider(scroll)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
                Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp)) {
                    Text(
                        "Cantidad neta",
                        color = colors.onSurfaceVariant,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(6.dp))
                    if (editing) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("$", color = colors.primary, style = AmountStyle)
                            BasicTextField(
                                value = field,
                                onValueChange = { new ->
                                    val text = formatTypedAmount(new.text)
                                    field = TextFieldValue(
                                        text,
                                        if (text == new.text) new.selection else TextRange(text.length),
                                    )
                                },
                                modifier = Modifier.weight(1f).focusRequester(focus),
                                textStyle = AmountStyle.copy(color = colors.onSurface, lineHeight = 1.5.em),
                                singleLine = true,
                                cursorBrush = SolidColor(colors.primary),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            ) { inner ->
                                Box {
                                    if (field.text.isEmpty()) {
                                        Text("0", color = colors.onSurfaceVariant.copy(alpha = 0.35f), style = AmountStyle)
                                    }
                                    inner()
                                }
                            }
                        }
                        LaunchedEffect(Unit) { focus.requestFocus() }
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.fillMaxWidth().height(2.dp).background(colors.primary))
                    } else {
                        Text(formatCurrency(current.amount), style = AmountStyle)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.Event,
                            contentDescription = null,
                            Modifier.size(14.dp),
                            tint = colors.onSurfaceVariant,
                        )
                        Text(createdLabel(current.createdAt), color = colors.onSurfaceVariant, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(28.dp))
                    Text("Desglose", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(16.dp))
                    // Con el porcentaje con el que se guardó, no el actual.
                    val shown = if (editing && amount != null && amount.isFinite()) {
                        calculateDistribution(amount, current.fundPercentage)
                    } else {
                        current.distribution()
                    }
                    DistributionBreakdown(shown, current.fundPercentage)
                }
            }
            if (editing) {
                EditBar(
                    canSave = amount != null && amount != current.amount,
                    onCancel = { editing = false },
                    onSave = { if (save()) app.showToast("Cálculo actualizado", ToastKind.Success) },
                )
            }
        }
    }

    if (deleting) {
        DiezDialog(
            "Eliminar cálculo",
            onDismiss = { deleting = false },
            modal = true,
            actions = {
                DialogCancelButton("Cancelar") { deleting = false }
                DialogPrimaryButton("Eliminar", destructive = true, onClick = {
                    deleting = false
                    if (app.container.calculations.delete(current.id)) {
                        app.showToast("Cálculo eliminado", ToastKind.Success)
                        app.nav.go(screens.getValue(route).back!!)
                    }
                })
            },
        ) {
            DialogBodyText(
                "Se eliminará el cálculo de ${formatCurrency(current.amount)}. " +
                    "Esta acción no se puede deshacer.",
            )
        }
    }

    leaving?.let { proceed ->
        DiezDialog(
            "Cambios sin guardar",
            onDismiss = { leaving = null },
            actions = {
                DialogCancelButton("Descartar") {
                    leaving = null
                    editing = false
                    proceed()
                }
                DialogPrimaryButton("Guardar", onClick = {
                    leaving = null
                    if (save()) proceed()
                })
            },
        ) {
            DialogBodyText("Cambiaste la cantidad neta de este cálculo. ¿Deseas guardarla o descartarla?")
        }
    }
}

@Composable
private fun EditBar(canSave: Boolean, onCancel: () -> Unit, onSave: () -> Unit) {
    val colors = Diez.colors
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
        Row(
            Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DiezButton(
                onCancel,
                androidx.compose.ui.graphics.Color.Transparent,
                colors.onSurface,
                Modifier.weight(1f).height(48.dp).clip(shape).border(1.dp, colors.outline, shape),
                radius = 14.dp,
            ) { Text("Cancelar", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
            DiezButton(
                onSave,
                if (canSave) colors.button else colors.outline,
                if (canSave) colors.onButton else colors.onSurfaceVariant,
                Modifier.weight(1f).height(48.dp),
                radius = 14.dp,
                enabled = canSave,
                // Apagado, Flet le deja una sombra fina.
                elevation = if (canSave) 0.dp else 1.dp,
            ) { Text("Guardar", fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        }
    }
}
