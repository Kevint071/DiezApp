package com.diezapp.diezapp.ui.notes

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.Spanned
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.AbsoluteSizeSpan
import android.text.style.CharacterStyle
import android.text.style.ReplacementSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.text.style.UpdateAppearance
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.core.view.ViewCompat
import com.diezapp.diezapp.domain.Delta
import com.diezapp.diezapp.domain.LEDGER
import com.diezapp.diezapp.domain.NoteEditor
import com.diezapp.diezapp.domain.Op
import com.diezapp.diezapp.domain.parseLedger
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs
import kotlin.math.roundToInt

/** Los colores que `notes_page.py` pasa al editor, en ARGB. */
data class NoteColors(
    val text: Int,
    val muted: Int,
    val accent: Int,
    val accentContainer: Int,
    val divider: Int,
    val bar: Int,
    val error: Int,
)

/** Lo que pinta la barra de formato. */
data class BarState(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val header: Int? = null,
    val font: String? = null,
    val list: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
)

private data class Mark(val start: Int, val end: Int, val style: Style)

private class BoldSpan(override val style: Style) : StyleSpan(Typeface.BOLD), NoteSpan
private class ItalicSpan(override val style: Style) : StyleSpan(Typeface.ITALIC), NoteSpan
private class LineSpan(override val style: Style) : UnderlineSpan(), NoteSpan
private class StrikeSpan(override val style: Style) : StrikethroughSpan(), NoteSpan
private class SizeSpan(override val style: Style.Size) : AbsoluteSizeSpan(style.px), NoteSpan

/** Una línea del documento, con los formatos de su salto. */
private class Line(val start: Int, val end: Int, val attributes: JsonObject, val table: Boolean) {
    val list get() = (attributes["list"] as? JsonPrimitive)?.content
    val header get() = (attributes["header"] as? JsonPrimitive)?.content
    val level get() = (attributes["indent"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
}

/**
 * El cuerpo de una nota: un `EditText` cuyo texto es siempre el del [NoteEditor] (una tabla ocupa
 * un carácter). El teclado escribe aquí, el cambio pasa al modelo y los spans se repintan sin
 * volver a poner el texto, para no romper la palabra que el teclado está componiendo.
 */
// Sin AppCompat en la app: no hay AppCompatEditText que usar.
@SuppressLint("AppCompatCustomView", "ViewConstructor")
class NoteEditText(context: Context, private val colors: NoteColors) : EditText(context) {
    // Nullable: el constructor de TextView ya llama a onSelectionChanged.
    private var editor: NoteEditor? = null

    /** Hay un cambio del teclado a medio pasar al modelo. */
    private var changing = false

    /** Se está copiando el modelo a la vista. */
    private var syncing = false
    private var pressedCheck: Int? = null

    /** Tras tocar una casilla la página se queda donde está, en vez de saltar al cursor. */
    private var holdScroll = false
    private val density = context.resources.displayMetrics.density

    var onState: (BarState) -> Unit = {}

    /** El documento cambió: hay que guardar. */
    var onChange: () -> Unit = {}
    private var saved: Delta? = null

    /** Con conflictos de notas sin resolver se lee y se copia, pero no se toca. */
    var readOnly = false
        set(value) {
            field = value
            if (value) {
                keyListener = null
                isCursorVisible = false
                showSoftInputOnFocus = false
                setTextIsSelectable(true)
            }
        }

    /** Hay que abrir la hoja de la tabla que está en `offset`. */
    var onOpenTable: (offset: Int) -> Unit = {}

    /** Desplaza la página si el dedo que arrastra una tabla está cerca de un borde. */
    var scrollPage: (screenY: Float) -> Unit = {}

    private var actionIds = emptyList<Int>()
    private var actionLabels = emptyList<String>()
    private var actionText = ""

    private var pressedTable: Int? = null
    private var downX = 0f
    private var downY = 0f
    private var drag: TableDrag? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    init {
        background = null
        setPadding(0, 0, 0, 0)
        gravity = Gravity.TOP or Gravity.START
        textSize = 16f
        setTextColor(colors.text)
        setHintTextColor(colors.muted)
        // TalkBack lo lee de aquí; en pantalla lo pinta drawHint.
        hint = "Nota"
        letterSpacing = 0.25f / 16f
        includeFontPadding = false
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
        addTextChangedListener(
            object : TextWatcher {
                private var edit: Triple<Int, Int, String>? = null

                override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
                    if (!syncing) {
                        changing = true
                        holdScroll = false
                    }
                }

                override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                    if (!syncing) edit = Triple(start, before, s.substring(start, start + count))
                }

                override fun afterTextChanged(s: Editable) {
                    val (start, before, inserted) = edit ?: return
                    edit = null
                    editor?.replace(start, before, inserted)
                    sync(moveCaret = false)
                    changing = false
                }
            },
        )
    }

    fun open(editor: NoteEditor) {
        this.editor = editor
        saved = editor.document
        syncing = true
        setText(editor.text)
        syncing = false
        sync(moveCaret = true)
    }

    /** Sigue escribiendo al final, con el teclado. */
    fun focusEnd() {
        act(moveCaret = true) { writeAtEnd() }
        focus()
    }

    fun focus() {
        requestFocus()
        context.getSystemService(InputMethodManager::class.java).showSoftInput(this, 0)
    }

    /** Una tabla nueva en el cursor; no abre su hoja ni el teclado. */
    fun insertTable() {
        act { insertTable() }
    }

    private fun openTable(offset: Int) {
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
        onOpenTable(offset)
    }

    /** Una acción de la barra: cambia el modelo y repinta. */
    fun act(moveCaret: Boolean = false, action: NoteEditor.() -> Unit) {
        val editor = editor ?: return
        holdScroll = false
        editor.action()
        val rewritten = !text.toString().contentEquals(editor.text)
        // El teclado no debe seguir componiendo sobre un texto que ya no existe.
        if (rewritten) clearComposingText()
        sync(moveCaret = moveCaret || rewritten)
        if (rewritten) context.getSystemService(InputMethodManager::class.java).restartInput(this)
    }

    /** Lleva a la vista el texto, los estilos y, si hace falta, el cursor del modelo. */
    private fun sync(moveCaret: Boolean) {
        val editor = editor ?: return
        val editable = text
        val target = editor.text
        syncing = true
        val current = editable.toString()
        val rewritten = current != target
        if (rewritten) {
            val prefix = current.commonPrefixWith(target).length
            val suffix = current.substring(prefix).commonSuffixWith(target.substring(prefix)).length
            editable.replace(prefix, current.length - suffix, target.substring(prefix, target.length - suffix))
        }
        restyle()
        if (moveCaret || rewritten) {
            setSelection(editor.start, editor.end)
        } else {
            editor.select(selectionStart, selectionEnd)
        }
        syncing = false
        report()
        updateAccessibility()
        if (editor.document !== saved) {
            saved = editor.document
            onChange()
        }
    }

    private fun report() {
        val editor = editor ?: return
        onState(
            BarState(
                bold = editor.hasInline("bold"),
                italic = editor.hasInline("italic"),
                underline = editor.hasInline("underline"),
                strike = editor.hasInline("strike"),
                header = editor.headerLevel(),
                font = editor.font(),
                list = editor.listKind(),
                canUndo = editor.canUndo,
                canRedo = editor.canRedo,
            ),
        )
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        val editor = editor ?: return
        if (syncing || changing || length() == 0) return
        // No se puede escribir detrás del último salto de línea.
        val last = length() - 1
        if (selStart > last || selEnd > last) {
            setSelection(selStart.coerceAtMost(last), selEnd.coerceAtMost(last))
            return
        }
        editor.select(selStart, selEnd)
        if (selStart == selEnd && editor.start != selStart) setSelection(editor.start) else report()
    }

    /**
     * Pegar trae solo texto, porque los estilos viven en el modelo; salvo que lo copiado de una nota
     * lleve una tabla, que se pega entera.
     */
    override fun onTextContextMenuItem(id: Int): Boolean {
        val editor = editor
        if (editor != null && (id == android.R.id.copy || id == android.R.id.cut)) {
            val from = minOf(selectionStart, selectionEnd)
            val to = maxOf(selectionStart, selectionEnd)
            copied = text.substring(from, to) to editor.document.slice(from, to)
        }
        if (!readOnly && (id == android.R.id.paste || id == android.R.id.pasteAsPlainText)) {
            val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
            val plain = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
            val tables = copied?.takeIf { (text, delta) ->
                text == plain && delta.ops.any { ((it as? Op.Insert)?.data as? JsonObject)?.containsKey(LEDGER) == true }
            }
            if (tables != null) {
                act { paste(tables.second) }
                return true
            }
        }
        return super.onTextContextMenuItem(if (id == android.R.id.paste) android.R.id.pasteAsPlainText else id)
    }

    // ── Estilos ───────────────────────────────────────────

    private fun dp(value: Int) = (value * density).roundToInt()

    private fun sp(value: Int) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value.toFloat(), resources.displayMetrics).roundToInt()

    private fun marks(): List<Mark> = buildList {
        val editor = editor ?: return@buildList
        val width = (width - paddingLeft - paddingRight - dp(2)).takeIf { it > 0 } ?: dp(300)
        val content = editor.text
        val lines = mutableListOf<Line>()
        var position = 0
        var lineStart = 0
        var table = false
        for (op in editor.document.ops.filterIsInstance<Op.Insert>()) {
            val end = position + op.length
            val ledger = (op.data as? JsonObject)?.get(LEDGER) as? JsonPrimitive
            if (ledger != null) {
                add(Mark(position, end, Style.Table(ledger.content, width)))
                table = true
            }
            val attributes = op.attributes
            if ("bold" in attributes) add(Mark(position, end, Style.Bold))
            if ("italic" in attributes) add(Mark(position, end, Style.Italic))
            if ("underline" in attributes) add(Mark(position, end, Style.Underline))
            if ("strike" in attributes) add(Mark(position, end, Style.Strike))
            if ("link" in attributes) add(Mark(position, end, Style.Link))
            (attributes["font"] as? JsonPrimitive)?.let { add(Mark(position, end, Style.Face(it.content, 0))) }
            for (index in position until end) {
                if (content[index] != '\n') continue
                lines += Line(lineStart, index + 1, attributes, table)
                lineStart = index + 1
                table = false
            }
            position = end
        }
        addLines(lines)
    }

    /** El alto, la sangría y la numeración de cada línea, con las medidas de `note_editor.dart`. */
    private fun MutableList<Mark>.addLines(lines: List<Line>) {
        val counters = mutableMapOf<Int, Int>()
        var blockSize = 0
        lines.forEachIndexed { index, line ->
            val kind = line.list
            val level = line.level
            if (kind == "ordered") {
                counters[level] = (counters[level] ?: 0) + 1
                counters.remove(level + 1)
            } else {
                counters.clear()
            }
            // Las líneas de lista seguidas forman un bloque, con su margen arriba y abajo.
            val first = index == 0 || lines[index - 1].list == null
            val last = index == lines.lastIndex || lines[index + 1].list == null
            if (kind != null && first) blockSize = lines.drop(index).takeWhile { it.list != null }.size
            if (line.table) return@forEachIndexed
            var top = 0
            var bottom = 0
            var height = sp(16) * 1.45f
            when (line.header) {
                "1" -> {
                    add(Mark(line.start, line.end, Style.Size(sp(26))))
                    add(Mark(line.start, line.end, Style.Face(null, 700)))
                    height = sp(26) * 1.25f
                    top = dp(14)
                    bottom = dp(4)
                }
                "2" -> {
                    add(Mark(line.start, line.end, Style.Size(sp(20))))
                    add(Mark(line.start, line.end, Style.Face(null, 600)))
                    height = sp(20) * 1.3f
                    top = dp(10)
                    bottom = dp(2)
                }
            }
            if (kind != null) {
                if (first) top += dp(2)
                bottom += dp(4) + if (last) dp(2) else 0
            }
            val marker = when (kind) {
                "bullet" -> "•"
                "ordered" -> listNumber(counters.getValue(level), level) + "."
                "checked", "unchecked" -> ""
                else -> null
            }
            val margin = when {
                marker == null -> 0
                kind == "ordered" -> dp(24 + 9 * ("$blockSize".length - 1))
                else -> dp(24)
            }
            val checked = if (kind == "checked" || kind == "unchecked") kind == "checked" else null
            val style = Style.Line(height.roundToInt(), top, bottom, dp(24 * level), margin, marker, checked)
            add(Mark(line.start, line.end, style))
        }
    }

    private fun spanFor(style: Style): NoteSpan = when (style) {
        Style.Bold -> BoldSpan(style)
        Style.Italic -> ItalicSpan(style)
        Style.Underline -> LineSpan(style)
        Style.Strike -> StrikeSpan(style)
        Style.Link -> LinkSpan(style)
        is Style.Size -> SizeSpan(style)
        is Style.Face -> FaceSpan(style, context)
        is Style.Line -> ParagraphSpan(style, colors, density)
        is Style.Table -> TableSpan(
            style,
            TablePicture(context, parseLedger(style.json), style.width, colors, paint),
        )
    }

    /** Solo quita y pone lo que cambió: cada span tocado obliga a recolocar el texto. */
    private fun restyle() {
        val editable = text
        val wanted = marks().toMutableSet()
        for (span in editable.getSpans(0, editable.length, NoteSpan::class.java)) {
            val current = Mark(editable.getSpanStart(span), editable.getSpanEnd(span), span.style)
            if (!wanted.remove(current)) editable.removeSpan(span)
        }
        for (mark in wanted) {
            editable.setSpan(spanFor(mark.style), mark.start, mark.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Las tablas miden lo ancho que sea el editor.
        if (w != oldw) post { restyle() }
    }

    // ── Casillas ──────────────────────────────────────────

    /** El inicio de la línea cuya casilla se está tocando. */
    private fun checkAt(event: MotionEvent): Int? {
        val layout = layout ?: return null
        val x = event.x - totalPaddingLeft + scrollX
        val line = layout.getLineForVertical((event.y - totalPaddingTop + scrollY).toInt())
        val from = layout.getLineStart(line)
        return text.getSpans(from, from, ParagraphSpan::class.java)
            .firstOrNull {
                it.style.checked != null && text.getSpanStart(it) == from &&
                    x >= it.style.indent && x < it.style.indent + it.style.margin
            }
            ?.let { from }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (readOnly) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                holdScroll = false
                pressedTable = null
                pressedCheck = checkAt(event)
                if (pressedCheck != null) return true
                tableAt(event)?.let { (offset, onHandle) ->
                    downX = event.x
                    downY = event.y
                    if (onHandle) startDrag(offset, event) else pressedTable = offset
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> drag?.let {
                it.x = event.x
                it.screenY = event.rawY
                updateSlot(it)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                pressedCheck?.let { line ->
                    pressedCheck = null
                    if (checkAt(event) == line) toggleAt(line)
                    return true
                }
                drag?.let {
                    endDrag(drop = true)
                    return true
                }
                pressedTable?.let { offset ->
                    pressedTable = null
                    val still = abs(event.x - downX) <= slop && abs(event.y - downY) <= slop
                    if (still && tableAt(event)?.first == offset) openTable(offset)
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedCheck = null
                pressedTable = null
                endDrag(drop = false)
            }
        }
        return pressedCheck != null || pressedTable != null || drag != null || super.onTouchEvent(event)
    }

    private fun toggleAt(line: Int) {
        act { toggleCheck(line) }
        holdScroll = true
    }

    // ── TalkBack ──────────────────────────────────────────

    /** Casillas y tablas están pintadas, no son vistas: TalkBack llega a ellas como acciones. */
    // shortcut: Android admite 32 acciones; con más casillas y tablas, las últimas quedan fuera.
    private fun updateAccessibility() {
        val editor = editor ?: return
        val content = editor.text
        val wanted = mutableListOf<Pair<String, () -> Unit>>()
        var checks = 0
        var tables = 0
        var start = 0
        while (!readOnly && start < content.length) {
            val end = content.indexOf('\n', start)
            if (end < 0) break
            val line = start
            val kind = (editor.lineAttributes(line)["list"] as? JsonPrimitive)?.content
            if (editor.ledgerAt(line) != null) {
                wanted += "Editar tabla ${++tables}" to { openTable(line) }
            } else if (kind == "checked" || kind == "unchecked") {
                val verb = if (kind == "checked") "Desmarcar" else "Marcar"
                val label = "$verb casilla ${++checks}: ${content.substring(line, end)}"
                wanted += label to { toggleAt(line) }
            }
            start = end + 1
        }
        // Cada acción lleva la posición de su línea: se rehacen si cambia el texto.
        val labels = wanted.map { it.first }
        if (labels == actionLabels && content == actionText) return
        actionLabels = labels
        actionText = content
        actionIds.forEach { ViewCompat.removeAccessibilityAction(this, it) }
        actionIds = wanted.map { (label, run) ->
            ViewCompat.addAccessibilityAction(this, label) { _, _ ->
                run()
                true
            }
        }
    }

    // ── Tablas ──────────────────────────────────────────

    private fun tableSpan(offset: Int): TableSpan? =
        text.getSpans(offset, offset + 1, TableSpan::class.java).firstOrNull { text.getSpanStart(it) == offset }

    /** La tabla bajo el dedo y si lo que toca es su asa. */
    private fun tableAt(event: MotionEvent): Pair<Int, Boolean>? {
        val layout = layout ?: return null
        val x = event.x - totalPaddingLeft + scrollX
        val y = event.y - totalPaddingTop + scrollY
        val line = layout.getLineForVertical(y.toInt())
        val from = layout.getLineStart(line)
        val picture = tableSpan(from)?.picture ?: return null
        val inside = y - layout.getLineTop(line) - dp(8)
        if (inside < 0 || inside > picture.height || x < 0 || x > picture.width) return null
        return from to (x < dp(44) && inside < picture.headerHeight)
    }

    /** La tabla que se está moviendo por su asa. */
    private class TableDrag(val from: Int, var x: Float, var screenY: Float) {
        /** El salto de línea al que iría; null la deja donde está. */
        var slot: Int? = null
        var dropY = 0f
    }

    private val dragTick = object : Runnable {
        override fun run() {
            val current = drag ?: return
            scrollPage(current.screenY)
            updateSlot(current)
            invalidate()
            postDelayed(this, 16)
        }
    }

    private fun startDrag(offset: Int, event: MotionEvent) {
        parent.requestDisallowInterceptTouchEvent(true)
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        drag = TableDrag(offset, event.x, event.rawY)
        setDragged(offset, true)
        post(dragTick)
    }

    /** Volver a poner el span es lo que obliga a `TextView` a pintar la tabla de nuevo. */
    private fun setDragged(offset: Int, dragged: Boolean) {
        val span = tableSpan(offset) ?: return
        span.dragged = dragged
        text.setSpan(span, offset, offset + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    /** El dedo, en las coordenadas del texto. */
    private fun dragY(current: TableDrag): Float {
        val location = IntArray(2)
        getLocationOnScreen(location)
        return current.screenY - location[1] - totalPaddingTop + scrollY
    }

    /** El salto de línea más cercano al dedo: antes o después de la línea que tiene debajo. */
    private fun updateSlot(current: TableDrag) {
        val layout = layout ?: return
        val content = text.toString()
        val y = dragY(current).coerceIn(1f, maxOf(1f, layout.height - 1f))
        val at = layout.getLineStart(layout.getLineForVertical(y.toInt())).coerceAtMost(content.length - 1)
        val start = if (at == 0) 0 else content.lastIndexOf('\n', at - 1) + 1
        val newline = content.indexOf('\n', start)
        if (newline < 0) return
        val top = layout.getLineTop(layout.getLineForOffset(start))
        val bottom = layout.getLineBottom(layout.getLineForOffset(newline))
        val before = y < (top + bottom) / 2f
        val slot = if (before) start else newline + 1
        // Justo encima o justo debajo de la propia tabla: no se movería.
        current.slot = slot.takeIf { it != current.from && it != current.from + 2 }
        current.dropY = (if (before) top else bottom).toFloat()
    }

    private fun endDrag(drop: Boolean) {
        val current = drag ?: return
        drag = null
        removeCallbacks(dragTick)
        setDragged(current.from, false)
        invalidate()
        val slot = current.slot
        if (drop && slot != null) {
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            act { moveLedger(current.from, slot) }
        }
    }

    override fun onDetachedFromWindow() {
        endDrag(drop = false)
        super.onDetachedFromWindow()
    }

    /** La línea donde caería la tabla y la copia que sigue al dedo. */
    // El documento siempre acaba en "\n", así que EditText nunca lo ve vacío y no pinta su `hint`.
    internal val showsHint get() = text.toString() == "\n"

    private val hintPaint by lazy { Paint(paint).apply { color = colors.muted } }

    private fun drawHint(canvas: Canvas) {
        // La x del cursor: en una lista vacía queda detrás de la viñeta.
        canvas.drawText(hint.toString(), layout.getPrimaryHorizontal(0), baseline.toFloat(), hintPaint)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (showsHint) drawHint(canvas)
        val current = drag ?: return
        val layout = layout ?: return
        val picture = tableSpan(current.from)?.picture ?: return
        canvas.save()
        canvas.translate(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.accent }
        if (current.slot != null) {
            val y = current.dropY.coerceIn(5 * density, layout.height - 5 * density)
            canvas.drawRoundRect(
                10 * density, y - 1.5f * density, picture.width.toFloat(), y + 1.5f * density,
                2 * density, 2 * density, paint,
            )
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.5f * density
            canvas.drawCircle(5 * density, y, 3.75f * density, paint)
        }
        // La copia arranca justo encima de la tabla y sigue al dedo desde ahí.
        val tableTop = layout.getLineTop(layout.getLineForOffset(current.from)) + dp(8)
        canvas.translate(current.x - downX, dragY(current) - (downY - totalPaddingTop + scrollY) + tableTop)
        val height = minOf(picture.height, 280 * density)
        val lifted = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colors.bar
            setShadowLayer(10 * density, 0f, 4 * density, 0x8A000000.toInt())
        }
        canvas.drawRoundRect(0f, 0f, picture.width.toFloat(), height, 12 * density, 12 * density, lifted)
        canvas.clipRect(0f, 0f, picture.width.toFloat(), height)
        picture.draw(canvas)
        canvas.restore()
    }

    override fun bringPointIntoView(offset: Int) = !holdScroll && super.bringPointIntoView(offset)

    private inner class LinkSpan(override val style: Style) : CharacterStyle(), UpdateAppearance, NoteSpan {
        override fun updateDrawState(paint: TextPaint) {
            paint.color = colors.accent
            paint.isUnderlineText = true
        }
    }

    /** La tabla dibujada en el hueco de su carácter. */
    // shortcut: cada tabla se vuelve a medir al cambiar; cachear por JSON si una nota larga se atasca.
    private inner class TableSpan(override val style: Style.Table, val picture: TablePicture) :
        ReplacementSpan(),
        NoteSpan {
        /** La original se apaga mientras su copia sigue al dedo. */
        var dragged = false
        private val height = picture.height.roundToInt() + dp(16)

        override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
            fm?.apply {
                ascent = -height
                top = -height
                descent = 0
                bottom = 0
            }
            return style.width
        }

        override fun draw(
            canvas: Canvas,
            text: CharSequence?,
            start: Int,
            end: Int,
            x: Float,
            top: Int,
            y: Int,
            bottom: Int,
            paint: Paint,
        ) {
            canvas.save()
            canvas.translate(x, top + 8 * density)
            if (dragged) canvas.saveLayerAlpha(0f, 0f, picture.width.toFloat(), picture.height, 90)
            picture.draw(canvas)
            if (dragged) canvas.restore()
            canvas.restore()
        }
    }

    private companion object {
        /** Lo último copiado de una nota: el texto del portapapeles y sus estilos. */
        var copied: Pair<String, Delta>? = null
    }
}
