package com.diezapp.diezapp.ui.calculations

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.domain.formatCurrency
import com.diezapp.diezapp.domain.fullDate
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.calculator.MONTH_NAMES
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezButton
import com.diezapp.diezapp.ui.kit.ScrollPage
import com.diezapp.diezapp.ui.kit.ink
import com.diezapp.diezapp.ui.nav.Routes
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

private val Cell = 40.dp
private val Badge = 34.dp
private val DAY_NAMES = listOf("Lu", "Ma", "Mi", "Ju", "Vi", "Sá", "Do")
private val MONTHS =
    listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
private val WEEKDAYS = listOf("Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom")

private fun YearMonth.bounds() = atDay(1) to atEndOfMonth()

/** El rango de fechas del PDF (`build_date_range_picker_view`). */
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

    val (count, total) = remember(first, last) {
        val start = first
        val end = last
        if (start != null && end != null) calculations.summary(start, end) else 0 to 0.0
    }

    AppScreen(Routes.PDF_EXPORT) {
        ScrollPage(top = 4.dp) {
            Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                RangeHeader(first, last)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (!picking) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .ink(colors.primary) {
                                        first = month.bounds().first
                                        last = month.bounds().second
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    MONTH_NAMES[month.monthValue - 1],
                                    color = if (first to last == month.bounds()) colors.primary else colors.onSurface,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .ink(colors.primary) {
                                    picking = !picking
                                    pickerYear = month.year
                                }
                                .padding(start = 4.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${if (picking) pickerYear else month.year}",
                                color = if (picking) colors.primary else colors.onSurface,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Icon(
                                if (picking) Icons.Rounded.ArrowDropUp else Icons.Rounded.ArrowDropDown,
                                contentDescription = "Cambiar mes o año",
                                Modifier.size(22.dp),
                                tint = colors.onSurfaceVariant,
                            )
                        }
                        Box(Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            // Se puede avanzar a años futuros, como en Flet.
                            NavButton(Icons.Rounded.ChevronLeft, "Anterior") {
                                if (picking) pickerYear-- else month = month.minusMonths(1)
                            }
                            NavButton(Icons.Rounded.ChevronRight, "Siguiente") {
                                if (picking) pickerYear++ else month = month.plusMonths(1)
                            }
                        }
                    }
                    // Los puntos: solo se consulta lo que está a la vista.
                    if (picking) {
                        val withData = remember(pickerYear) {
                            (1..12).map { YearMonth.of(pickerYear, it) }
                                .filter { calculations.summary(it.atDay(1), it.atEndOfMonth()).first > 0 }.toSet()
                        }
                        MonthPanel(pickerYear, month, first, last, withData, today) {
                            month = it
                            picking = false
                        }
                    } else {
                        val withData = remember(month) {
                            (1..month.lengthOfMonth()).map(month::atDay)
                                .filter { calculations.summary(it, it).first > 0 }.toSet()
                        }
                        DayGrid(month, first, last, withData, today, ::tap)
                    }
                }
                // El separador expansible de Flet no crece dentro del scroll, pero suma su espaciado.
                Spacer(Modifier)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            when {
                                first == null || last == null -> "Toca dos días, o el mes entero"
                                count == 0 -> "Sin cálculos en este rango"
                                count == 1 -> "1 cálculo"
                                else -> "$count cálculos"
                            },
                            color = colors.onSurfaceVariant,
                            fontSize = 13.sp,
                        )
                        if (count > 0) {
                            Text(
                                formatCurrency(total),
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    val enabled = count > 0
                    // Los grises del botón apagado, medidos en las capturas de Flet.
                    val off = if (colors.isDark) Color(0xFF29292A) else Color(0xFFABADAF)
                    val offText = if (colors.isDark) Color(0xFF757779) else Color(0xFF757B83)
                    DiezButton(
                        onClick = {
                            val start = first ?: return@DiezButton
                            val end = last ?: return@DiezButton
                            app.exportRange = start to end
                            app.go(Routes.PDF_PREVIEW)
                        },
                        container = if (enabled) colors.primary else off,
                        content = if (enabled) colors.onPrimary else offText,
                        elevation = if (enabled) 0.dp else 1.dp,
                        modifier = Modifier.fillMaxWidth(),
                        radius = 12.dp,
                        enabled = enabled,
                        horizontal = 20.dp,
                    ) {
                        Text(
                            when {
                                count == 0 -> "Ver cálculos"
                                count == 1 -> "Ver 1 cálculo"
                                else -> "Ver $count cálculos"
                            },
                            Modifier.padding(vertical = 14.dp),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

/** Como una tarjeta de embarque: inicio y fin en los bordes y los días en medio. */
@Composable
private fun RangeHeader(first: LocalDate?, last: LocalDate?) {
    val colors = Diez.colors
    // El hueco que llena el próximo toque va en el color de acento.
    val active = if (first == null) "start" else if (last == null) "end" else ""
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        DateSlot(first, "Inicio", active == "start", Alignment.Start)
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                SpanDot(first != null)
                Box(
                    Modifier.weight(1f).height(1.5.dp)
                        .background(if (first != null && last != null) colors.primary else colors.outline),
                )
                SpanDot(last != null)
            }
            val days = if (first != null && last != null) ChronoUnit.DAYS.between(first, last) + 1 else null
            Text(
                when {
                    days == 1L -> "1 día"
                    days != null -> "$days días"
                    first != null -> "Elige el fin"
                    else -> "Elige el inicio"
                },
                color = if (days != null) colors.primary else colors.onSurfaceVariant,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
            )
        }
        DateSlot(last, "Fin", active == "end", Alignment.End)
    }
}

@Composable
private fun DateSlot(day: LocalDate?, hint: String, active: Boolean, align: Alignment.Horizontal) {
    val colors = Diez.colors
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = align) {
        Box(Modifier.height(32.dp), contentAlignment = Alignment.Center) {
            if (day != null) {
                Text(
                    "${day.dayOfMonth} ${MONTHS[day.monthValue - 1]}",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
            } else {
                Box(Modifier.width(22.dp).height(3.dp).background(colors.outline, RoundedCornerShape(2.dp)))
            }
        }
        Text(
            day?.let { "${WEEKDAYS[it.dayOfWeek.value - 1]} · ${it.year}" } ?: hint,
            color = if (active) colors.primary else colors.onSurfaceVariant,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun SpanDot(filled: Boolean) {
    val colors = Diez.colors
    Box(
        Modifier.size(8.dp).then(
            if (filled) Modifier.background(colors.primary, CircleShape)
            else Modifier.border(1.5.dp, colors.outline, CircleShape),
        ),
    )
}

@Composable
private fun NavButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val colors = Diez.colors
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(colors.cardBg)
            .border(1.dp, colors.outline, CircleShape)
            .ink(colors.onSurface, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, Modifier.size(20.dp), tint = colors.onSurface)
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
    val colors = Diez.colors
    val lead = month.atDay(1).dayOfWeek.value - 1
    val days = List<LocalDate?>(lead) { null } + (1..month.lengthOfMonth()).map(month::atDay)
    val weeks = (days + List((7 - days.size % 7) % 7) { null }).chunked(7)
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row {
            DAY_NAMES.forEach {
                Box(Modifier.width(Cell).height(28.dp), contentAlignment = Alignment.Center) {
                    Text(
                        it,
                        color = colors.onSurfaceVariant.copy(alpha = 0.7f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        weeks.forEach { week ->
            Row {
                week.forEach { day -> DayCell(day, first, last, day != null && day in withData, today, onTap) }
            }
        }
    }
}

@Composable
private fun DayCell(
    day: LocalDate?,
    first: LocalDate?,
    last: LocalDate?,
    hasData: Boolean,
    today: LocalDate,
    onTap: (LocalDate) -> Unit,
) {
    if (day == null) {
        Box(Modifier.size(Cell))
        return
    }
    val colors = Diez.colors
    val isStart = day == first && last != null && first != last
    val isEnd = day == last && day != first
    val marked = day == first || day == last
    val between = first != null && last != null && day > first && day < last
    val track = colors.primary.copy(alpha = 0.10f)
    val textColor = when {
        marked -> if (colors.isDark) Color(0xFF064E3B) else Color.White
        between || day == today -> colors.primary
        else -> colors.onSurface
    }
    Box(
        Modifier
            .size(Cell)
            .clickable(interactionSource = null, indication = null, role = Role.Button) { onTap(day) }
            .semantics {
                selected = marked || between
                contentDescription = fullDate(day.atStartOfDay().atOffset(ZoneOffset.UTC))
            },
        contentAlignment = Alignment.Center,
    ) {
        // La pista del rango: media celda en los extremos.
        if (between) Box(Modifier.width(Cell).height(Badge).background(track))
        if (isStart) Box(Modifier.align(Alignment.CenterEnd).width(Cell / 2).height(Badge).background(track))
        if (isEnd) Box(Modifier.align(Alignment.CenterStart).width(Cell / 2).height(Badge).background(track))
        if (marked) {
            Box(Modifier.size(Badge).background(colors.primary, CircleShape))
        } else if (!between && day == today) {
            Box(Modifier.size(Badge).border(1.2.dp, colors.primary, CircleShape))
        }
        Text(
            "${day.dayOfMonth}",
            Modifier.offset(y = (-1).dp),
            color = textColor,
            fontSize = 13.sp,
            fontWeight = when {
                marked -> FontWeight.SemiBold
                between || day == today -> FontWeight.Medium
                else -> FontWeight.Normal
            },
        )
        if (hasData) {
            // `Alignment(0, 0.62)`: (40 - 4) / 2 * 1.62.
            Box(
                Modifier.align(Alignment.TopCenter).offset(y = 29.dp).size(4.dp)
                    .background(if (marked) textColor else colors.primary, CircleShape),
            )
        }
    }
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
    val onBadge = if (colors.isDark) Color(0xFF064E3B) else Color.White
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    Column(
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    current -> colors.primary
                                    inRange -> colors.primary.copy(alpha = 0.10f)
                                    else -> Color.Transparent
                                },
                            )
                            .then(
                                if (month == YearMonth.from(today) && !current) {
                                    Modifier.border(1.2.dp, colors.primary, CircleShape)
                                } else {
                                    Modifier
                                },
                            )
                            .ink(colors.primary) { onPick(month) },
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            MONTHS[number - 1].replaceFirstChar(Char::uppercaseChar),
                            color = when {
                                current -> onBadge
                                inRange -> colors.primary
                                else -> colors.onSurface
                            },
                            fontSize = 14.sp,
                            fontWeight = if (current || inRange) FontWeight.SemiBold else FontWeight.Medium,
                        )
                        Box(
                            Modifier.size(4.dp).background(
                                when {
                                    month !in withData -> Color.Transparent
                                    current -> onBadge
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
