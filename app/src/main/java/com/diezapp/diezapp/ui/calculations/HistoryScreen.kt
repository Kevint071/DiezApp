package com.diezapp.diezapp.ui.calculations

import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.diezapp.diezapp.ui.kit.Pager
import com.diezapp.diezapp.ui.kit.ScrollDivider
import com.diezapp.diezapp.ui.kit.ink
import com.diezapp.diezapp.ui.kit.pageCount
import com.diezapp.diezapp.ui.nav.Routes
import com.diezapp.diezapp.ui.shareFile
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PAGE_SIZE = 20
private val Tile = 44.dp
private val RowPad = 4.dp

private val WEEKDAYS_CAPS = listOf("LUN", "MAR", "MIÉ", "JUE", "VIE", "SÁB", "DOM")

/** Un cálculo con su fecha en hora local, que es la que agrupa el historial. */
private class Entry(val calculation: Calculation) {
    val moment: OffsetDateTime? = parseDateTime(calculation.createdAt)?.inLocalZone()
    val day: LocalDate? = moment?.toLocalDate()
    val month: YearMonth? = day?.let(YearMonth::from)
}

@Composable
fun HistoryScreen() {
    AppScreen(Routes.SAVED) { CalculationList(Routes.SAVED, Routes.SAVED_DETAIL, range = null) }
}

/** La misma lista, con lo que va a entrar en el PDF. */
@Composable
fun PdfPreviewScreen() {
    val app = LocalApp.current
    AppScreen(Routes.PDF_PREVIEW) {
        CalculationList(Routes.PDF_PREVIEW, Routes.PDF_PREVIEW_DETAIL, app.exportRange)
    }
}

/** `build_saved_calculations_view`. */
@Composable
private fun CalculationList(route: String, detail: String, range: Pair<LocalDate, LocalDate>?) {
    val app = LocalApp.current
    val entries = remember {
        app.container.calculations.list().map(::Entry).filter { entry ->
            range == null || (entry.day != null && entry.day >= range.first && entry.day <= range.second)
        }
    }
    if (entries.isEmpty()) {
        EmptyHistory(filtered = range != null)
        return
    }
    // Las cabeceras muestran el mes entero aunque se parta en dos páginas.
    val totals = remember {
        entries.groupBy { it.month }.mapValues { (_, items) ->
            items.size to items.sumOf { it.calculation.amount }
        }
    }
    val preview = route == Routes.PDF_PREVIEW
    val pages = pageCount(entries.size, PAGE_SIZE)
    var page by remember {
        mutableIntStateOf((if (preview) app.previewPage else app.savedPage).coerceIn(0, pages - 1))
    }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val start = page * PAGE_SIZE
    val window = entries.subList(start, minOf(start + PAGE_SIZE, entries.size))

    Column(Modifier.padding(top = 4.dp)) {
        ScrollDivider(scroll)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
                consecutive(window) { it.month }.forEachIndexed { index, group ->
                    MonthSection(group, totals.getValue(group.first().month), first = index == 0) {
                        app.calculationId = it
                        app.go(detail)
                    }
                }
            }
        }
        Pager(page, pages, start, window.size, entries.size) { delta ->
            page = (page + delta).coerceIn(0, pages - 1)
            if (preview) app.previewPage = page else app.savedPage = page
            // Una página nueva empieza en su primera fila.
            scope.launch { scroll.animateScrollTo(0, tween(260)) }
        }
        if (preview) ExportButton(entries.map { it.calculation })
    }
}

@Composable
private fun ExportButton(calculations: List<Calculation>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = Diez.colors
    Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)) {
        DiezButton(
            onClick = {
                scope.launch {
                    val file = withContext(Dispatchers.IO) { writeCalculationsPdf(context.cacheDir, calculations) }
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

private fun <T, K> consecutive(items: List<T>, key: (T) -> K): List<List<T>> {
    val groups = mutableListOf<MutableList<T>>()
    for (item in items) {
        val last = groups.lastOrNull()
        if (last != null && key(last.first()) == key(item)) last.add(item) else groups.add(mutableListOf(item))
    }
    return groups
}

@Composable
private fun MonthSection(entries: List<Entry>, total: Pair<Int, Double>, first: Boolean, onOpen: (String) -> Unit) {
    val colors = Diez.colors
    val (count, sum) = total
    val month = entries.first().month
    Column {
        Row(
            Modifier.fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = if (first) 8.dp else 24.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    month?.let { "${MONTH_NAMES[it.monthValue - 1]} ${it.year}" } ?: "Sin fecha",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "$count ${if (count == 1) "cálculo" else "cálculos"}",
                    color = colors.onSurfaceVariant,
                    fontSize = 12.sp,
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = Alignment.End,
            ) {
                Text("Total", color = colors.onSurfaceVariant, fontSize = 12.sp)
                Text(formatCurrency(sum), color = colors.button, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
        consecutive(entries) { it.day }.forEachIndexed { dayIndex, items ->
            items.forEachIndexed { index, entry ->
                // Un día nuevo cruza de lado a lado; las filas del mismo día se sangran.
                if (dayIndex > 0 || index > 0) {
                    Box(
                        Modifier.padding(start = if (index == 0) RowPad else RowPad + Tile + 14.dp, end = RowPad)
                            .fillMaxWidth().height(1.dp).background(colors.outline),
                    )
                }
                CalculationRow(entry, showDate = index == 0) { onOpen(entry.calculation.id) }
            }
        }
    }
}

@Composable
private fun CalculationRow(entry: Entry, showDate: Boolean, onClick: () -> Unit) {
    val colors = Diez.colors
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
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
