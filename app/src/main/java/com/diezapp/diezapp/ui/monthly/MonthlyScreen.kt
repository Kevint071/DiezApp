package com.diezapp.diezapp.ui.monthly

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.VolunteerActivism
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.CalculationRepository
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.Indicators
import com.diezapp.diezapp.domain.formatCurrency
import com.diezapp.diezapp.domain.generalTotals
import com.diezapp.diezapp.domain.parseDateTime
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.calculator.MONTH_NAMES
import com.diezapp.diezapp.ui.kit.BottomBar
import com.diezapp.diezapp.ui.kit.BottomTab
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezButton
import com.diezapp.diezapp.ui.kit.DiezIconButton
import com.diezapp.diezapp.ui.kit.ScrollDivider
import com.diezapp.diezapp.ui.kit.ScrollPage
import com.diezapp.diezapp.ui.kit.ink
import com.diezapp.diezapp.ui.nav.Routes
import java.time.YearMonth
import java.util.Locale

private enum class Indicator(
    val label: String,
    val short: String,
    val value: (Indicators) -> Double,
) {
    AMOUNT("Cantidad neta", "Monto", Indicators::amount),
    SUPPORT("Sostenimiento", "Sost.", Indicators::sostenimiento),
    ENVIO("21%", "21%", Indicators::envio21),
    FUND("Fondo local", "Fondo local", Indicators::fondoLocal),
}

private val IndicatorTabs = listOf(
    BottomTab("Cantidad neta", Icons.Outlined.AccountBalanceWallet, Icons.Filled.AccountBalanceWallet),
    BottomTab("Sostenimiento", Icons.Outlined.VolunteerActivism, Icons.Filled.VolunteerActivism),
    BottomTab("21%", Icons.Outlined.Percent, Icons.Filled.Percent),
    BottomTab("Fondo local", Icons.Outlined.Savings, Icons.Filled.Savings),
)

/** «Detalle Balances» (`build_monthly_summary_view`). La selección se recuerda. */
@Composable
fun MonthlyScreen() {
    val app = LocalApp.current
    val colors = Diez.colors
    val balances = remember { mutableMapOf<YearMonth, Indicators>() }
    fun totalsOf(month: YearMonth) = balances.getOrPut(month) { app.container.calculations.balance(month).totals }
    var year by remember { mutableIntStateOf(app.monthlyYear) }
    var general by remember { mutableStateOf(app.monthlyGeneral) }
    var one by remember { mutableStateOf(app.monthlySelected) }
    var many by remember { mutableStateOf(app.monthlyMany) }
    val months = if (general) many.sorted() else listOfNotNull(one)

    fun shiftYear(step: Int) {
        year += step
        app.monthlyYear = year
        if (!general) {
            one = null
            app.monthlySelected = null
        }
    }

    AppScreen(Routes.MONTHLY) {
        ScrollPage(top = 8.dp, modifier = Modifier.padding(bottom = 24.dp)) {
            Column(
                Modifier.padding(horizontal = 24.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ModeSelector(general) {
                    general = it
                    app.monthlyGeneral = it
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DiezIconButton(Icons.Rounded.ChevronLeft, "Año anterior", { shiftYear(-1) }, iconSize = 20.dp)
                    Text("$year", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    DiezIconButton(Icons.Rounded.ChevronRight, "Año siguiente", { shiftYear(1) }, iconSize = 20.dp)
                }
                Text(
                    when {
                        !general -> if (one == null) "Selecciona un mes" else ""
                        many.isEmpty() -> "Selecciona uno o más meses"
                        many.size == 1 -> "1 mes seleccionado"
                        else -> "${many.size} meses seleccionados"
                    },
                    color = colors.onSurfaceVariant,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
                MonthGrid(selected = { YearMonth.of(year, it) in months }) { number ->
                    val month = YearMonth.of(year, number)
                    if (general) {
                        many = if (month in many) many - month else many + month
                        app.monthlyMany = many
                    } else {
                        one = month
                        app.monthlySelected = month
                    }
                }
                if (months.isNotEmpty()) {
                    val totals = if (general) generalTotals(months.map(::totalsOf)) else totalsOf(months.first())
                    SummaryCard(totals, general) {
                        app.monthlyMonths = months
                        app.go(Routes.MONTHLY_BREAKDOWN)
                    }
                }
            }
        }
    }
}

/** `ft.SegmentedButton`: 40 de alto dentro de 48. */
@Composable
private fun ModeSelector(general: Boolean, onChange: (Boolean) -> Unit) {
    val colors = Diez.colors
    Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.height(40.dp).width(IntrinsicSize.Max).clip(CircleShape).border(1.dp, colors.outline, CircleShape),
        ) {
            listOf("Balance mensual" to false, "Balance general" to true).forEachIndexed { index, (label, value) ->
                if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(colors.outline))
                val selected = general == value
                Box(
                    Modifier
                        .fillMaxHeight()
                        .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .selectable(selected, role = Role.RadioButton) { onChange(value) }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        color = if (selected) colors.navigationSelectedIcon else colors.onSurface,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/** Rejilla de 360 con 4 columnas y celdas de proporción 1,8. */
@Composable
private fun MonthGrid(selected: (Int) -> Boolean, onTap: (Int) -> Unit) {
    val colors = Diez.colors
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.widthIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        (1..12).chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { number ->
                    val active = selected(number)
                    Box(
                        Modifier
                            .weight(1f)
                            .height(45.8.dp)
                            .clip(shape)
                            .background(if (active) colors.primary.copy(alpha = 0.15f) else colors.cardBg)
                            .then(if (active) Modifier.border(1.5.dp, colors.primary, shape) else Modifier)
                            .ink(colors.primary) { onTap(number) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            MONTH_NAMES[number - 1].take(3),
                            color = if (active) colors.primary else colors.onSurface,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(totals: Indicators, general: Boolean, onDetail: () -> Unit) {
    val colors = Diez.colors

    @Composable
    fun rows(indicators: List<Indicator>) = indicators.forEach {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(it.label, color = colors.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(formatCurrency(it.value(totals)), fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }

    @Composable
    fun heading(text: String) = Text(text, color = colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)

    Column(Modifier.widthIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (general) {
            heading("Promedio")
            rows(Indicator.entries.take(3))
            Spacer(Modifier.height(4.dp))
            heading("Suma total")
            rows(Indicator.entries.drop(3))
        } else {
            rows(Indicator.entries)
        }
        Spacer(Modifier.height(4.dp))
        val shape = CircleShape
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            DiezButton(
                onDetail,
                Color.Transparent,
                colors.primary,
                Modifier.clip(shape).border(1.dp, colors.primary, shape),
                horizontal = 28.dp,
            ) { Text("Detalles", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

/** Un mes del desglose: sus filas se leen al llegar a él, y su acumulado se suma una vez por indicador. */
private class MonthDetail(calculations: CalculationRepository, month: YearMonth) {
    val balance = calculations.balance(month)
    val rows by lazy { calculations.balanceRows(month) }
    private val accumulated = mutableMapOf<Indicator, List<Double>>()

    fun accumulated(indicator: Indicator) = accumulated.getOrPut(indicator) {
        var running = 0.0
        rows.map { calculation ->
            running += indicator.of(calculation)
            running
        }
    }
}

private fun Indicator.of(calculation: Calculation) = value(
    Indicators(calculation.amount, calculation.sostenimiento, calculation.envio21, calculation.fondoLocal),
)

/** El desglose por mes, con su propia barra de indicadores (`build_breakdown_view`). */
@Composable
fun MonthlyBreakdownScreen() {
    val app = LocalApp.current
    val colors = Diez.colors
    val months = remember { app.monthlyMonths.sorted().map { MonthDetail(app.container.calculations, it) } }
    val scroll = rememberLazyListState()
    var selected by remember { mutableIntStateOf(app.monthlyIndicator) }
    val indicator = Indicator.entries[selected]

    AppScreen(
        Routes.MONTHLY_BREAKDOWN,
        title = "Desglose de ${indicator.label}",
        bottomBar = {
            BottomBar(selected, previous = remember { app.monthlyIndicator }, tabs = IndicatorTabs) {
                selected = it
                app.monthlyIndicator = it
            }
        },
    ) {
        Column(Modifier.padding(top = 8.dp)) {
            ScrollDivider(scroll)
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                state = scroll,
                contentPadding = PaddingValues(horizontal = 24.dp),
            ) {
                if (months.isEmpty()) {
                    item {
                        Text(
                            "Sin meses seleccionados",
                            Modifier.fillMaxWidth().padding(top = 40.dp),
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                months.forEach { detail ->
                    val month = detail.balance.month
                    val count = detail.balance.count
                    item {
                        Column {
                            Text(
                                "${MONTH_NAMES[month.monthValue - 1]} ${month.year}",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(8.dp))
                            if (count == 0) {
                                Text(
                                    "Sin cálculos en este mes",
                                    Modifier.fillMaxWidth().padding(vertical = 20.dp),
                                    color = colors.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            } else {
                                TableHeader(indicator)
                            }
                        }
                    }
                    items(count) { index ->
                        // Null solo si la base cambió por debajo, como al terminar una importación.
                        val calculation = detail.rows.getOrNull(index) ?: return@items
                        BreakdownRow(indicator, calculation, detail.accumulated(indicator)[index])
                    }
                    if (count > 0) {
                        item {
                            Column {
                                Spacer(Modifier.height(8.dp))
                                Line(colors.divider)
                                TotalRow("Total", indicator.value(detail.balance.totals), vertical = 12)
                                Line(colors.divider)
                                Spacer(Modifier.height(20.dp))
                            }
                        }
                    }
                }
                if (months.size > 1) {
                    item {
                        val fund = indicator == Indicator.FUND
                        Column {
                            Spacer(Modifier.height(8.dp))
                            Box(Modifier.fillMaxWidth().height(2.dp).background(colors.primary))
                            TotalRow(
                                if (fund) "Suma total" else "Promedio",
                                indicator.value(generalTotals(months.map { it.balance.totals })),
                                vertical = 14,
                            )
                            Line(colors.divider)
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BreakdownRow(indicator: Indicator, calculation: Calculation, accumulated: Double) {
    val colors = Diez.colors
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cell(shortDay(calculation.createdAt))
                if (indicator == Indicator.FUND) Cell("${calculation.fundPercentage}%")
                Text(formatCurrency(indicator.of(calculation)), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            Text(
                formatCurrency(accumulated),
                color = colors.primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Line(colors.divider)
    }
}

/** `dd/MM` con la zona original de la fecha, como el resumen. */
private fun shortDay(value: String): String = parseDateTime(value)?.let {
    String.format(Locale.US, "%02d/%02d", it.dayOfMonth, it.monthValue)
} ?: "—"

@Composable
private fun Line(color: Color) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(color))
}

@Composable
private fun Cell(text: String) {
    Text(text, color = Diez.colors.onSurfaceVariant, fontSize = 12.sp, maxLines = 1)
}

@Composable
private fun TableHeader(indicator: Indicator) {
    @Composable
    fun label(text: String) = Text(
        text,
        color = Diez.colors.onSurfaceVariant,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
    )
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            label("Fecha")
            if (indicator == Indicator.FUND) label("%")
            label(if (indicator == Indicator.FUND) "Cantidad" else indicator.short)
        }
        label("Acumulado")
    }
}

@Composable
private fun TotalRow(label: String, value: Double, vertical: Int) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = vertical.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Diez.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(formatCurrency(value), fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}
