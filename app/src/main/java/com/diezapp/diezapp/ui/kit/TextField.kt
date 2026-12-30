package com.diezapp.diezapp.ui.kit

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** El texto de los campos de Flutter (`bodyLarge`). */
private val FieldTextStyle = BaseTextStyle.copy(fontSize = 16.sp, lineHeight = 1.5.em, letterSpacing = 0.5.sp)

/** `ft.TextField` con borde `outline_input_border`: radio 12, 1 en reposo y 2 con foco. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DiezTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    borderColor: Color,
    focusedColor: Color,
    modifier: Modifier = Modifier,
    suffix: String? = null,
    error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = Diez.colors
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(12.dp)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedBorderColor = borderColor,
        focusedBorderColor = focusedColor,
        unfocusedLabelColor = colors.onSurfaceVariant,
        focusedLabelColor = colors.primary,
        unfocusedSuffixColor = colors.onSurfaceVariant,
        focusedSuffixColor = colors.onSurfaceVariant,
        errorSuffixColor = colors.onSurfaceVariant,
    )
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        // Como en Flet: 300 de ancho salvo que quien lo llama lo estire. En un diálogo, eso lo abre
        // hasta el ancho máximo.
        modifier = modifier.width(300.dp),
        textStyle = FieldTextStyle.copy(color = colors.onSurface),
        singleLine = true,
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        interactionSource = interaction,
    ) { field ->
        OutlinedTextFieldDefaults.DecorationBox(
            value = value,
            innerTextField = field,
            enabled = true,
            singleLine = true,
            visualTransformation = VisualTransformation.None,
            interactionSource = interaction,
            isError = error != null,
            label = { Text(label) },
            // Siempre a la vista, como en Flutter cuando el campo ya tiene texto.
            suffix = suffix?.let { { Text(it, style = FieldTextStyle) } },
            supportingText = error?.let { { Text(it) } },
            colors = fieldColors,
            contentPadding = PaddingValues(14.dp),
            container = {
                OutlinedTextFieldDefaults.Container(
                    enabled = true,
                    isError = error != null,
                    interactionSource = interaction,
                    colors = fieldColors,
                    shape = shape,
                    unfocusedBorderThickness = 1.dp,
                    focusedBorderThickness = 2.dp,
                )
            },
        )
    }
}
