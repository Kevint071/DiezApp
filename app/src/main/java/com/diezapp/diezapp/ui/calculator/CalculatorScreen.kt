package com.diezapp.diezapp.ui.calculator

import android.view.animation.PathInterpolator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.domain.Distribution
import com.diezapp.diezapp.domain.calculateDistribution
import com.diezapp.diezapp.domain.formatTypedAmount
import com.diezapp.diezapp.domain.parseAmount
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.BaseTextStyle
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezButton
import com.diezapp.diezapp.ui.kit.DistributionBreakdown
import com.diezapp.diezapp.ui.kit.ScrollPage
import com.diezapp.diezapp.ui.kit.ToastKind
import com.diezapp.diezapp.ui.kit.ink
import com.diezapp.diezapp.ui.nav.Routes
import java.time.LocalDate
import kotlinx.coroutines.launch

/** Las curvas de Flutter. */
internal val EaseOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)
internal val EaseOutCubic = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)
private val EaseOutBack = PathInterpolator(0.175f, 0.885f, 0.32f, 1.275f).let { Easing(it::getInterpolation) }

private val MONTHS =
    listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
private val WEEKDAYS = listOf("Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom")

/** `Hoy, 8 oct 2026`, `Ayer, 7 oct 2026` o `Vie, 15 mar 2024`. */
internal fun dateRowLabel(value: LocalDate, today: LocalDate): String {
    val prefix = when (value) {
        today -> "Hoy"
        today.minusDays(1) -> "Ayer"
        else -> WEEKDAYS[value.dayOfWeek.value - 1]
    }
    return "$prefix, ${value.dayOfMonth} ${MONTHS[value.monthValue - 1]} ${value.year}"
}

private val BigAmount = BaseTextStyle.copy(fontSize = 32.sp, fontWeight = FontWeight.Bold)

/** `calculator_page.py`. Se vacía cada vez que se entra. */
@Composable
fun CalculatorScreen() {
    val app = LocalApp.current
    val percentage = app.settings.fundPercentage
    var field by remember { mutableStateOf(TextFieldValue()) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<Distribution?>(null) }
    var saved by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var sheet by remember { mutableStateOf(false) }
    // Cuenta las veces que se pulsa calcular: la barra crece en cada una.
    var runs by remember { mutableIntStateOf(0) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    fun hideKeyboard() {
        focus.clearFocus()
        keyboard?.hide()
    }

    fun distributionOf(text: String): Distribution? {
        val amount = parseAmount(text) ?: return null
        return if (amount.isFinite()) calculateDistribution(amount, percentage) else null
    }

    fun calculate() {
        if (parseAmount(field.text) == null) {
            error = "Ingresa un número válido"
            return
        }
        val distribution = distributionOf(field.text)
        if (distribution == null) {
            error = "Ingresa un importe válido"
            return
        }
        error = null
        saved = false
        result = distribution
        runs++
        hideKeyboard()
    }

    fun type(new: TextFieldValue) {
        val text = formatTypedAmount(new.text)
        if (text == field.text) {
            field = field.copy(selection = TextRange(new.selection.end.coerceAtMost(text.length)))
            return
        }
        field = TextFieldValue(text, TextRange(text.length))
        if (text.isNotEmpty()) error = null
        // Con el desglose a la vista, lo que se ve es lo que se guarda (cambio acordado 2).
        if (result != null) {
            result = distributionOf(text)
            saved = false
        }
    }

    fun save() {
        if (app.container.calculationConflicts.count() > 0) {
            app.showToast("Resuelve los conflictos antes de guardar", ToastKind.Warning)
            return
        }
        val amount = parseAmount(field.text) ?: return
        app.container.calculations.add(amount, percentage, date)
        saved = true
    }

    AppScreen(Routes.CALCULATOR) {
        ScrollPage(top = 8.dp) {
            Column(
                Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AmountInput(field, error, percentage, ::type, ::calculate)
                result?.let { Results(it, percentage, runs) }
            }
            if (result != null) {
                ActionBar(date, saved, onDate = { hideKeyboard(); sheet = true }, onSave = ::save)
            }
        }
    }
    if (sheet) {
        DateSheet(date, onDismiss = { sheet = false }) {
            date = it
            sheet = false
        }
    }
}

@Composable
private fun AmountInput(
    value: TextFieldValue,
    error: String?,
    percentage: Int,
    onValueChange: (TextFieldValue) -> Unit,
    onCalculate: () -> Unit,
) {
    val colors = Diez.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hasValue = value.text.isNotEmpty()
    val big = BigAmount

    Column {
        Text("Cantidad neta", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "$",
                color = if (hasValue) colors.primary else colors.onSurfaceVariant,
                style = big,
            )
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .semantics { if (error != null) error(error) },
                textStyle = big.copy(color = colors.onSurface, lineHeight = 1.5.em, letterSpacing = 0.5.sp),
                singleLine = true,
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onCalculate() }),
                interactionSource = interaction,
            ) { inner ->
                Box {
                    if (!hasValue) Text("0", color = colors.onSurfaceVariant.copy(alpha = 0.6f), style = big)
                    inner()
                }
            }
            // Escondido hasta que hay un importe; entonces aparece con rebote.
            val alpha by animateFloatAsState(if (hasValue) 1f else 0f, tween(180, easing = EaseOut), label = "a")
            val scale by animateFloatAsState(if (hasValue) 1f else 0.6f, tween(260, easing = EaseOutBack), label = "s")
            Box(
                Modifier
                    .size(48.dp)
                    .graphicsLayer {
                        this.alpha = alpha
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (hasValue) colors.button else colors.outline)
                    .then(if (hasValue) Modifier.ink(colors.onButton, onClick = onCalculate) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.ArrowForward,
                    contentDescription = if (hasValue) "Calcular" else null,
                    Modifier.size(22.dp),
                    tint = if (hasValue) colors.onButton else colors.onSurfaceVariant,
                )
            }
        }
        if (error != null) Text(error, color = colors.error, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        val line by animateDpAsState(if (focused || error != null) 2.dp else 1.dp, tween(200), label = "line")
        Box(
            Modifier.fillMaxWidth().height(line).background(
                when {
                    error != null -> colors.error
                    focused -> colors.primary
                    else -> colors.inputBorder
                },
            ),
        )
        Spacer(Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Info, contentDescription = null, Modifier.size(14.dp), tint = colors.onSurfaceVariant)
            Text("Fondo local configurado al $percentage%", color = colors.onSurfaceVariant, fontSize = 12.sp)
        }
    }
}

@Composable
private fun Results(distribution: Distribution, percentage: Int, runs: Int) {
    val entrance = remember { Animatable(0f) }
    val slide = remember { Animatable(1f) }
    val bar = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { entrance.animateTo(1f, tween(260, easing = EaseOut)) }
        launch { slide.animateTo(0f, tween(320, easing = EaseOutCubic)) }
    }
    LaunchedEffect(runs) {
        bar.snapTo(0f)
        bar.animateTo(1f, tween(650, easing = EaseOutCubic))
    }
    Column(
        Modifier.graphicsLayer {
            alpha = entrance.value
            translationY = 0.04f * size.height * slide.value
        },
    ) {
        Spacer(Modifier.height(12.dp))
        Text("Desglose", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        DistributionBreakdown(
            distribution,
            percentage,
            Modifier.graphicsLayer {
                scaleX = bar.value
                transformOrigin = TransformOrigin(0f, 0.5f)
            },
        )
    }
}

/** La fecha solo importa al guardar, así que va junto a «Guardar». */
@Composable
private fun ActionBar(date: LocalDate, saved: Boolean, onDate: () -> Unit, onSave: () -> Unit) {
    val colors = Diez.colors
    val entrance = remember { Animatable(0f) }
    val slide = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        launch { entrance.animateTo(1f, tween(220, easing = EaseOut)) }
        launch { slide.animateTo(0f, tween(320, easing = EaseOutCubic)) }
    }
    Column(
        Modifier
            .graphicsLayer {
                alpha = entrance.value
                translationY = 0.15f * size.height * slide.value
            }
            .padding(start = 12.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.padding(start = 12.dp).fillMaxWidth().height(1.dp).background(colors.outline))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val dim by animateFloatAsState(if (saved) 0.6f else 1f, tween(200), label = "date")
            Column(
                Modifier
                    .alpha(dim)
                    .clip(RoundedCornerShape(12.dp))
                    .ink(colors.primary, enabled = !saved, onClick = onDate)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("Fecha del cálculo", color = colors.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedContent(
                        date,
                        transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(140)) },
                        label = "fecha",
                    ) { Text(dateRowLabel(it, LocalDate.now()), fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                    Icon(
                        Icons.Rounded.ExpandMore,
                        contentDescription = "Cambiar fecha",
                        Modifier.size(18.dp),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
            SaveButton(saved, "Guardar", "Guardado", onSave)
        }
    }
}

/** El botón de 150×48 que pasa a «✓ …» sin moverse. */
@Composable
internal fun SaveButton(saved: Boolean, label: String, done: String, onClick: () -> Unit) {
    val colors = Diez.colors
    val background = if (saved) colors.navigationIndicator else colors.button
    val foreground = if (saved) colors.primary else colors.onButton
    DiezButton(
        onClick,
        background,
        foreground,
        Modifier.width(150.dp).height(48.dp),
        radius = 14.dp,
        enabled = !saved,
        horizontal = 16.dp,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (saved) Icon(Icons.Rounded.Check, contentDescription = null, Modifier.size(18.dp))
            Text(
                if (saved) done else label,
                color = foreground,
                fontSize = 15.sp,
                fontWeight = if (saved) FontWeight.SemiBold else FontWeight.Bold,
            )
        }
    }
}
