package com.diezapp.diezapp.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.domain.Distribution
import com.diezapp.diezapp.domain.formatCurrency
import kotlin.math.round

private val TreeRowHeight = 48.dp

/**
 * El bloque del desglose: barra proporcional y árbol Envío / Restante. Quien anime la barra pasa
 * [barModifier].
 */
@Composable
fun DistributionBreakdown(distribution: Distribution, fundPercentage: Int, barModifier: Modifier = Modifier) {
    val colors = Diez.colors
    val amount = if (distribution.amount == 0.0) 1.0 else distribution.amount
    // Partes sobre 1000 y redondeo al par, como `round` de Python.
    fun share(value: Double) = maxOf(1.0, round(value / amount * 1000)).toFloat()

    Column {
        Row(
            barModifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(colors.outline),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            listOf(
                distribution.envio21 to colors.chartEnvio,
                distribution.fondoLocal to colors.chartFondo,
                distribution.sostenimiento to colors.primary,
            ).forEach { (value, color) ->
                Box(Modifier.weight(share(value)).fillMaxHeight().background(color))
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Spacer(Modifier.weight(share(distribution.envio21)))
            Column(
                Modifier.weight(share(distribution.restante)),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Bracket(colors.outline)
                Text(
                    "Restante 79%",
                    color = colors.onSurfaceVariant,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        BreakdownRow({ Dot(colors.chartEnvio) }, "Envío", "21%", colors.chartEnvio, distribution.envio21)
        Box(Modifier.padding(vertical = 16.dp).fillMaxWidth().height(1.dp).background(colors.outline))
        // Aro hueco: es un subtotal, no un segmento.
        BreakdownRow(
            { Box(Modifier.size(12.dp).border(2.dp, colors.onSurfaceVariant, CircleShape)) },
            "Restante",
            "79%",
            colors.onSurfaceVariant,
            distribution.restante,
            caption = "Se reparte en",
        )
        Spacer(Modifier.height(6.dp))
        Child("Fondo local", fundPercentage, distribution.fondoLocal, colors.chartFondo)
        Child("Sostenimiento", 100 - fundPercentage, distribution.sostenimiento, colors.primary, last = true)
    }
}

/** La llave bajo fondo local y sostenimiento: tres lados de 1,5 con las esquinas de abajo en 4. */
@Composable
private fun Bracket(color: Color) {
    Box(
        Modifier.fillMaxWidth().height(6.dp).drawWithCache {
            val stroke = 1.5.dp.toPx()
            val inset = stroke / 2
            val radius = 4.dp.toPx()
            val right = size.width - inset
            val bottom = size.height - inset
            val path = Path().apply {
                moveTo(inset, 0f)
                lineTo(inset, bottom - radius)
                quadraticTo(inset, bottom, inset + radius, bottom)
                lineTo(right - radius, bottom)
                quadraticTo(right, bottom, right, bottom - radius)
                lineTo(right, 0f)
            }
            onDrawBehind { drawPath(path, color, style = Stroke(stroke)) }
        },
    )
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.size(10.dp).background(color, CircleShape))
}

@Composable
private fun BreakdownRow(
    leading: @Composable () -> Unit,
    label: String,
    percentage: String,
    pillColor: Color,
    value: Double,
    modifier: Modifier = Modifier,
    caption: String? = null,
    valueSize: TextUnit = 15.sp,
) {
    val colors = Diez.colors
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(16.dp), contentAlignment = Alignment.Center) { leading() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, fontWeight = FontWeight.SemiBold)
                Text(
                    percentage,
                    Modifier
                        .background(pillColor.copy(alpha = 0.14f), CircleShape)
                        .padding(horizontal = 7.dp, vertical = 1.dp),
                    color = pillColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (caption != null) Text(caption, color = colors.onSurfaceVariant, fontSize = 12.sp)
        }
        Text(formatCurrency(value), fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

/** Fila hija del árbol, con su codo ├ / └ hasta el tronco de «Restante». */
@Composable
private fun Child(label: String, percentage: Int, value: Double, color: Color, last: Boolean = false) {
    val line = Diez.colors.outline
    Row(
        Modifier.height(TreeRowHeight),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(22.dp).height(TreeRowHeight).drawBehind {
                val thick = 1.5.dp.toPx()
                val mid = size.height / 2
                drawRect(line, Offset(7.25.dp.toPx(), 0f), Size(thick, if (last) mid else size.height))
                drawRect(line, Offset(8.dp.toPx(), mid - thick / 2), Size(14.dp.toPx(), thick))
            },
        )
        BreakdownRow({ Dot(color) }, label, "$percentage%", color, value, Modifier.weight(1f))
    }
}
