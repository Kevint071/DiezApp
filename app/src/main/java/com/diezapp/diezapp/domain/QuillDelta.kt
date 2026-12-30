package com.diezapp.diezapp.domain

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlin.math.min

/*
 * El Delta de Quill, como en `dart_quill_delta`: una nota es una lista de inserts y un cambio
 * mezcla inserts, retains y deletes. Las posiciones son UTF-16 y cada incrustado ocupa 1.
 */

val NoAttributes = JsonObject(emptyMap())

/** El carácter que ocupa un incrustado en [Delta.text]. */
const val EMBED = '\uFFFC'

sealed interface Op {
    val length: Int
    val attributes: JsonObject

    data class Insert(val data: JsonElement, override val attributes: JsonObject = NoAttributes) : Op {
        /** null si es un incrustado. */
        val text: String? get() = (data as? JsonPrimitive)?.takeIf { it.isString }?.content
        override val length get() = text?.length ?: 1
    }

    data class Retain(override val length: Int, override val attributes: JsonObject = NoAttributes) : Op

    data class Delete(override val length: Int) : Op {
        override val attributes get() = NoAttributes
    }
}

/** Un null en [b] quita el atributo. Conserva el orden de claves, como Dart. */
private fun composeAttributes(a: JsonObject, b: JsonObject, keepNull: Boolean): JsonObject {
    val result = LinkedHashMap<String, JsonElement>(a)
    result.putAll(b)
    if (!keepNull) result.values.removeAll { it == JsonNull }
    return JsonObject(result)
}

private fun invertAttributes(change: JsonObject, base: JsonObject): JsonObject {
    val result = LinkedHashMap<String, JsonElement>()
    for ((key, value) in base) if (key in change && change[key] != value) result[key] = value
    for ((key, value) in change) if (key !in base && value != JsonNull) result[key] = JsonNull
    return JsonObject(result)
}

/** Recorre las operaciones partiéndolas donde haga falta. Al acabarse, da retains. */
private class Cursor(private val ops: List<Op>) {
    private var index = 0
    private var offset = 0

    val peek get() = ops.getOrNull(index)
    val hasNext get() = index < ops.size
    val peekLength get() = peek?.let { it.length - offset } ?: Int.MAX_VALUE

    fun next(max: Int = Int.MAX_VALUE): Op {
        val op = peek ?: return Op.Retain(max)
        val from = offset
        val take = min(max, op.length - offset)
        offset += take
        if (offset == op.length) {
            index++
            offset = 0
        }
        return when (op) {
            is Op.Insert -> {
                val text = op.text ?: return op
                Op.Insert(JsonPrimitive(text.substring(from, from + take)), op.attributes)
            }
            is Op.Retain -> Op.Retain(take, op.attributes)
            is Op.Delete -> Op.Delete(take)
        }
    }
}

/** Se construye encadenando retain/insert/delete; una vez construido no se vuelve a tocar. */
class Delta {
    private val list = ArrayList<Op>()
    val ops: List<Op> get() = list
    val length get() = list.sumOf { it.length }

    /** El documento como texto, con [EMBED] donde hay un incrustado. */
    val text: String
        get() = list.joinToString("") { (it as? Op.Insert)?.text ?: EMBED.toString() }

    fun retain(length: Int, attributes: JsonObject = NoAttributes) = push(Op.Retain(length, attributes))

    fun insert(text: String, attributes: JsonObject = NoAttributes) =
        push(Op.Insert(JsonPrimitive(text), attributes))

    fun embed(data: JsonObject) = push(Op.Insert(data))

    fun delete(length: Int) = push(Op.Delete(length))

    /** Añade juntando con la operación anterior cuando se puede: es la forma canónica. */
    fun push(op: Op): Delta {
        if (op.length <= 0) return this
        val last = list.lastOrNull()
        when {
            last is Op.Delete && op is Op.Delete -> list[list.lastIndex] = Op.Delete(last.length + op.length)
            // Un insert va siempre antes del delete.
            last is Op.Delete && op is Op.Insert -> list.add(list.lastIndex, op)
            last is Op.Insert && op is Op.Insert && last.attributes == op.attributes &&
                last.text != null && op.text != null ->
                list[list.lastIndex] = Op.Insert(JsonPrimitive(last.text + op.text), last.attributes)
            last is Op.Retain && op is Op.Retain && last.attributes == op.attributes ->
                list[list.lastIndex] = Op.Retain(last.length + op.length, last.attributes)
            else -> list.add(op)
        }
        return this
    }

    private fun trim(): Delta {
        val last = list.lastOrNull()
        if (last is Op.Retain && last.attributes.isEmpty()) list.removeAt(list.lastIndex)
        return this
    }

    fun compose(other: Delta): Delta {
        val result = Delta()
        val a = Cursor(list)
        val b = Cursor(other.list)
        while (a.hasNext || b.hasNext) {
            if (b.peek is Op.Insert) {
                result.push(b.next())
            } else if (a.peek is Op.Delete) {
                result.push(a.next())
            } else {
                val length = min(a.peekLength, b.peekLength)
                val mine = a.next(length)
                val theirs = b.next(length)
                if (theirs is Op.Retain) {
                    result.push(
                        if (mine is Op.Insert) {
                            Op.Insert(mine.data, composeAttributes(mine.attributes, theirs.attributes, false))
                        } else {
                            Op.Retain(length, composeAttributes(mine.attributes, theirs.attributes, true))
                        },
                    )
                } else if (mine is Op.Retain) {
                    result.push(theirs)
                }
            }
        }
        return result.trim()
    }

    /** El cambio que deshace este, sabiendo que se aplicó sobre [base]. */
    fun invert(base: Delta): Delta {
        val inverted = Delta()
        var index = 0
        for (op in list) {
            if (op is Op.Insert) {
                inverted.delete(op.length)
                continue
            }
            if (op is Op.Retain && op.attributes.isEmpty()) {
                inverted.retain(op.length)
            } else {
                for (old in base.slice(index, index + op.length).list) {
                    if (op is Op.Delete) {
                        inverted.push(old)
                    } else {
                        inverted.retain(old.length, invertAttributes(op.attributes, old.attributes))
                    }
                }
            }
            index += op.length
        }
        return inverted.trim()
    }

    fun slice(start: Int, end: Int = length): Delta {
        val result = Delta()
        val cursor = Cursor(list)
        var index = 0
        while (index < end && cursor.hasNext) {
            val op = if (index < start) {
                cursor.next(start - index)
            } else {
                cursor.next(end - index).also { result.push(it) }
            }
            index += op.length
        }
        return result
    }

    /** Solo para documentos (todo inserts). */
    fun toJson(): JsonArray = buildJsonArray {
        for (op in list.filterIsInstance<Op.Insert>()) {
            add(
                buildJsonObject {
                    put("insert", op.data)
                    if (op.attributes.isNotEmpty()) put("attributes", op.attributes)
                },
            )
        }
    }

    override fun equals(other: Any?) = other is Delta && list == other.list
    override fun hashCode() = list.hashCode()
    override fun toString() = list.joinToString("\n")

    companion object {
        /** Lo que no sea un insert de texto o de un incrustado se descarta. */
        fun fromJson(json: JsonArray): Delta {
            val delta = Delta()
            for (element in json) {
                val op = element as? JsonObject ?: continue
                val data = op["insert"]
                if (data !is JsonObject && (data as? JsonPrimitive)?.isString != true) continue
                val attributes = (op["attributes"] as? JsonObject).orEmpty().filterValues { it != JsonNull }
                delta.push(Op.Insert(data, JsonObject(attributes)))
            }
            return delta
        }
    }
}
