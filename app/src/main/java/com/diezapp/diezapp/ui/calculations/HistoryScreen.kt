package com.diezapp.diezapp.ui.calculations

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.CalculationMonth
import com.diezapp.diezapp.data.CalculationRepository
import com.diezapp.diezapp.data.writeCalculationsPdf
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.clock
import com.diezapp.diezapp.domain.formatCurrency
import com.diezapp.diezapp.domain.inLocalZone
import com.diezapp.diezapp.domain.parseDateTime
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.calculator.MONTH_NAMES
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezButton
import com.diezapp.diezapp.ui.kit.ScrollDivider
import com.diezapp.diezapp.ui.kit.ink
import com.diezapp.diezapp.ui.nav.Routes
import com.diezapp.diezapp.ui.shareFile
import java.time.LocalDate
import java.time.OffsetDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Tile = 44.dp
private val RowPad = 12.dp
private val CardRadius = 16.dp

private val WEEKDAYS_CAPS = listOf("LUN", "MAR", "MIÉ", "JUE", "VIE", "SÁB", "DOM")

private const val PAGE_SIZE = 50

/** Un cálculo con su fecha en hora local, que es la que agrupa el historial. */
private class Entry(val calculation: Calculation) {
    val moment: OffsetDateTime? = parseDateTime(calculation.createdAt)?.inLocalZone()
    val day: LocalDate? = moment?.toLocalDate()
}

/** Las filas de un mes: se leen de la base por páginas, según se van viendo. */
private class MonthRows(private val calculations: CalculationRepository, val month: CalculationMonth) {
    private val pages = mutableMapOf<Int, List<Entry>>()

    /** Null solo si la base cambió por debajo, como al terminar una importación. */
    operator fun get(index: Int): Entry? = pages.getOrPut(index / PAGE_SIZE) {
        calculations.ofMonth(month, index / PAGE_SIZE * PAGE_SIZE, PAGE_SIZE).map(::Entry)
    }.getOrNull(index % PAGE_SIZE)
}

@Composable
fun HistoryScreen() {
    AppScreen(Routes.SAVED) { CalculationList(Routes.SAVED_DETAIL, range = null) }
}

/** La misma lista, con lo que va a entrar en el PDF. */
@Composable
fun PdfPreviewScreen() {
    val app = LocalApp.current
    AppScreen(Routes.PDF_PREVIEW) {
        CalculationList(Routes.PDF_PREVIEW_DETAIL, app.exportRange)
    }
}

/** `build_saved_calculations_view`. */
@Composable
private fun CalculationList(detail: String, range: Pair<LocalDate, LocalDate>?) {
    val app = LocalApp.current
    val months = remember {
        val calculations = app.container.calculations
        calculations.months(range).map { MonthRows(calculations, it) }
    }
    if (months.isEmpty()) {
        EmptyHistory(filtered = range != null)
        return
    }
    val scroll = rememberLazyListState()

    Column(Modifier.padding(top = 4.dp)) {
        ScrollDivider(scroll)
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = scroll,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
        ) {
            months.forEach { rows ->
                val month = rows.month
                // Con un rango, el mes puede estar recortado: su suma no es la del mes.
                stickyHeader { MonthHeader(month, wholeMonth = month.month != null && range == null) }
                items(month.count) { index ->
                    val entry = rows[index] ?: return@items
                    CalculationRow(
                        entry,
                        showDate = index == 0 || rows[index - 1]?.day != entry.day,
                        first = index == 0,
                        last = index == month.count - 1,
                    ) {
                        app.calculationId = entry.calculation.id
                        app.go(detail)
                    }
                }
            }
        }
        if (range != null) {
            ExportButton { months.flatMap { app.container.calculations.ofMonth(it.month) } }
        }
    }
}

@Composable
private fun ExportButton(calculations: () -> List<Calculation>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = Diez.colors
    Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)) {
        DiezButton(
            onClick = {
                scope.launch {
                    val file = withContext(Dispatchers.IO) { writeCalculationsPdf(context.cacheDir, calculations()) }
                    shareFile(context, file, "application/pdf", "Exportar cálculos")
                }
            },
            container = colors.button,
            content = colors.onButton,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            radius = 14.dp,
        ) {
            Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, Modifier.size(18.dp))
            Text("Exportar PDF", color = colors.onButton, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Se queda fija mientras pasan sus filas: por eso lleva el fondo de la página. */
@Composable
private fun MonthHeader(group: CalculationMonth, wholeMonth: Boolean) {
    val colors = Diez.colors
    Row(
        Modifier.fillMaxWidth()
            .background(colors.background)
            .padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                group.month?.let { "${MONTH_NAMES[it.monthValue - 1]} ${it.year}" } ?: "Sin fecha",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "${group.count} ${if (group.count == 1) "cálculo" else "cálculos"}",
                color = colors.onSurfaceVariant,
                fontSize = 12.sp,
            )
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(formatCurrency(group.total), color = colors.button, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(
                if (wholeMonth) "Total del mes" else "Total",
                color = colors.onSurfaceVariant,
                fontSize = 12.sp,
            )
        }
    }
}

/** Cada fila pinta su trozo de la tarjeta del mes: [first] y [last] redondean sus esquinas. */
@Composable
private fun CalculationRow(entry: Entry, showDate: Boolean, first: Boolean, last: Boolean, onClick: () -> Unit) {
    val colors = Diez.colors
    val top = if (first) CardRadius else 0.dp
    val bottom = if (last) CardRadius else 0.dp
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(top, top, bottom, bottom))
            // Relleno y no `cardBg`: en claro este es blanco como la página.
            .background(colors.divider)
            .drawBehind {
                if (first) return@drawBehind
                // Un día nuevo cruza de lado a lado; las filas del mismo día se sangran.
                val start = if (showDate) RowPad else RowPad + Tile + 14.dp
                drawRect(
                    colors.outline,
                    Offset(start.toPx(), 0f),
                    Size(size.width - (start + RowPad).toPx(), 1.dp.toPx()),
                )
            }
            .ink(colors.primary, onClick = onClick)
            .padding(horizontal = RowPad, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showDate) DateTile(entry.day) else Spacer(Modifier.width(Tile))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                formatCurrency(entry.calculation.amount),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
            )
            Text(
                "${entry.moment?.let(::clock) ?: "--:--"}  ·  Fondo ${entry.calculation.fundPercentage}%",
                color = colors.onSurfaceVariant,
                fontSize = 12.sp,
            )
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            Modifier.size(20.dp),
            tint = colors.onSurfaceVariant,
        )
    }
}

/** Hoy va teñido, para encontrar «ahora» de un vistazo. */
@Composable
private fun DateTile(day: LocalDate?) {
    val colors = Diez.colors
    val today = LocalDate.now()
    val isToday = day == today
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .size(Tile)
            .then(
                if (isToday) Modifier.background(colors.heroBg, shape)
                else Modifier.border(1.dp, colors.outline, shape),
            ),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            day?.dayOfMonth?.toString() ?: "?",
            color = if (isToday) colors.heroFg else colors.onSurface,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            when (day) {
                null -> "—"
                today -> "HOY"
                today.minusDays(1) -> "AYER"
                else -> WEEKDAYS_CAPS[day.dayOfWeek.value - 1]
            },
            color = if (isToday) colors.heroFg else colors.onSurfaceVariant,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
        )
    }
}

@Composable
private fun EmptyHistory(filtered: Boolean) {
    val colors = Diez.colors
    Column(
        Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 72.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(80.dp).border(1.dp, colors.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (filtered) Icons.Outlined.EventBusy else Icons.Outlined.Calculate,
                contentDescription = null,
                Modifier.size(34.dp),
                tint = colors.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            if (filtered) "No hay cálculos en el rango seleccionado" else "No hay cálculos guardados",
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            if (filtered) "Prueba con otras fechas en el calendario."
            else "Los cálculos que guardes en la calculadora aparecerán aquí, agrupados por mes.",
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
