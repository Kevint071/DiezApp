package com.diezapp.diezapp.ui.kit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

private val DialogShape = RoundedCornerShape(20.dp)
private val ButtonShape = RoundedCornerShape(12.dp)

/** `error` en oscuro es un rosa para textos: de fondo de un botón queda pálido. */
private val DestructiveRed = Color(0xFFDC2626)

val DialogContentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp)

/** Para cuerpos que son una lista de opciones: cada opción ya trae su propio margen. */
val DialogOptionPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp)

/**
 * `build_dialog`. Con [modal] no se cierra tocando fuera. El ancho es el de Flutter: lo que pida el
 * contenido, entre 280 y la pantalla menos 40 a cada lado.
 */
@Composable
fun DiezDialog(
    title: String,
    onDismiss: () -> Unit,
    modal: Boolean = false,
    contentPadding: PaddingValues = DialogContentPadding,
    actions: (@Composable () -> Unit)? = null,
    /** Una cabecera propia en lugar del título. */
    header: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Diez.colors
    val maxWidth = (LocalConfiguration.current.screenWidthDp - 80).dp
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnClickOutside = !modal,
            dismissOnBackPress = true,
            usePlatformDefaultWidth = false,
        ),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0.54f) }
        Column(
            Modifier
                .width(IntrinsicSize.Max)
                .widthIn(min = minOf(280.dp, maxWidth), max = maxWidth)
                .clip(DialogShape)
                .background(colors.cardBg),
        ) {
            Box(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp)) {
                if (header != null) {
                    header()
                } else {
                    Text(title, color = colors.onSurface, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(contentPadding),
                content = content,
            )
            if (actions != null) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) { actions() }
            }
        }
    }
}

/** Una espera que no se puede cerrar; sin [progress] (de 0 a 1), la barra solo indica actividad. */
@Composable
fun ProgressDialog(title: String, message: String, progress: Float?) {
    val colors = Diez.colors
    DiezDialog(title, onDismiss = {}, modal = true, actions = {}) {
        DialogBodyText(if (progress == null) message else "$message ${(progress * 100).toInt()} %")
        val bar = Modifier.padding(top = 16.dp).fillMaxWidth()
        if (progress == null) {
            LinearProgressIndicator(bar, color = colors.primary, trackColor = colors.outline)
        } else {
            LinearProgressIndicator({ progress }, bar, color = colors.primary, trackColor = colors.outline)
        }
    }
}

@Composable
fun DialogBodyText(text: String) {
    Text(text, color = Diez.colors.onSurfaceVariant)
}

/** `ft.Radio` con etiqueta: 48 de alto, aro de 18 y punto de 9, en color primario marcado o no. */
@Composable
fun DialogRadio(text: String, selected: Boolean, onClick: () -> Unit) {
    val color = Diez.colors.primary
    Row(
        Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(48.dp)) {
            drawCircle(color, 8.dp.toPx(), style = Stroke(2.dp.toPx()))
            if (selected) drawCircle(color, 4.5.dp.toPx())
        }
        Text(text)
    }
}

/** La salida del diálogo es neutra, para que mande la acción principal. */
@Composable
fun DialogCancelButton(text: String, onClick: () -> Unit) {
    DialogButton(text, onClick, content = Diez.colors.onSurface, horizontal = 16.dp)
}

/** Una tercera opción que es una acción de verdad. */
@Composable
fun DialogSecondaryButton(text: String, onClick: () -> Unit) {
    DialogButton(
        text,
        onClick,
        content = Diez.colors.onSurface,
        horizontal = 16.dp,
        border = Diez.colors.outline,
    )
}

/** Verde macizo, o rojo si destruye algo; desactivado se queda en un tinte del mismo color. */
@Composable
fun DialogPrimaryButton(
    text: String,
    onClick: () -> Unit,
    destructive: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = Diez.colors
    val container = if (destructive) DestructiveRed else colors.button
    DialogButton(
        text,
        onClick,
        content = when {
            !enabled -> if (destructive) colors.error else colors.button
            destructive -> Color.White
            else -> colors.onButton
        },
        container = if (enabled) container else container.copy(alpha = 0.16f),
        horizontal = 20.dp,
        weight = FontWeight.SemiBold,
        elevation = if (enabled) 1.dp else 0.dp,
        enabled = enabled,
    )
}

@Composable
private fun DialogButton(
    text: String,
    onClick: () -> Unit,
    content: Color,
    horizontal: Dp,
    container: Color = Color.Transparent,
    border: Color? = null,
    weight: FontWeight = FontWeight.Medium,
    elevation: Dp = 0.dp,
    enabled: Boolean = true,
) {
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .shadow(elevation, ButtonShape)
            .clip(ButtonShape)
            .background(container)
            .then(if (border != null) Modifier.border(1.dp, border, ButtonShape) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = horizontal, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = content, fontWeight = weight)
    }
}
