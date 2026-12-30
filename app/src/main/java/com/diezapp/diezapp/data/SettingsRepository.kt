package com.diezapp.diezapp.data

import android.database.sqlite.SQLiteException
import com.diezapp.diezapp.domain.AppSettings
import com.diezapp.diezapp.domain.parseDateTime
import com.diezapp.diezapp.domain.toLocalIso
import java.time.OffsetDateTime

private const val THEME_MODE = "theme_mode"
private const val FUND_PERCENTAGE = "fund_percentage"
private const val BACKUP_INTERVAL = "backup_interval_seconds"
private const val LAST_BACKUP = "last_backup_success_at"
private const val DEFAULT_BACKUP_INTERVAL = 20 * 3600

/** Las preferencias y la frecuencia del respaldo, en la tabla `settings`. */
class SettingsRepository(private val db: AppDatabase) {
    fun load(): AppSettings {
        val defaults = AppSettings()
        return try {
            AppSettings(
                themeMode = db.getSetting(THEME_MODE) ?: defaults.themeMode,
                fundPercentage = db.getSetting(FUND_PERCENTAGE)?.toIntOrNull()
                    ?: defaults.fundPercentage,
            )
        } catch (_: SQLiteException) {
            defaults
        }
    }

    fun save(settings: AppSettings) {
        db.setSetting(THEME_MODE, settings.themeMode)
        db.setSetting(FUND_PERCENTAGE, settings.fundPercentage.toString())
    }

    var backupIntervalSeconds: Int
        get() = db.getSetting(BACKUP_INTERVAL)?.toIntOrNull() ?: DEFAULT_BACKUP_INTERVAL
        set(value) = db.setSetting(BACKUP_INTERVAL, value.toString())

    var lastBackupAt: OffsetDateTime?
        get() = db.getSetting(LAST_BACKUP)?.let(::parseDateTime)
        set(value) = db.setSetting(LAST_BACKUP, value?.toLocalIso().orEmpty())
}
