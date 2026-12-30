package com.diezapp.diezapp.ui.notes

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import com.diezapp.diezapp.R
import com.diezapp.diezapp.domain.Ledger
import com.diezapp.diezapp.domain.LedgerRow
import com.diezapp.diezapp.domain.formatCents
import com.diezapp.diezapp.domain.parseCents
import com.diezapp.diezapp.domain.totalCents
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** La tabla tal como se ve en la nota (`_LedgerTable` de `ledger.dart`), medida para un ancho. */
internal class TablePicture(
    private val context: Context,
    ledger: Ledger,
    val width: Int,
    private val colors: NoteColors,
    private val base: Paint,
) {
    private val density = context.resources.displayMetrics.density
    private fun dp(value: Float) = value * density

    private class Row(val height: Float, val background: Int?, val draw: Canvas.(top: Float) -> Unit)

    /** Un texto que salta de línea dentro de su celda, con interlineado 1,3. */
    private inner class Words(value: String, paint: TextPaint, room: Float, alignment: Layout.Alignment) {
        private val line = paint.textSize * 1.3f
        private val extra = max(0f, line - paint.fontSpacing)
        private val layout = StaticLayout.Builder
            .obtain(value, 0, value.length, paint, room.toInt().coerceAtLeast(1))
            .setAlignment(alignment)
            .setIncludePad(false)
            .setLineSpacing(extra, 1f)
            .build()
        val height = layout.lineCount * line

        fun draw(canvas: Canvas, x: Float, top: Float) {
            canvas.save()
            canvas.translate(x, top + extra / 2)
            layout.draw(canvas)
            canvas.restore()
        }
    }

    private fun paint(size: Float, color: Int, weight: Int = 400) = TextPaint(base).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size, context.resources.displayMetrics)
        this.color = color
        typeface = if (android.os.Build.VERSION.SDK_INT >= 28) {
            Typeface.create(Typeface.DEFAULT, weight, false)
        } else {
            Typeface.create(Typeface.DEFAULT, if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
        }
        isAntiAlias = true
    }

    private val text = paint(15f, colors.text)
    private val muted = paint(15f, colors.muted)
    private val strong = paint(15f, colors.text, 700)
    private val label = paint(13f, colors.muted, 600)

    private val split = (width - dp(1f)) * 3 / 5

    private fun pair(left: String, right: String, leftPaint: TextPaint, rightPaint: TextPaint, fill: Int? = null): Row {
        val first = Words(left, leftPaint, split - dp(24f), Layout.Alignment.ALIGN_NORMAL)
        val second = Words(right, rightPaint, width - split - dp(25f), Layout.Alignment.ALIGN_OPPOSITE)
        val height = max(first.height, second.height) + dp(20f)
        return Row(height, fill) { top ->
            first.draw(this, dp(12f), top + dp(10f))
            second.draw(this, split + dp(13f), top + dp(10f))
            drawRect(split, top, split + dp(1f), top + height, Paint().apply { color = colors.divider })
        }
    }

    /** Una celda que cruza las dos columnas: la cabecera y cada fecha intermedia. */
    private fun date(value: String): Row {
        val shown = value.trim()
        val words = if (shown.isEmpty()) muted else strong
        val label = shown.ifEmpty { "dd/mm/aaaa" }
        val beside = dp(26f)
        val room = min(ceil(words.measureText(label)), width - dp(24f) - beside)
        val content = Words(label, words, room, Layout.Alignment.ALIGN_NORMAL)
        val height = max(content.height, dp(18f)) + dp(20f)
        val icon = context.getDrawable(R.drawable.event)!!.mutate().apply { setTint(colors.accent) }
        return Row(height, colors.accentContainer) { top ->
            val x = (width - beside - room) / 2
            val middle = top + height / 2
            icon.setBounds(x.toInt(), (middle - dp(9f)).toInt(), (x + dp(18f)).toInt(), (middle + dp(9f)).toInt())
            icon.draw(this)
            content.draw(this, x + beside, middle - content.height / 2)
        }
    }

    private val rows: List<Row> = buildList {
        add(date(ledger.date))
        add(pair("Descripción", "Valor", label, label))
        for (row in ledger.rows) {
            when (row) {
                is LedgerRow.Date -> add(date(row.date))
                is LedgerRow.Entry -> {
                    val wrong = row.value.isNotBlank() && parseCents(row.value) == null
                    val value = if (wrong) paint(15f, colors.error) else text
                    add(pair(row.description, row.value, text, value))
                }
            }
        }
        if (ledger.rows.isEmpty()) add(pair("Toca para agregar filas", "", muted, text))
        val faded = (colors.accentContainer and 0x00FFFFFF) or (115 shl 24)
        add(pair("Total", formatCents(ledger.totalCents), strong, strong, faded))
    }

    private val rule = dp(1f)
    val headerHeight = rows.first().height
    val height = rows.sumOf { it.height.toDouble() }.toFloat() + rule * (rows.size - 1)

    /** Dibuja con la esquina de arriba a la izquierda en el origen. */
    fun draw(canvas: Canvas) {
        val box = RectF(0f, 0f, width.toFloat(), height)
        val line = Paint().apply { color = colors.divider }
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(box, dp(12f), dp(12f), Path.Direction.CW) })
        var top = 0f
        rows.forEachIndexed { index, row ->
            if (index > 0) {
                canvas.drawRect(0f, top, box.right, top + rule, line)
                top += rule
            }
            row.background?.let {
                canvas.drawRect(0f, top, box.right, top + row.height, Paint().apply { color = it })
            }
            row.draw(canvas, top)
            top += row.height
        }
        canvas.restore()
        line.style = Paint.Style.STROKE
        line.strokeWidth = rule
        line.isAntiAlias = true
        box.inset(rule / 2, rule / 2)
        canvas.drawRoundRect(box, dp(12f), dp(12f), line)
        // El asa: seis puntos en la esquina de la cabecera.
        val dot = Paint().apply {
            color = (colors.accent and 0x00FFFFFF) or (217 shl 24)
            isAntiAlias = true
        }
        for (column in listOf(19f, 25f)) {
            for (offset in listOf(-6f, 0f, 6f)) {
                canvas.drawCircle(dp(column), headerHeight / 2 + dp(offset), dp(1.8f), dot)
            }
        }
    }
}
