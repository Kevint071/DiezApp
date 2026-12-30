package com.diezapp.diezapp.data

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

private const val LEAF = 0x0D
private const val INTERIOR = 0x05
private const val MAX_DEPTH = 20
private const val MAX_RECORD = 1 shl 20
private val MAGIC = "SQLite format 3\u0000".toByteArray()

/** Bytes que ocupa cada tipo de columna fijo; del 12 en adelante son textos y blobs. */
private val FIXED_SIZES = intArrayOf(0, 1, 2, 3, 4, 6, 8, 8, 0, 0, 0, 0)

/**
 * Android mete en sus excepciones el texto del esquema de un archivo dañado, y si no es UTF-8
 * válido, en depuración aborta el proceso (CheckJNI) sin que haya `catch` que valga. Por eso,
 * antes de abrir un archivo de fuera, se recorre su `sqlite_master` y se exige que todo su texto
 * sea ASCII, como el de las copias de las dos apps.
 *
 * Formato: https://www.sqlite.org/fileformat.html
 */
internal fun hasAsciiSchema(file: File): Boolean = try {
    RandomAccessFile(file, "r").use { SchemaScan(it).isAscii() }
} catch (_: IOException) {
    false
} catch (_: IndexOutOfBoundsException) {
    // Algún puntero o tamaño apunta fuera: está dañado.
    false
}

private fun ByteArray.uint(at: Int, size: Int): Long =
    (at until at + size).fold(0L) { value, i -> (value shl 8) or (this[i].toLong() and 0xFF) }

/** El entero de longitud variable de SQLite y la posición siguiente. */
private fun ByteArray.varint(at: Int): Pair<Long, Int> {
    var value = 0L
    for (i in 0 until 8) {
        val byte = this[at + i].toInt() and 0xFF
        value = (value shl 7) or (byte and 0x7F).toLong()
        if (byte < 0x80) return value to at + i + 1
    }
    return ((value shl 8) or (this[at + 8].toLong() and 0xFF)) to at + 9
}

private class SchemaScan(private val file: RandomAccessFile) {
    private var pageSize = 0
    private var usable = 0

    /** Cada página se lee una vez en un árbol sano; el tope corta los ciclos. */
    private var pagesLeft = 0L

    fun isAscii(): Boolean {
        val header = ByteArray(100).also(file::readFully)
        if (!header.copyOf(MAGIC.size).contentEquals(MAGIC)) return false
        pageSize = header.uint(16, 2).toInt().let { if (it == 1) 65536 else it }
        usable = pageSize - header.uint(20, 1).toInt()
        if (pageSize < 512 || pageSize.countOneBits() != 1 || usable < 480) return false
        // 2 y 3 son UTF-16.
        if (header.uint(56, 4) and 3 > 1) return false
        pagesLeft = file.length() / pageSize
        return isAsciiTree(1, 0)
    }

    private fun page(number: Long): ByteArray {
        if (number !in 1..file.length() / pageSize || pagesLeft-- <= 0) {
            throw IndexOutOfBoundsException("page $number")
        }
        file.seek((number - 1) * pageSize)
        return ByteArray(pageSize).also(file::readFully)
    }

    private fun isAsciiTree(number: Long, depth: Int): Boolean {
        if (depth > MAX_DEPTH) return false
        val page = page(number)
        // La primera página empieza con la cabecera del archivo.
        val start = if (number == 1L) 100 else 0
        val type = page.uint(start, 1).toInt()
        if (type != LEAF && type != INTERIOR) return false
        val interior = type == INTERIOR
        val pointers = start + if (interior) 12 else 8
        val cells = (0 until page.uint(start + 3, 2).toInt())
            .map { page.uint(pointers + 2 * it, 2).toInt() }
        return if (interior) {
            val children = cells.map { page.uint(it, 4) } + page.uint(start + 8, 4)
            children.all { isAsciiTree(it, depth + 1) }
        } else {
            cells.all { isAsciiRecord(payload(page, it)) }
        }
    }

    /** El registro de una celda hoja, juntando sus páginas de desbordamiento. */
    private fun payload(page: ByteArray, cell: Int): ByteArray {
        val (size, afterSize) = page.varint(cell)
        val (_, body) = page.varint(afterSize)
        if (size !in 0..MAX_RECORD) throw IndexOutOfBoundsException("record $size")
        val record = ByteArray(size.toInt())
        val maxLocal = usable - 35
        val minLocal = (usable - 12) * 32 / 255 - 23
        val spilled = minLocal + (record.size - minLocal) % (usable - 4)
        val local = when {
            record.size <= maxLocal -> record.size
            spilled <= maxLocal -> spilled
            else -> minLocal
        }
        page.copyInto(record, 0, body, body + local)
        var filled = local
        var next = if (filled < record.size) page.uint(body + local, 4) else 0
        while (filled < record.size) {
            val overflow = page(next)
            val chunk = minOf(usable - 4, record.size - filled)
            overflow.copyInto(record, filled, 4, 4 + chunk)
            filled += chunk
            next = overflow.uint(0, 4)
        }
        return record
    }

    private fun isAsciiRecord(record: ByteArray): Boolean {
        val (headerSize, first) = record.varint(0)
        var type = first
        var value = headerSize.toInt()
        while (type < headerSize) {
            val (serial, next) = record.varint(type)
            type = next
            val length = if (serial >= 12) ((serial - 12) / 2).toInt() else FIXED_SIZES[serial.toInt()]
            if (length < 0 || length > record.size - value) return false
            // Los números salen de SQLite como texto ASCII; solo hay que mirar textos y blobs.
            if (serial >= 12 && (value until value + length).any { record[it] < 0 }) return false
            value += length
        }
        return true
    }
}
