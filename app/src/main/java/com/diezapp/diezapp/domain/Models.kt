package com.diezapp.diezapp.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray

@Serializable
data class Calculation(
    val id: String,
    @SerialName("created_at") val createdAt: String,
    val amount: Double,
    @SerialName("envio_21") val envio21: Double,
    val restante: Double,
    @SerialName("fondo_local") val fondoLocal: Double,
    val sostenimiento: Double,
    @SerialName("fund_percentage") val fundPercentage: Int,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class Note(
    val id: String,
    val title: String,
    val content: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String? = null,
    /** Cuerpo enriquecido (Delta en JSON, ver Delta.kt); null si es texto plano. */
    val format: String? = null,
    /** Clave del color de la tarjeta; null es la tarjeta normal. */
    val color: String? = null,
)

/** Lo que enseña la lista de una nota, sin su texto entero. */
data class NoteCard(
    val id: String,
    val title: String,
    /** Null si aún no se ha calculado desde el último cambio. */
    val preview: String?,
    val createdAt: String,
    val updatedAt: String?,
    val color: String?,
)

data class AppSettings(val themeMode: String = "light", val fundPercentage: Int = 1)

data class DriveAccount(
    val id: String,
    val email: String,
    val label: String,
    val folderId: String?,
    val folderName: String?,
    val accessToken: String,
    val refreshToken: String,
    val tokenExpiryAt: String,
    val createdAt: String,
) {
    // Los tokens no deben acabar en un log.
    override fun toString() = "DriveAccount(id=$id)"
}

data class BackupHistoryEntry(
    val id: String,
    val startedAt: String,
    val finishedAt: String,
    val status: String,
    val details: JsonArray,
)
