package com.diezapp.diezapp.data

import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.formatCurrency
import com.diezapp.diezapp.domain.pdfDate
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.Locale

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

private fun number(value: Double) = String.format(Locale.US, "%.2f", value)

private fun points(mm: Double) = number(mm * 72 / 25.4)

private fun fromTop(mm: Double) = points(PAGE_HEIGHT - mm)

/** Las instrucciones de una página. */
private class Page {
    val content = StringBuilder()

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

private fun pages(calculations: List<Calculation>): List<Page> =
    // Del más antiguo al más nuevo.
    calculations.asReversed().chunked(CARDS_PER_COLUMN * 2).ifEmpty { listOf(emptyList()) }.map { onPage ->
        Page().apply {
            val title = "Calculos Porcentuales de Diezmo"
            text(title, (PAGE_WIDTH - boldWidth(title, 14.0)) / 2, MARGIN, 8.0, 14.0, bold = true)
            onPage.forEachIndexed { index, calculation ->
                val x = MARGIN + (index / CARDS_PER_COLUMN) * (COLUMN_WIDTH + COLUMN_GAP)
                val y = MARGIN + TITLE_HEIGHT + (index % CARDS_PER_COLUMN) * (CARD_HEIGHT + CARD_SPACING)
                card(x, y, calculation)
            }
        }
    }

internal fun calculationsPdfBytes(calculations: List<Calculation>): ByteArray {
    val pages = pages(calculations)
    // 1 catálogo, 2 árbol de páginas, 3 y 4 fuentes; luego, por página, la hoja y su contenido.
    val kids = pages.indices.joinToString(" ") { "${5 + it * 2} 0 R" }
    fun font(name: String) =
        "<< /Type /Font /Subtype /Type1 /BaseFont /$name /Encoding /WinAnsiEncoding >>"
    val objects = mutableListOf(
        "<< /Type /Catalog /Pages 2 0 R >>",
        "<< /Type /Pages /Kids [$kids] /Count ${pages.size} >>",
        font("Helvetica"),
        font("Helvetica-Bold"),
    )
    pages.forEachIndexed { index, page ->
        objects += "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${points(PAGE_WIDTH)} ${points(PAGE_HEIGHT)}] " +
            "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents ${6 + index * 2} 0 R >>"
        // Todo es ASCII o Latin-1: un byte por carácter.
        objects += "<< /Length ${page.content.length} >>\nstream\n${page.content}endstream"
    }

    val out = ByteArrayOutputStream()
    fun write(text: String) = out.write(text.toByteArray(Charsets.ISO_8859_1))
    write("%PDF-1.4\n")
    val offsets = objects.mapIndexed { index, body ->
        out.size().also { write("${index + 1} 0 obj\n$body\nendobj\n") }
    }
    val xref = out.size()
    write("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
    offsets.forEach { write(String.format(Locale.US, "%010d 00000 n \n", it)) }
    write("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
    return out.toByteArray()
}

/** [calculations] del más nuevo al más antiguo, como el historial. */
fun writeCalculationsPdf(cacheDir: File, calculations: List<Calculation>, today: LocalDate = LocalDate.now()): File {
    val directory = File(cacheDir, "share").apply { mkdirs() }
    return File(directory, "diezmos_$today.pdf").apply { writeBytes(calculationsPdfBytes(calculations)) }
}
