package com.diezapp.diezapp.ui.notes

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.domain.Ledger
import com.diezapp.diezapp.domain.LedgerRow
import com.diezapp.diezapp.domain.compact
import com.diezapp.diezapp.domain.formatCents
import com.diezapp.diezapp.domain.formatTypedDate
import com.diezapp.diezapp.domain.formatTypedValue
import com.diezapp.diezapp.domain.parseLedger
import com.diezapp.diezapp.domain.toJson
import com.diezapp.diezapp.domain.totalCents
import com.diezapp.diezapp.ui.kit.BaseTextStyle
import com.diezapp.diezapp.ui.kit.Diez
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private fun field(text: String) = TextFieldValue(text, TextRange(text.length))

/** Los campos de una fila: descripción y valor, o una fecha que separa filas. */
private class RowFields(val id: Int, row: LedgerRow) {
    val isDate = row is LedgerRow.Date
    var date by mutableStateOf(field((row as? LedgerRow.Date)?.date.orEmpty()))
    var description by mutableStateOf(field((row as? LedgerRow.Entry)?.description.orEmpty()))
    var value by mutableStateOf(field((row as? LedgerRow.Entry)?.value.orEmpty()))

    fun toRow() =
        if (isDate) LedgerRow.Date(date.text) else LedgerRow.Entry(description.text, value.text)
}

private val EMPTY_ENTRY = LedgerRow.Entry("", "")

/** La hoja entra en 200 ms: con el resorte de Material tarda medio segundo y se siente lenta. */
private object QuickMotion : MotionScheme by MotionScheme.standard() {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = tween(200, easing = LinearOutSlowInEasing)
}

/**
 * La hoja que edita una tabla (`_LedgerSheet` de `ledger.dart`). Cerrarla de cualquier forma guarda
 * lo escrito; [onClose] recibe el JSON, o null si se elimina la tabla.
 */
@Composable
fun LedgerSheet(json: String, onClose: (String?) -> Unit) {
    val text = LocalTextStyle.current
    MaterialTheme(motionScheme = QuickMotion) {
        // MaterialTheme repone el estilo de texto de Material; aquí manda el de DiezTheme.
        CompositionLocalProvider(LocalTextStyle provides text) { Sheet(json, onClose) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(json: String, onClose: (String?) -> Unit) {
    val colors = Diez.colors
    val initial = remember { parseLedger(json) }
    var date by remember { mutableStateOf(field(initial.date)) }
    var nextId by remember { mutableStateOf(0) }
    val rows = remember {
        mutableStateListOf<RowFields>().apply {
            initial.rows.ifEmpty { listOf(EMPTY_ENTRY) }.forEach { add(RowFields(nextId++, it)) }
        }
    }
    /** La fila recién añadida, que toma el foco al aparecer. */
    var added by remember { mutableStateOf<RowFields?>(null) }
    fun draft() = Ledger(date.text, rows.map { it.toRow() })

    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    fun close(result: () -> String?) {
        scope.launch { sheet.hide() }.invokeOnCompletion { onClose(result()) }
    }
    fun save() = draft().compact().toJson()

    fun add(vararg new: LedgerRow) {
        val fields = new.map { RowFields(nextId++, it) }
        rows.addAll(fields)
        added = fields.first()
        // Las filas solo existen a la vista: hay que llevar la lista hasta la nueva (tras la cabecera).
        scope.launch { list.animateScrollToItem(rows.indexOf(fields.first()) + 1) }
    }

    val screen = LocalConfiguration.current.screenHeightDp.dp
    val label = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.onSurface)

    ModalBottomSheet(
        onDismissRequest = { onClose(save()) },
        sheetState = sheet,
        containerColor = colors.cardBg,
    ) {
        Column(Modifier.fillMaxWidth().imePadding().heightIn(max = screen * 0.85f)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Tabla", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                TextButton(
                    onClick = { close { null } },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                ) {
                    Icon(Icons.Outlined.Delete, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Eliminar tabla")
                }
            }
            LazyColumn(
                Modifier.weight(1f, fill = false),
                state = list,
                // A la derecha 2 dp: la ✕ trae 14 de aire dentro de su botón y así se ve a 16.
                contentPadding = PaddingValues(start = 16.dp, end = 2.dp),
            ) {
                item(key = "head") {
                    Column {
                        // Una tabla sin llenar se abre lista para escribir la fecha.
                        // 14 + los 2 de la lista: centrada, y su borde coincide con el de las ✕.
                        DateField(date, { date = it }, Modifier.padding(end = 14.dp), autofocus = initial == Ledger())
                        Spacer(Modifier.size(16.dp))
                        Row {
                            Text("Descripción", Modifier.weight(3f), style = label)
                            Spacer(Modifier.width(8.dp))
                            Text("Valor", Modifier.weight(2f), style = label, textAlign = TextAlign.End)
                            Spacer(Modifier.width(48.dp))
                        }
                    }
                }
                items(rows, key = { it.id }) { row ->
                    val focus = row === added
                    Row(
                        Modifier.padding(top = if (row.isDate) 16.dp else 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (row.isDate) {
                            DateField(row.date, { row.date = it }, Modifier.weight(1f), autofocus = focus)
                        } else {
                            SheetField(
                                row.description,
                                { row.description = it },
                                "Descripción",
                                Modifier.weight(3f),
                                autofocus = focus,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = ImeAction.Next,
                                ),
                            )
                            Spacer(Modifier.width(8.dp))
                            SheetField(
                                row.value,
                                { new ->
                                    row.value = if (new.text == row.value.text) new else field(formatTypedValue(new.text))
                                },
                                "0",
                                Modifier.weight(2f),
                                align = TextAlign.End,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            )
                        }
                        IconButton(onClick = {
                            rows.remove(row)
                            if (rows.isEmpty()) rows.add(RowFields(nextId++, EMPTY_ENTRY))
                        }) {
                            Icon(
                                Icons.Rounded.Close,
                                if (row.isDate) "Quitar fecha" else "Quitar fila",
                                Modifier.size(20.dp),
                                tint = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
                item(key = "add") {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { add(EMPTY_ENTRY) }) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Agregar fila")
                        }
                        // Una fecha, con una fila vacía para escribir debajo.
                        TextButton(onClick = { add(LedgerRow.Date(""), EMPTY_ENTRY) }) {
                            Icon(Icons.Rounded.Event, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Agregar fecha")
                        }
                    }
                }
            }
            HorizontalDivider(color = colors.headerDivider)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                Arrangement.SpaceBetween,
                Alignment.CenterVertically,
            ) {
                Text("Total", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(
                    formatCents(draft().totalCents),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
            }
            Button(
                onClick = { close(::save) },
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                    .heightIn(min = 48.dp),
            ) {
                Text("Listo")
            }
        }
    }
}

@Composable
private fun DateField(
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    autofocus: Boolean = false,
) {
    SheetField(
        value,
        { new -> onChange(if (new.text == value.text) new else field(formatTypedDate(value.text, new.text))) },
        "dd/mm/aaaa",
        modifier.fillMaxWidth(),
        autofocus = autofocus,
        align = TextAlign.Center,
        weight = FontWeight.Bold,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        suffix = {
            TextButton(onClick = { onChange(field(LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))) }) {
                Text("Hoy")
            }
        },
    )
}

/** `TextField` denso con borde de radio 10: 1 en reposo y 2 con foco. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetField(
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    autofocus: Boolean = false,
    align: TextAlign = TextAlign.Start,
    weight: FontWeight = FontWeight.Normal,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    suffix: (@Composable () -> Unit)? = null,
) {
    val colors = Diez.colors
    val interaction = remember { MutableInteractionSource() }
    val requester = remember { FocusRequester() }
    val style = BaseTextStyle.copy(fontSize = 15.sp, fontWeight = weight, textAlign = align, color = colors.onSurface)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedBorderColor = colors.headerDivider,
        focusedBorderColor = colors.primary,
    )
    LaunchedEffect(autofocus) { if (autofocus) requester.requestFocus() }
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.focusRequester(requester),
        textStyle = style,
        singleLine = true,
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = keyboardOptions,
        interactionSource = interaction,
    ) { inner ->
        OutlinedTextFieldDefaults.DecorationBox(
            value = value.text,
            innerTextField = inner,
            enabled = true,
            singleLine = true,
            visualTransformation = VisualTransformation.None,
            interactionSource = interaction,
            placeholder = {
                Text(placeholder, Modifier.fillMaxWidth(), style = style.copy(color = colors.onSurfaceVariant))
            },
            trailingIcon = suffix,
            colors = fieldColors,
            contentPadding = PaddingValues(12.dp),
            container = {
                OutlinedTextFieldDefaults.Container(
                    enabled = true,
                    isError = false,
                    interactionSource = interaction,
                    colors = fieldColors,
                    shape = RoundedCornerShape(10.dp),
                )
            },
        )
    }
}
