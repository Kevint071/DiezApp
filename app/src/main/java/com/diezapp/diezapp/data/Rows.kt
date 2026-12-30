package com.diezapp.diezapp.data

import android.content.ContentValues
import android.database.Cursor
import androidx.core.database.getStringOrNull
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.Note
import com.diezapp.diezapp.domain.NoteCard
import java.util.UUID

// Las columnas de la base y de las copias .db. El orden es el que leen toCalculation(), toNote() y toNoteCard().
internal val CALCULATION_COLUMNS = listOf(
    "id", "created_at", "amount", "envio_21", "restante",
    "fondo_local", "sostenimiento", "fund_percentage", "updated_at",
)
internal val NOTE_COLUMNS =
    listOf("id", "title", "content", "created_at", "updated_at", "format", "color")
internal val NOTE_CARD_COLUMNS = listOf("id", "title", "preview", "created_at", "updated_at", "color")

private fun Cursor.text(column: Int) = getStringOrNull(column).orEmpty()

/** Una fila sin id (copias muy viejas) recibe uno: dos ids vacíos chocarían al guardar. */
private fun Cursor.id() = getStringOrNull(0) ?: UUID.randomUUID().toString()

internal fun Cursor.toCalculation() = Calculation(
    id = id(),
    createdAt = text(1),
    amount = getDouble(2),
    envio21 = getDouble(3),
    restante = getDouble(4),
    fondoLocal = getDouble(5),
    sostenimiento = getDouble(6),
    fundPercentage = getInt(7),
    updatedAt = getStringOrNull(8),
)

internal fun Cursor.toNote() = Note(
    id = id(),
    title = text(1),
    content = text(2),
    createdAt = text(3),
    updatedAt = getStringOrNull(4),
    format = getStringOrNull(5),
    color = getStringOrNull(6),
)

internal fun Cursor.toNoteCard() = NoteCard(
    id = id(),
    title = text(1),
    preview = getStringOrNull(2),
    createdAt = text(3),
    updatedAt = getStringOrNull(4),
    color = getStringOrNull(5),
)

internal fun Calculation.toValues() = ContentValues().apply {
    put("id", id)
    put("created_at", createdAt)
    put("amount", amount)
    put("envio_21", envio21)
    put("restante", restante)
    put("fondo_local", fondoLocal)
    put("sostenimiento", sostenimiento)
    put("fund_percentage", fundPercentage)
    put("updated_at", updatedAt)
}

internal fun Note.toValues() = ContentValues().apply {
    put("id", id)
    put("title", title)
    put("content", content)
    put("created_at", createdAt)
    put("updated_at", updatedAt)
    put("format", format)
    put("color", color)
}
