package com.diezapp.diezapp.data

import android.content.ContentValues
import androidx.core.database.getStringOrNull
import com.diezapp.diezapp.domain.BackupHistoryEntry
import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.domain.parseJsonOrNull
import com.diezapp.diezapp.domain.toLocalIso
import kotlinx.serialization.json.JsonArray
import java.time.OffsetDateTime
import java.util.UUID

private fun newId() = UUID.randomUUID().toString().replace("-", "")

private fun expiresAt(seconds: Int) = OffsetDateTime.now().plusSeconds(seconds.toLong()).toLocalIso()

class DriveAccountRepository(private val db: AppDatabase) {
    fun list(): List<DriveAccount> = db.sql.select(
        "SELECT id, google_account_email, display_label, folder_id, folder_name, " +
            "access_token, refresh_token, token_expiry_at, created_at " +
            "FROM gdrive_accounts ORDER BY created_at",
    ) {
        DriveAccount(
            id = it.getString(0),
            email = it.getStringOrNull(1).orEmpty(),
            label = it.getStringOrNull(2).orEmpty(),
            folderId = it.getStringOrNull(3),
            folderName = it.getStringOrNull(4),
            accessToken = it.getStringOrNull(5).orEmpty(),
            refreshToken = it.getStringOrNull(6).orEmpty(),
            tokenExpiryAt = it.getStringOrNull(7).orEmpty(),
            createdAt = it.getStringOrNull(8).orEmpty(),
        )
    }

    fun count(): Int = list().size

    fun add(email: String, accessToken: String, refreshToken: String, expiresIn: Int): String {
        val id = newId()
        db.sql.insertOrThrow(
            "gdrive_accounts",
            null,
            ContentValues().apply {
                put("id", id)
                put("google_account_email", email)
                put("display_label", email)
                put("access_token", accessToken)
                put("refresh_token", refreshToken)
                put("token_expiry_at", expiresAt(expiresIn))
                put("created_at", OffsetDateTime.now().toLocalIso())
            },
        )
        return id
    }

    fun updateTokens(id: String, accessToken: String, refreshToken: String, expiresIn: Int) {
        val values = ContentValues().apply {
            put("access_token", accessToken)
            put("token_expiry_at", expiresAt(expiresIn))
            // Google solo manda refresh_token la primera vez: uno vacío no borra el guardado.
            if (refreshToken.isNotEmpty()) put("refresh_token", refreshToken)
        }
        db.sql.update("gdrive_accounts", values, "id = ?", arrayOf(id))
    }

    fun remove(id: String) {
        db.sql.delete("gdrive_accounts", "id = ?", arrayOf(id))
    }

    fun setFolder(id: String, folderId: String?, folderName: String?) {
        val values = ContentValues().apply {
            put("folder_id", folderId)
            put("folder_name", folderName)
        }
        db.sql.update("gdrive_accounts", values, "id = ?", arrayOf(id))
    }
}

class BackupHistoryRepository(private val db: AppDatabase) {
    fun save(startedAt: OffsetDateTime, finishedAt: OffsetDateTime, status: String, details: JsonArray) {
        db.sql.insertOrThrow(
            "backup_history",
            null,
            ContentValues().apply {
                put("id", newId())
                put("started_at", startedAt.toLocalIso())
                put("finished_at", finishedAt.toLocalIso())
                put("status", status)
                put("details", details.toString())
            },
        )
    }

    fun list(limit: Int = 20): List<BackupHistoryEntry> = db.sql.select(
        "SELECT id, started_at, finished_at, status, details " +
            "FROM backup_history ORDER BY started_at DESC LIMIT $limit",
    ) {
        BackupHistoryEntry(
            id = it.getString(0),
            startedAt = it.getStringOrNull(1).orEmpty(),
            finishedAt = it.getStringOrNull(2).orEmpty(),
            status = it.getStringOrNull(3).orEmpty(),
            details = it.getStringOrNull(4)?.let(::parseJsonOrNull) as? JsonArray
                ?: JsonArray(emptyList()),
        )
    }
}
