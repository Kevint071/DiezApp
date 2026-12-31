package com.diezapp.diezapp.ui.calculations

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.domain.formatCurrency
import com.diezapp.diezapp.domain.fullDate
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.calculator.EaseOut
import com.diezapp.diezapp.ui.calculator.MONTH_NAMES
import com.diezapp.diezapp.ui.calculator.monthWeeks
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezButton
import com.diezapp.diezapp.ui.kit.DiezIconButton
import com.diezapp.diezapp.ui.kit.ink
import com.diezapp.diezapp.ui.nav.Routes
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

private val Badge = 40.dp
private val WeekdayRowHeight = 28.dp
private val DAY_NAMES = listOf("Lu", "Ma", "Mi", "Ju", "Vi", "Sá", "Do")
private val MONTHS =
    listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
private val WEEKDAYS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")

/** El rango de fechas del PDF: el rango arriba, el calendario y el resultado abajo. */
@Composable
fun ExportScreen() {
    val app = LocalApp.current
    val colors = Diez.colors
    val today = remember { LocalDate.now() }
    val calculations = app.container.calculations
    var first by remember { mutableStateOf<LocalDate?>(null) }
    var last by remember { mutableStateOf<LocalDate?>(null) }
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var picking by remember { mutableStateOf(false) }
    var pickerYear by remember { mutableIntStateOf(today.year) }

    fun tap(day: LocalDate) {
        val start = first
        when {
            start == null || last != null -> {
                first = day
                last = null
            }
            day < start -> {
                first = day
                last = start
            }
            else -> last = day
        }
    }

    AppScreen(Routes.PDF_EXPORT) {
        BoxWithConstraints {
            // En pantallas bajas no cabe todo: ahí la página se desplaza.
            val height = maxOf(maxHeight, 545.dp * LocalDensity.current.fontScale)
            // La semana crece con la pantalla, con tope para que no se abra más que los huecos.
            val week = ((height - 400.dp) / 5).coerceIn(43.dp, 66.dp)
            Column(Modifier.verticalScroll(rememberScrollState()).height(height)) {
                Gap()
                RangeHeader(first, last)
                Gap(24.dp)
                val shownMonth = if (picking) YearMonth.of(pickerYear, month.monthValue) else month
                val periods = listOf(
                    "Mes entero" to (shownMonth.atDay(1) to shownMonth.atEndOfMonth()),
                    "Año entero" to (LocalDate.of(shownMonth.year, 1, 1) to LocalDate.of(shownMonth.year, 12, 31)),
                )
                PeriodSelector(periods, first to last) {
                    first = it.first
                    last = it.second
                }
                Gap(16.dp)
                Row(
                    Modifier.padding(start = 14.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .ink(colors.primary) {
                                picking = !picking
                                pickerYear = month.year
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (picking) "$pickerYear" else "${MONTH_NAMES[month.monthValue - 1]} ${month.year}",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        val turn by animateFloatAsState(
                            if (picking) 180f else 0f,
                            tween(220, easing = EaseOut),
                            label = "turn",
                        )
                        Icon(
                            Icons.Rounded.ExpandMore,
                            contentDescription = "Cambiar mes o año",
                            Modifier.size(20.dp).rotate(turn),
                            tint = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    // Se puede avanzar a años futuros, como en Flet.
                    DiezIconButton(
                        Icons.Rounded.ChevronLeft,
                        "Anterior",
                        { if (picking) pickerYear-- else month = month.minusMonths(1) },
                        tint = colors.onSurface,
                        size = 40.dp,
                    )
                    DiezIconButton(
                        Icons.Rounded.ChevronRight,
                        "Siguiente",
                        { if (picking) pickerYear++ else month = month.plusMonths(1) },
                        tint = colors.onSurface,
                        size = 40.dp,
                    )
                }
                AnimatedContent(
                    picking to shownMonth,
                    // El mismo alto en todos los meses: las semanas se lo reparten.
                    Modifier.padding(horizontal = 16.dp).height(WeekdayRowHeight + week * 5),
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
                    label = "calendario",
                ) { (months, shown) ->
                    // Los puntos: solo se consulta lo que está a la vista.
                    if (months) {
                        val withData = remember(shown.year) {
                            (1..12).map { YearMonth.of(shown.year, it) }
                                .filter { calculations.summary(it.atDay(1), it.atEndOfMonth()).first > 0 }.toSet()
                        }
                        MonthPanel(shown.year, month, first, last, withData, today) {
                            month = it
                            picking = false
                        }
                    } else {
                        val withData = remember(shown) {
                            (1..shown.lengthOfMonth()).map(shown::atDay)
                                .filter { calculations.summary(it, it).first > 0 }.toSet()
                        }
                        DayGrid(shown, first, last, withData, today, ::tap)
                    }
                }
                Gap(4.dp)
                ExportFooter(first, last) { start, end ->
                    app.exportRange = start to end
                    app.go(Routes.PDF_PREVIEW)
                }
                Gap()
            }
        }
    }
}

/**
 * Un hueco entre bloques. El sobrante se reparte igual entre todos y [extra] compensa el aire que
 * los vecinos no traen, para que a la vista midan lo mismo.
 */
@Composable
private fun ColumnScope.Gap(extra: Dp = 0.dp) {
    Spacer(Modifier.height(extra))
    Spacer(Modifier.weight(1f))
}

/** El rango en una frase, sin repetir el mes ni el año que comparten sus extremos. */
internal fun rangeLabel(first: LocalDate, last: LocalDate): String {
    fun month(day: LocalDate) = "${day.dayOfMonth} ${MONTHS[day.monthValue - 1]}"
    val end = "${month(last)} ${last.year}"
    return when {
        first == last -> end
        YearMonth.from(first) == YearMonth.from(last) -> "${first.dayOfMonth} – $end"
        first.year == last.year -> "${month(first)} – $end"
        else -> "${month(first)} ${first.year} – $end"
    }
}

/** El rango elegido o, en color de acento, lo que falta por tocar. */
@Composable
private fun RangeHeader(first: LocalDate?, last: LocalDate?) {
    val colors = Diez.colors
    AnimatedContent(
        first to last,
        Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
        label = "rango",
    ) { (start, end) ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (start == null) "Toca el primer día" else rangeLabel(start, end ?: start),
                color = if (start == null) colors.primary else colors.onSurface,
                // Siempre una línea del mismo alto, para que el calendario no se mueva.
                fontSize = if (start != null && end != null && start.year != end.year) 23.sp else 28.sp,
                lineHeight = 36.sp,
                maxLines = 1,
                fontWeight = if (start == null) FontWeight.Medium else FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Text(
                when {
                    start == null -> "y después el último"
                    end == null -> "Ahora toca el último día"
                    start == end -> WEEKDAYS[start.dayOfWeek.value - 1].replaceFirstChar(Char::uppercaseChar)
                    else -> {
                        val days = ChronoUnit.DAYS.between(start, end) + 1
                        "De ${WEEKDAYS[start.dayOfWeek.value - 1]} a ${WEEKDAYS[end.dayOfWeek.value - 1]}, $days días"
                    }
                },
                color = if (start != null && end == null) colors.primary else colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Atajos a un periodo completo: dos mitades iguales, como el selector de Balances. */
@Composable
private fun PeriodSelector(
    periods: List<Pair<String, Pair<LocalDate, LocalDate>>>,
    range: Pair<LocalDate?, LocalDate?>,
    onPick: (Pair<LocalDate, LocalDate>) -> Unit,
) {
    val colors = Diez.colors
    Row(
        Modifier
            .padding(horizontal = 24.dp)
            .fillMaxWidth()
            .height(52.dp)
            .clip(CircleShape)
            .border(1.dp, colors.outline, CircleShape),
    ) {
        periods.forEachIndexed { index, (label, period) ->
            if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(colors.outline))
            val active = range == period
            val container by animateColorAsState(if (active) colors.heroBg else Color.Transparent, tween(200), label = "p")
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(container)
                    .semantics { selected = active }
                    .ink(colors.primary) { onPick(period) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (active) colors.heroFg else colors.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Lo que saldrá en el PDF: con las dos fechas, cuántos cálculos son y cuánto suman; debajo, el botón. */
@Composable
private fun ExportFooter(first: LocalDate?, last: LocalDate?, onExport: (LocalDate, LocalDate) -> Unit) {
    val colors = Diez.colors
    val calculations = LocalApp.current.container.calculations
    val summary = remember(first, last) {
        if (first != null && last != null) calculations.summary(first, last) else null
    }
    val enabled = summary != null && summary.first > 0
    val container by animateColorAsState(if (enabled) colors.button else colors.divider, tween(220), label = "c")
    Column(Modifier.padding(horizontal = 24.dp)) {
        // Sin las dos fechas va vacío pero ocupa lo mismo: nada se mueve al elegirlas.
        AnimatedContent(
            summary,
            Modifier.fillMaxWidth(),
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
            label = "resumen",
        ) { shown ->
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 12.dp)) {
                Text(
                    shown?.first?.let { if (it == 1) "1 cálculo" else "$it cálculos" }.orEmpty(),
                    Modifier.weight(1f).alignByBaseline(),
                    color = colors.onSurfaceVariant,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    shown?.let { formatCurrency(it.second) }.orEmpty(),
                    Modifier.alignByBaseline(),
                    color = colors.onSurface,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
        DiezButton(
            onClick = { if (first != null && last != null) onExport(first, last) },
            container = container,
            content = if (enabled) colors.onButton else colors.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            radius = 16.dp,
            enabled = enabled,
        ) {
            Text("Ver cálculos", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun DayGrid(
    month: YearMonth,
    first: LocalDate?,
    last: LocalDate?,
    withData: Set<LocalDate>,
    today: LocalDate,
    onTap: (LocalDate) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row {
            DAY_NAMES.forEach {
                Box(Modifier.weight(1f).height(WeekdayRowHeight), contentAlignment = Alignment.Center) {
                    Text(it, color = Diez.colors.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        monthWeeks(month).filter { week -> week.any { it != null } }.forEach { week ->
            Row(Modifier.weight(1f)) {
                week.forEach { day ->
                    if (day == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        DayCell(day, first, last, day in withData, today, Modifier.weight(1f)) { onTap(day) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    day: LocalDate,
    first: LocalDate?,
    last: LocalDate?,
    hasData: Boolean,
    today: LocalDate,
    modifier: Modifier,
    onTap: () -> Unit,
) {
    val colors = Diez.colors
    val marked = day == first || day == last
    val inRange = first != null && last != null && day in first..last
    val textColor = when {
        marked -> colors.onButton
        inRange -> colors.heroFg
        day == today -> colors.primary
        else -> colors.onSurface
    }
    Box(
        modifier
            .fillMaxHeight()
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onTap)
            .semantics {
                selected = marked || inRange
                contentDescription =
                    fullDate(day.atStartOfDay().atOffset(ZoneOffset.UTC)) + if (hasData) ", con cálculos" else ""
            },
        contentAlignment = Alignment.Center,
    ) {
        // La pista del rango: acaba en círculo en los extremos y donde se corta la semana o el mes.
        if (inRange && first != last) {
            val opensRow = day.dayOfWeek == DayOfWeek.MONDAY || day.dayOfMonth == 1
            val closesRow = day.dayOfWeek == DayOfWeek.SUNDAY || day.dayOfMonth == day.lengthOfMonth()
            Box(Modifier.size(Badge).background(colors.heroBg, CircleShape))
            Row {
                TrackHalf(visible = day != first && !opensRow)
                TrackHalf(visible = day != last && !closesRow)
            }
        }
        if (marked) {
            Box(Modifier.size(Badge).background(colors.button, CircleShape))
        } else if (!inRange && day == today) {
            Box(Modifier.size(Badge).border(1.5.dp, colors.primary, CircleShape))
        }
        Text(
            "${day.dayOfMonth}",
            Modifier.offset(y = (-2).dp),
            color = textColor,
            fontSize = 16.sp,
            fontWeight = if (marked || day == today) FontWeight.Bold else FontWeight.Normal,
        )
        if (hasData) {
            Box(
                Modifier.offset(y = 12.dp).size(4.dp)
                    .background(if (marked) textColor else colors.primary, CircleShape),
            )
        }
    }
}

@Composable
private fun RowScope.TrackHalf(visible: Boolean) {
    Box(Modifier.weight(1f).height(Badge).background(if (visible) Diez.colors.heroBg else Color.Transparent))
}

/** Salto a un mes y año; no toca el rango a medias. */
@Composable
private fun MonthPanel(
    year: Int,
    shown: YearMonth,
    first: LocalDate?,
    last: LocalDate?,
    withData: Set<YearMonth>,
    today: LocalDate,
    onPick: (YearMonth) -> Unit,
) {
    val colors = Diez.colors
    Column(
        Modifier.fillMaxSize().padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        (1..12).chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { number ->
                    val month = YearMonth.of(year, number)
                    val current = month == shown
                    val inRange = if (first != null && last != null) {
                        month.atDay(1) <= last && month.atEndOfMonth() >= first
                    } else {
                        first != null && YearMonth.from(first) == month
                    }
                    val textColor = when {
                        current -> colors.onButton
                        inRange -> colors.heroFg
                        else -> colors.onSurface
                    }
                    Column(
                        Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    current -> colors.button
                                    inRange -> colors.heroBg
                                    else -> Color.Transparent
                                },
                            )
                            .then(
                                if (month == YearMonth.from(today) && !current) {
                                    Modifier.border(1.5.dp, colors.primary, CircleShape)
                                } else {
                                    Modifier
                                },
                            )
                            .ink(colors.primary) { onPick(month) },
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            MONTHS[number - 1].replaceFirstChar(Char::uppercaseChar),
                            color = textColor,
                            fontSize = 15.sp,
                            fontWeight = if (current || inRange) FontWeight.Bold else FontWeight.Medium,
                        )
                        Box(
                            Modifier.size(4.dp).background(
                                when {
                                    month !in withData -> Color.Transparent
                                    current -> textColor
                                    else -> colors.primary
                                },
                                CircleShape,
                            ),
                        )
                    }
                }
            }
        }
    }
}
