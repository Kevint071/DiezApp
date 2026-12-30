package com.diezapp.diezapp.data

private const val KEY = "resume_route"

/** Pasado esto, abrir la app es una visita nueva y no la vuelta de un selector. */
const val RESUME_MAX_AGE_SECONDS = 15 * 60

/**
 * La pantalla a la que volver si Android mata la app mientras el selector de archivos está
 * delante. Se guarda en la base para que el arranque siguiente la encuentre.
 */
class ResumeRoute(
    private val get: (String) -> String?,
    private val set: (String, String) -> Unit,
    private val now: () -> Double = { System.currentTimeMillis() / 1000.0 },
) {
    /** Antes de abrir el selector. */
    fun hold(route: String) = set(KEY, "${now()}|$route")

    /** Cuando el selector responde. */
    fun release() = set(KEY, "")

    /** La ruta a la que volver, si la hay; la olvida. */
    fun take(): String? {
        val stored = get(KEY)
        if (stored.isNullOrEmpty()) return null
        release()
        val savedAt = stored.substringBefore('|').toDoubleOrNull() ?: return null
        val age = now() - savedAt
        return stored.substringAfter('|', "").takeIf { age >= 0 && age <= RESUME_MAX_AGE_SECONDS }
    }
}
