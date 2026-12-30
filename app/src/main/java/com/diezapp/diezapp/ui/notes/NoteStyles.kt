package com.diezapp.diezapp.ui.notes

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.Spanned
import android.text.TextPaint
import android.text.style.LeadingMarginSpan
import android.text.style.LineHeightSpan
import android.text.style.MetricAffectingSpan
import android.text.style.UpdateLayout
import androidx.core.content.res.ResourcesCompat
import com.diezapp.diezapp.R
import kotlin.math.roundToInt

/** Los nombres que se guardan en las notas y su fuente en la app. */
internal val NOTE_FONTS = mapOf(
    "Nunito" to R.font.nunito,
    "Lora" to R.font.lora,
    "JetBrains Mono" to R.font.jetbrains_mono,
    "Caveat" to R.font.caveat,
)

/** Las numeraciones de Quill: 1, a, i, y vuelta a empezar. */
internal fun listNumber(number: Int, level: Int): String = when (level % 3) {
    1 -> buildString {
        var rest = number
        while (rest > 0) {
            rest--
            append('a' + rest % 26)
            rest /= 26
        }
    }.reversed()
    2 -> buildString {
        var rest = number
        for ((value, letters) in ROMAN) {
            while (rest >= value) {
                append(letters)
                rest -= value
            }
        }
    }
    else -> number.toString()
}

private val ROMAN = listOf(
    1000 to "m", 900 to "cm", 500 to "d", 400 to "cd", 100 to "c", 90 to "xc",
    50 to "l", 40 to "xl", 10 to "x", 9 to "ix", 5 to "v", 4 to "iv", 1 to "i",
)

internal sealed interface Style {
    data object Bold : Style
    data object Italic : Style
    data object Underline : Style
    data object Strike : Style
    data object Link : Style
    data class Size(val px: Int) : Style

    /** Familia de la nota (null: la del sistema) y peso (0: el que ya tenga). */
    data class Face(val family: String?, val weight: Int) : Style

    /** Todo lo de una línea; las medidas, en píxeles. `marker` null: sin viñeta, número ni casilla. */
    data class Line(
        val height: Int,
        val top: Int,
        val bottom: Int,
        val indent: Int,
        val margin: Int,
        val marker: String?,
        val checked: Boolean?,
    ) : Style

    data class Table(val json: String, val width: Int) : Style
}

/** Marca los spans que pone el editor, para no tocar los del teclado. */
internal interface NoteSpan {
    val style: Style
}

internal class FaceSpan(override val style: Style.Face, private val context: Context) :
    MetricAffectingSpan(),
    NoteSpan {
    override fun updateDrawState(paint: TextPaint) = apply(paint)

    override fun updateMeasureState(paint: TextPaint) = apply(paint)

    private fun apply(paint: Paint) {
        val old = paint.typeface ?: Typeface.DEFAULT
        val italic = old.isItalic
        val weight = if (old.isBold) 700 else style.weight
        val family = style.family?.let { NOTE_FONTS[it] }?.let { ResourcesCompat.getFont(context, it) } ?: old
        val wanted = (if (weight >= 600) Typeface.BOLD else 0) or (if (italic) Typeface.ITALIC else 0)
        val face = if (Build.VERSION.SDK_INT >= 28 && weight > 0) {
            Typeface.create(family, weight, italic)
        } else {
            Typeface.create(family, wanted)
        }
        // Lo que la fuente no trae se finge.
        val missing = wanted and face.style.inv()
        if (missing and Typeface.BOLD != 0) paint.isFakeBoldText = true
        if (missing and Typeface.ITALIC != 0) paint.textSkewX = -0.25f
        paint.typeface = face
    }
}

/** El alto, la sangría y la viñeta, el número o la casilla de una línea. */
internal class ParagraphSpan(
    override val style: Style.Line,
    private val colors: NoteColors,
    private val density: Float,
) : LeadingMarginSpan,
    LineHeightSpan,
    UpdateLayout,
    NoteSpan {
    override fun getLeadingMargin(first: Boolean) = style.indent + style.margin

    /** Como Flutter: el alto pedido se reparte en proporción encima y debajo. */
    override fun chooseHeight(
        text: CharSequence,
        start: Int,
        end: Int,
        spanstartv: Int,
        lineHeight: Int,
        fm: Paint.FontMetricsInt,
    ) {
        val natural = fm.descent - fm.ascent
        if (natural <= 0) return
        fm.ascent -= ((style.height - natural) * (-fm.ascent).toFloat() / natural).roundToInt()
        fm.descent = fm.ascent + style.height
        val spanned = text as Spanned
        if (start <= spanned.getSpanStart(this)) fm.ascent -= style.top
        if (end >= spanned.getSpanEnd(this)) fm.descent += style.bottom
        fm.top = fm.ascent
        fm.bottom = fm.descent
    }

    override fun drawLeadingMargin(
        c: Canvas,
        p: Paint,
        x: Int,
        dir: Int,
        top: Int,
        baseline: Int,
        bottom: Int,
        text: CharSequence,
        start: Int,
        end: Int,
        first: Boolean,
        layout: Layout,
    ) {
        val label = style.marker ?: return
        if ((text as Spanned).getSpanStart(this) != start) return
        val paint = Paint(p).apply {
            color = colors.text
            isAntiAlias = true
        }
        val left = x + style.indent.toFloat()
        val checked = style.checked
        if (checked == null) {
            if (label == "•") paint.isFakeBoldText = true
            c.drawText(label, left, baseline.toFloat(), paint)
            return
        }
        val size = 16 * density
        val middle = baseline - paint.textSize * 0.35f
        val box = RectF(left, middle - size / 2, left + size, middle + size / 2)
        paint.style = if (checked) Paint.Style.FILL else Paint.Style.STROKE
        paint.strokeWidth = 2 * density
        paint.color = if (checked) colors.accent else colors.muted
        c.drawRoundRect(box, 3 * density, 3 * density, paint)
        if (!checked) return
        paint.style = Paint.Style.STROKE
        paint.color = android.graphics.Color.WHITE
        val tick = Path().apply {
            moveTo(box.left + size * 0.22f, box.centerY())
            lineTo(box.left + size * 0.42f, box.top + size * 0.7f)
            lineTo(box.left + size * 0.78f, box.top + size * 0.3f)
        }
        c.drawPath(tick, paint)
    }
}
