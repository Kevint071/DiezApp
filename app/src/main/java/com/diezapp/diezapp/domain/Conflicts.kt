package com.diezapp.diezapp.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Conflict<T>(val existing: T, val imported: T)

@Serializable
data class ConflictSet<T>(
    val conflicts: List<Conflict<T>> = emptyList(),
    /** Lo nuevo de la importación, que espera a que se resuelvan los conflictos. */
    @SerialName("pending_add") val pendingAdd: List<T> = emptyList(),
)

fun calculationsDiffer(a: Calculation, b: Calculation): Boolean =
    a.amount != b.amount || a.envio21 != b.envio21 || a.restante != b.restante ||
        a.fondoLocal != b.fondoLocal || a.sostenimiento != b.sostenimiento ||
        a.fundPercentage != b.fundPercentage

fun notesDiffer(a: Note, b: Note): Boolean =
    a.title != b.title || a.content != b.content || a.format != b.format

/** Separa lo importado en conflictos (mismo id, distinto contenido) y nuevos. */
fun <T> planMerge(
    existing: List<T>,
    imported: List<T>,
    id: (T) -> String,
    differ: (T, T) -> Boolean,
): ConflictSet<T> {
    val byId = existing.associateBy(id)
    val conflicts = mutableListOf<Conflict<T>>()
    val toAdd = mutableListOf<T>()
    for (item in imported) {
        val current = id(item).takeIf { it.isNotEmpty() }?.let(byId::get)
        if (current == null) toAdd += item
        else if (differ(current, item)) conflicts += Conflict(current, item)
    }
    return ConflictSet(conflicts, toAdd)
}

/**
 * Aplica solo los conflictos [resolved] (índices), tomando la versión importada en [useImported].
 * Devuelve la lista nueva y lo que queda pendiente; lo nuevo entra cuando no queda ninguno.
 */
fun <T> applyResolutions(
    existing: List<T>,
    pending: ConflictSet<T>,
    resolved: Set<Int>,
    useImported: Set<Int>,
    id: (T) -> String,
): Pair<List<T>, ConflictSet<T>> {
    val replacements = pending.conflicts
        .filterIndexed { index, _ -> index in resolved && index in useImported }
        .associate { id(it.existing) to it.imported }
    val items = existing.map { replacements[id(it)] ?: it }
    val unresolved = pending.conflicts.filterIndexed { index, _ -> index !in resolved }
    return if (unresolved.isEmpty()) {
        items + pending.pendingAdd to ConflictSet()
    } else {
        items to pending.copy(conflicts = unresolved)
    }
}
