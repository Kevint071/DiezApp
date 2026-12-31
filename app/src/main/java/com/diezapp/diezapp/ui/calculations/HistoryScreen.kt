package com.diezapp.diezapp.ui.calculations

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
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
import com.diezapp.diezapp.ui.calculator.EaseOutCubic
import com.diezapp.diezapp.ui.calculator.MONTH_NAMES
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezButton
import com.diezapp.diezapp.ui.kit.EmptyState
import com.diezapp.diezapp.ui.kit.MonthHeader
import com.diezapp.diezapp.ui.kit.ScrollDivider
import com.diezapp.diezapp.ui.kit.ToastKind
import com.diezapp.diezapp.ui.kit.artClock
import com.diezapp.diezapp.ui.kit.ink
import com.diezapp.diezapp.ui.nav.Routes
import com.diezapp.diezapp.ui.shareFile
import java.io.IOException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val Tile = 44.dp
/** El mismo margen que la cabecera del mes, para que todo caiga a plomo. */
private val RowPad = 4.dp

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

/**
 * Un mes a medio recoger o abrir. Solo lleva las filas que se ven ([shown]), porque puede tener miles:
 * [hidden] es lo que la cabecera tapa de la primera y [room], el hueco que queda bajo ella.
 */
private class Fold(val rows: MonthRows, val shown: IntRange, val hidden: Int, val room: Int, opening: Boolean) {
    val open = Animatable(if (opening) 0f else 1f)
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
    // Se guarda igual que la posición de la lista, que depende de qué meses estén recogidos.
    var folded by rememberSaveable { mutableStateOf(emptySet<YearMonth?>()) }
    var fold by remember { mutableStateOf<Fold?>(null) }
    val scope = rememberCoroutineScope()
    val shortestRow = with(LocalDensity.current) { Tile.roundToPx() }

    fun toggle(rows: MonthRows) {
        if (fold != null) return
        val month = rows.month
        val header = months.takeWhile { it !== rows }
            .sumOf { 1 + if (it.month.month in folded) 0 else it.month.count }
        val visible = scroll.layoutInfo.visibleItemsInfo
        val top = visible.firstOrNull { it.index == header }?.let { it.offset + it.size } ?: return
        val room = (scroll.layoutInfo.viewportEndOffset - top).coerceAtLeast(0)
        val opening = month.month in folded
        val next = if (opening) {
            Fold(rows, 0 until minOf(month.count, room / shortestRow + 1), hidden = 0, room, opening)
        } else {
            val seen = visible.filter { it.index in header + 1..header + month.count && it.offset + it.size > top }
            val shown = if (seen.isEmpty()) IntRange.EMPTY else seen.first().index - header - 1..seen.last().index - header - 1
            Fold(rows, shown, seen.firstOrNull()?.let { top - it.offset }?.coerceAtLeast(0) ?: 0, room, opening)
        }
        // Con la cabecera fija arriba, la lista se quedaría en una fila que ya no va a existir.
        if (scroll.firstVisibleItemIndex >= header) scroll.requestScrollToItem(header)
        folded = if (opening) folded - month.month else folded + month.month
        fold = next
        scope.launch {
            next.open.animateTo(if (opening) 1f else 0f, tween(320, easing = EaseOutCubic))
            fold = null
        }
    }

    @Composable
    fun MonthRow(rows: MonthRows, index: Int) {
        val entry = rows[index] ?: return
        CalculationRow(
            entry,
            showDate = index == 0 || rows[index - 1]?.day != entry.day,
            first = index == 0,
        ) {
            app.calculationId = entry.calculation.id
            app.go(detail)
        }
    }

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
                stickyHeader {
                    MonthHeader(
                        month.month?.let { "${MONTH_NAMES[it.monthValue - 1]} ${it.year}" } ?: "Sin fecha",
                        month.count,
                        month.total,
                        if (month.month != null && range == null) "Total del mes" else "Total",
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .semantics { stateDescription = if (month.month in folded) "Recogido" else "Abierto" }
                            .ink(Diez.colors.primary) { toggle(rows) },
                    )
                }
                val moving = fold?.takeIf { it.rows === rows }
                if (moving != null) {
                    item {
                        Column(Modifier.folding(moving)) { moving.shown.forEach { MonthRow(rows, it) } }
                    }
                } else if (month.month !in folded) {
                    items(month.count) { MonthRow(rows, it) }
                }
            }
        }
        if (range != null) {
            // Del más antiguo al más nuevo, con un solo mes en memoria cada vez.
            ExportButton(range) {
                months.asReversed().asSequence()
                    .flatMap { app.container.calculations.ofMonth(it.month).asReversed() }
            }
        }
    }
}

/** Las filas se meten bajo la cabecera, y lo que venga detrás sube con ellas. */
private fun Modifier.folding(fold: Fold) = clipToBounds().layout { measurable, constraints ->
    val content = measurable.measure(constraints)
    val full = (content.height - fold.hidden).coerceIn(0, fold.room)
    val height = (full * fold.open.value).roundToInt()
    layout(content.width, height) { content.place(0, height - full - fold.hidden) }
}

@Composable
private fun ExportButton(range: Pair<LocalDate, LocalDate>, calculations: () -> Sequence<Calculation>) {
    val app = LocalApp.current
    val context = LocalContext.current
    var exporting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val colors = Diez.colors
    Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)) {
        DiezButton(
            onClick = {
                exporting = true
                scope.launch {
                    try {
                        val file = withContext(Dispatchers.IO) {
                            // Al salir de la pantalla deja de escribir.
                            writeCalculationsPdf(context.cacheDir, calculations().onEach { ensureActive() }, range)
                        }
                        shareFile(context, file, "application/pdf", "Exportar cálculos")
                    } catch (_: IOException) {
                        app.showToast("No se pudo crear el PDF", ToastKind.Error)
                    } finally {
                        exporting = false
                    }
                }
            },
            enabled = !exporting,
            container = colors.button,
            content = colors.onButton,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            radius = 14.dp,
        ) {
            if (exporting) {
                CircularProgressIndicator(Modifier.size(18.dp), color = colors.onButton, strokeWidth = 2.dp)
            } else {
                Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, Modifier.size(18.dp))
            }
            Text(
                if (exporting) "Generando PDF…" else "Exportar PDF",
                color = colors.onButton,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Va directa sobre la página: solo una línea fina separa un día del anterior. */
@Composable
private fun CalculationRow(entry: Entry, showDate: Boolean, first: Boolean, onClick: () -> Unit) {
    val colors = Diez.colors
    val newDay = showDate && !first
    Row(
        Modifier.fillMaxWidth()
            .drawBehind {
                if (!newDay) return@drawBehind
                drawRect(
                    colors.headerDivider,
                    Offset(RowPad.toPx(), 6.dp.toPx()),
                    Size(size.width - (RowPad * 2).toPx(), 1.dp.toPx()),
                )
            }
            .padding(top = if (newDay) 13.dp else 0.dp)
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
                "${entry.moment?.let(::clock) ?: "--:--"}  Fondo ${entry.calculation.fundPercentage}%",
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
    if (!filtered) {
        EmptyState(
            "No hay cálculos guardados",
            "Los cálculos que guardes en la calculadora aparecerán aquí, agrupados por mes.",
        ) { HistoryArt(artClock(7000), Modifier.size(200.dp)) }
        return
    }
    val colors = Diez.colors
    EmptyState("No hay cálculos en el rango seleccionado", "Prueba con otras fechas en el calendario.") {
        Box(
            Modifier.size(80.dp).border(1.dp, colors.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.EventBusy,
                contentDescription = null,
                Modifier.size(34.dp),
                tint = colors.onSurfaceVariant,
            )
        }
    }
}
