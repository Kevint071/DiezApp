package com.diezapp.diezapp.ui.calculator

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezIconButton
import com.diezapp.diezapp.ui.kit.DiezSheet
import com.diezapp.diezapp.ui.kit.ink
import java.time.LocalDate
import java.time.YearMonth

private const val FIRST_YEAR = 2000
private val DAY_NAMES = listOf("Lu", "Ma", "Mi", "Ju", "Vi", "Sá", "Do")
private val CellHeight = 38.dp
private val WeekdayRowHeight = 24.dp

/** Siempre seis filas, para que la hoja no salte entre meses. */
private const val WEEKS_SHOWN = 6

internal val MONTH_NAMES = listOf(
    "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
    "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre",
)

private enum class Mode { DAYS, YEARS, MONTHS }

/** Semanas de [month] empezando en lunes, rellenas con null hasta seis filas. */
internal fun monthWeeks(month: YearMonth): List<List<LocalDate?>> {
    val lead = month.atDay(1).dayOfWeek.value - 1
    return List(WEEKS_SHOWN * 7) { index ->
        (index - lead + 1).takeIf { it in 1..month.lengthOfMonth() }?.let(month::atDay)
    }.chunked(7)
}

/** `date_sheet.py`: sin futuro y desde 2000; días → años → meses. */
@Composable
fun DateSheet(selected: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val colors = Diez.colors
    val today = remember { LocalDate.now() }
    val picked = minOf(selected, today)
    var month by remember { mutableStateOf(YearMonth.from(picked)) }
    var mode by remember { mutableStateOf(Mode.DAYS) }
    val inDays = mode == Mode.DAYS

    DiezSheet(onDismiss) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Fecha del cálculo", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Shortcut("Hoy", picked == today) { onPick(today) }
                    Shortcut("Ayer", picked == today.minusDays(1)) { onPick(today.minusDays(1)) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .ink(colors.primary) {
                            mode = if (mode == Mode.DAYS || mode == Mode.MONTHS) Mode.YEARS else Mode.DAYS
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (inDays) "${MONTH_NAMES[month.monthValue - 1]} ${month.year}" else "${month.year}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val turn by animateFloatAsState(if (inDays) 0f else 180f, tween(220, easing = EaseOut), label = "turn")
                    Icon(
                        Icons.Rounded.ExpandMore,
                        contentDescription = "Elegir año",
                        Modifier.size(20.dp).rotate(turn),
                        tint = colors.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.weight(1f))
                MonthButton(true, inDays, month > YearMonth.of(FIRST_YEAR, 1)) { month = month.minusMonths(1) }
                MonthButton(false, inDays, month < YearMonth.from(today)) { month = month.plusMonths(1) }
            }
            Box(Modifier.fillMaxWidth().height(WeekdayRowHeight + CellHeight * WEEKS_SHOWN).clipToBounds()) {
                AnimatedContent(
                    mode to month,
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
                    label = "calendario",
                ) { (shownMode, shown) ->
                    when (shownMode) {
                        Mode.DAYS -> Days(shown, picked, today, onPick)
                        Mode.YEARS -> Grid((today.year downTo FIRST_YEAR).toList(), columns = 4, height = 40.dp) { year ->
                            Tile("$year", active = year == shown.year, faded = false) {
                                val value = if (year == today.year) {
                                    minOf(shown.monthValue, today.monthValue)
                                } else {
                                    shown.monthValue
                                }
                                month = YearMonth.of(year, value)
                                mode = Mode.MONTHS
                            }
                        }
                        Mode.MONTHS -> Grid((1..12).toList(), columns = 3, height = 52.dp) { number ->
                            val value = YearMonth.of(shown.year, number)
                            Tile(
                                MONTH_NAMES[number - 1],
                                active = value == YearMonth.from(picked),
                                faded = value > YearMonth.from(today),
                            ) {
                                month = value
                                mode = Mode.DAYS
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthButton(back: Boolean, visible: Boolean, inRange: Boolean, onClick: () -> Unit) {
    val colors = Diez.colors
    val enabled = visible && inRange
    DiezIconButton(
        if (back) Icons.Rounded.ChevronLeft else Icons.Rounded.ChevronRight,
        if (back) "Mes anterior" else "Mes siguiente",
        onClick,
        tint = if (enabled) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.5f),
        size = 40.dp,
        iconSize = 22.dp,
        enabled = enabled,
        modifier = Modifier.alpha(if (visible) 1f else 0f),
    )
}

@Composable
private fun Shortcut(label: String, active: Boolean, onClick: () -> Unit) {
    val colors = Diez.colors
    Box(
        Modifier
            .clip(CircleShape)
            .then(
                if (active) Modifier.background(colors.navigationIndicator)
                else Modifier.border(1.dp, colors.outline, CircleShape),
            )
            .ink(colors.primary, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            label,
            color = if (active) colors.primary else colors.onSurfaceVariant,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun Days(month: YearMonth, selected: LocalDate, today: LocalDate, onPick: (LocalDate) -> Unit) {
    val colors = Diez.colors
    Column {
        Row(Modifier.height(WeekdayRowHeight)) {
            DAY_NAMES.forEach {
                Box(Modifier.weight(1f).height(WeekdayRowHeight), contentAlignment = Alignment.Center) {
                    Text(it, color = colors.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        monthWeeks(month).forEach { week ->
            Row {
                week.forEach { day ->
                    Box(Modifier.weight(1f).height(CellHeight), contentAlignment = Alignment.Center) {
                        if (day != null) {
                            val isSelected = day == selected
                            val isToday = day == today
                            val future = day > today
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .alpha(if (future) 0.5f else 1f)
                                    .clip(CircleShape)
                                    .then(
                                        when {
                                            isSelected -> Modifier.background(colors.button)
                                            isToday -> Modifier.border(1.5.dp, colors.primary, CircleShape)
                                            else -> Modifier
                                        },
                                    )
                                    .ink(colors.primary, enabled = !future) { onPick(day) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "${day.dayOfMonth}",
                                    color = when {
                                        isSelected -> colors.onButton
                                        isToday -> colors.primary
                                        else -> colors.onSurface
                                    },
                                    fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> Grid(items: List<T>, columns: Int, height: androidx.compose.ui.unit.Dp, cell: @Composable (T) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { Box(Modifier.weight(1f).height(height), propagateMinConstraints = true) { cell(it) } }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Tile(label: String, active: Boolean, faded: Boolean, onClick: () -> Unit) {
    val colors = Diez.colors
    Box(
        Modifier
            .alpha(if (faded) 0.5f else 1f)
            .clip(RoundedCornerShape(12.dp))
            .then(if (active) Modifier.background(colors.button) else Modifier)
            .ink(colors.primary, enabled = !faded, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (active) colors.onButton else colors.onSurface,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        )
    }
}
