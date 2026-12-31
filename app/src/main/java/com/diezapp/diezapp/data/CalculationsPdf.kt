package com.diezapp.diezapp.data

import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.formatCurrency
import com.diezapp.diezapp.domain.pdfDate
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.DeflaterOutputStream

/*
 * `pdf_generator.py` sin fpdf: A4, rectángulos, líneas y las Helvetica estándar (que todo lector
 * trae). Las medidas van en milímetros desde arriba, como allí.
 */

private const val PAGE_WIDTH = 210.0
private const val PAGE_HEIGHT = 297.0
private const val MARGIN = 12.0
private const val COLUMN_GAP = 8.0
private const val COLUMN_WIDTH = (PAGE_WIDTH - 2 * MARGIN - COLUMN_GAP) / 2
private const val CARD_HEIGHT = 38.0
private const val CARD_SPACING = 4.0
private const val TITLE_HEIGHT = 14.0
private const val ROW_HEIGHT = 5.4

/** El margen interior de una celda de fpdf. */
private const val CELL_MARGIN = 1.0

private val CARDS_PER_COLUMN =
    ((PAGE_HEIGHT - 2 * MARGIN - TITLE_HEIGHT) / (CARD_HEIGHT + CARD_SPACING)).toInt()

// Anchos de Helvetica-Bold (milésimas) de lo que se centra o alinea a la derecha.
private val BOLD_WIDTHS = mapOf(
    ' ' to 278, '$' to 556, '.' to 278, '-' to 333, 'C' to 722, 'P' to 667, 'D' to 722,
    'a' to 556, 'c' to 556, 'd' to 611, 'e' to 556, 'i' to 278, 'l' to 278, 'm' to 889,
    'n' to 611, 'o' to 611, 'r' to 389, 's' to 556, 't' to 333, 'u' to 611, 'z' to 500,
)

private fun boldWidth(text: String, size: Double) =
    text.sumOf { BOLD_WIDTHS[it] ?: 556 } * size / 1000 * 25.4 / 72

/** Las medidas ya escritas: se repiten en cada tarjeta y `String.format` es lo más lento del PDF. */
private class Measures {
    private val written = HashMap<Double, String>()

    fun number(value: Double) = written.getOrPut(value) { String.format(Locale.US, "%.2f", value) }

    fun points(mm: Double) = number(mm * 72 / 25.4)

    fun fromTop(mm: Double) = points(PAGE_HEIGHT - mm)
}

/** Las instrucciones de una página. */
private class Page(private val measures: Measures) {
    val content = StringBuilder()

    private fun number(value: Double) = measures.number(value)
    private fun points(mm: Double) = measures.points(mm)
    private fun fromTop(mm: Double) = measures.fromTop(mm)

    fun fill(x: Double, y: Double, width: Double, height: Double) {
        content.append("0.961 g ${points(x)} ${fromTop(y + height)} ${points(width)} ${points(height)} re f\n")
    }

    fun line(x1: Double, y: Double, x2: Double) {
        content.append("0.784 G ${points(0.2)} w ${points(x1)} ${fromTop(y)} m ${points(x2)} ${fromTop(y)} l S\n")
    }

    /** El texto de una `cell` de fpdf de alto [height] cuya esquina es ([x], [y]). */
    fun text(value: String, x: Double, y: Double, height: Double, size: Double, bold: Boolean) {
        val baseline = y + height / 2 + 0.3 * size * 25.4 / 72
        val escaped = value.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
        content.append(
            "0 g BT /F${if (bold) 2 else 1} ${number(size)} Tf " +
                "${points(x)} ${fromTop(baseline)} Td ($escaped) Tj ET\n",
        )
    }
}

private fun Page.card(x: Double, y: Double, calculation: Calculation) {
    fill(x, y, COLUMN_WIDTH, CARD_HEIGHT)
    text(pdfDate(calculation.createdAt), x + 3 + CELL_MARGIN, y + 2, 4.0, 8.0, bold = true)
    line(x + 3, y + 7, x + COLUMN_WIDTH - 3)
    listOf(
        "Cantidad neta:" to calculation.amount,
        "Envio (21%):" to calculation.envio21,
        "Restante:" to calculation.restante,
        "Fondo local (${calculation.fundPercentage}%):" to calculation.fondoLocal,
        "Sostenimiento:" to calculation.sostenimiento,
    ).forEachIndexed { index, (label, amount) ->
        val row = y + 9 + index * ROW_HEIGHT
        text(label, x + 3 + CELL_MARGIN, row, ROW_HEIGHT, 7.0, bold = false)
        val value = formatCurrency(amount)
        // La celda del valor empieza al 55 % y mide el 45 % menos 3.
        val right = x + COLUMN_WIDTH - 3 - CELL_MARGIN
        text(value, right - boldWidth(value, 7.0), row, ROW_HEIGHT, 7.0, bold = true)
    }
}

private fun Page.fill(calculations: List<Calculation>) {
    val title = "Calculos Porcentuales de Diezmo"
    text(title, (PAGE_WIDTH - boldWidth(title, 14.0)) / 2, MARGIN, 8.0, 14.0, bold = true)
    calculations.forEachIndexed { index, calculation ->
        val x = MARGIN + (index / CARDS_PER_COLUMN) * (COLUMN_WIDTH + COLUMN_GAP)
        val y = MARGIN + TITLE_HEIGHT + (index % CARDS_PER_COLUMN) * (CARD_HEIGHT + CARD_SPACING)
        card(x, y, calculation)
    }
}

/** Los objetos del PDF, escritos según llegan; solo se recuerda dónde empieza cada uno. */
private class PdfObjects(private val out: OutputStream) {
    private var position = 0L
    private val offsets = mutableMapOf<Int, Long>()

    fun write(text: String) = write(text.toByteArray(Charsets.ISO_8859_1))

    private fun write(bytes: ByteArray) {
        out.write(bytes)
        position += bytes.size
    }

    fun add(number: Int, body: String) {
        offsets[number] = position
        write("$number 0 obj\n$body\nendobj\n")
    }

    fun addStream(number: Int, content: String) {
        val packed = ByteArrayOutputStream()
        DeflaterOutputStream(packed).use { it.write(content.toByteArray(Charsets.ISO_8859_1)) }
        offsets[number] = position
        write("$number 0 obj\n<< /Length ${packed.size()} /Filter /FlateDecode >>\nstream\n")
        write(packed.toByteArray())
        write("\nendstream\nendobj\n")
    }

    fun finish() {
        val xref = position
        val size = offsets.size + 1
        write("xref\n0 $size\n0000000000 65535 f \n")
        for (number in 1 until size) write("${offsets.getValue(number).toString().padStart(10, '0')} 00000 n \n")
        write("trailer\n<< /Size $size /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
    }
}

/** Página a página: con decenas de miles de cálculos el PDF entero no cabe en memoria. */
internal fun writePdf(out: OutputStream, calculations: Sequence<Calculation>) {
    val measures = Measures()
    val objects = PdfObjects(out)
    fun font(name: String) =
        "<< /Type /Font /Subtype /Type1 /BaseFont /$name /Encoding /WinAnsiEncoding >>"
    val sheet = "/MediaBox [0 0 ${measures.points(PAGE_WIDTH)} ${measures.points(PAGE_HEIGHT)}] " +
        "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >>"
    // 1 catálogo, 2 árbol de páginas, 3 y 4 fuentes; luego, por página, la hoja y su contenido.
    objects.write("%PDF-1.4\n")
    objects.add(1, "<< /Type /Catalog /Pages 2 0 R >>")
    objects.add(3, font("Helvetica"))
    objects.add(4, font("Helvetica-Bold"))
    var pages = 0
    calculations.chunked(CARDS_PER_COLUMN * 2).ifEmpty { sequenceOf(emptyList()) }.forEach { onPage ->
        val number = 5 + 2 * pages++
        objects.add(number, "<< /Type /Page /Parent 2 0 R $sheet /Contents ${number + 1} 0 R >>")
        objects.addStream(number + 1, Page(measures).apply { fill(onPage) }.content.toString())
    }
    // El árbol va el último: hasta aquí no se sabe cuántas páginas hay.
    val kids = (0 until pages).joinToString(" ") { "${5 + it * 2} 0 R" }
    objects.add(2, "<< /Type /Pages /Kids [$kids] /Count $pages >>")
    objects.finish()
}

private val STAMP = DateTimeFormatter.ofPattern("uuuu-MM-dd_HHmm", Locale.US)

/** [calculations] del más antiguo al más nuevo; el nombre dice cuándo se creó y qué días contiene. */
fun writeCalculationsPdf(
    cacheDir: File,
    calculations: Sequence<Calculation>,
    range: Pair<LocalDate, LocalDate>,
    now: LocalDateTime = LocalDateTime.now(),
): File {
    val directory = File(cacheDir, "share").apply { mkdirs() }
    val (from, to) = range
    return File(directory, "diezmos_${now.format(STAMP)}_${from}_$to.pdf").apply {
        outputStream().buffered().use { writePdf(it, calculations) }
    }
}
