package com.diezapp.diezapp

import android.app.Application
import com.diezapp.diezapp.data.AppDatabase
import com.diezapp.diezapp.data.BackupHistoryRepository
import com.diezapp.diezapp.data.BackupRunner
import com.diezapp.diezapp.data.CalculationRepository
import com.diezapp.diezapp.data.ConflictStore
import com.diezapp.diezapp.data.DriveAccountRepository
import com.diezapp.diezapp.data.DriveApi
import com.diezapp.diezapp.data.DriveLink
import com.diezapp.diezapp.data.HttpSend
import com.diezapp.diezapp.data.NoteRepository
import com.diezapp.diezapp.data.ResumeRoute
import com.diezapp.diezapp.data.SettingsRepository
import com.diezapp.diezapp.data.backupLoop
import com.diezapp.diezapp.data.freshToken
import com.diezapp.diezapp.data.httpSend
import com.diezapp.diezapp.data.secondsUntilBackup
import com.diezapp.diezapp.data.snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/** `dependencies.py`, a mano. Crece según lo pidan las pantallas. */
class AppContainer(
    databaseFile: File,
    cacheDirectory: File = databaseFile.absoluteFile.parentFile!!,
    send: HttpSend = ::httpSend,
) {
    val database = AppDatabase(databaseFile)
    val settings = SettingsRepository(database)
    val resumeRoute = ResumeRoute(database::getSetting, database::setSetting)
    val calculations = CalculationRepository(database)
    val notes = NoteRepository(database)
    val calculationConflicts = ConflictStore.calculations(database)
    val noteConflicts = ConflictStore.notes(database)

    val driveAccounts = DriveAccountRepository(database)
    val backupHistory = BackupHistoryRepository(database)
    val driveApi = DriveApi(send)
    val driveLink = DriveLink(driveAccounts::count, { email, access, refresh, expiresIn ->
        driveAccounts.add(email, access, refresh, expiresIn)
    })
    val driveBackup = BackupRunner(
        listAccounts = driveAccounts::list,
        snapshot = { database.snapshot(cacheDirectory) },
        token = { freshToken(it, driveAccounts, driveApi) },
        upload = { token, folderId, file -> driveApi.upload(token, folderId, file, file.name) },
        writeHistory = backupHistory::save,
        saveSuccessAt = { settings.lastBackupAt = it },
    )

    /** Para lo que sigue aunque se salga de la pantalla: copias y descargas. */
    val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var schedulerStarted = false

    /** Una sola vez por proceso: dos programadores subirían cada copia dos veces. */
    @Synchronized
    fun startBackupScheduler() {
        if (schedulerStarted) return
        schedulerStarted = true
        background.launch {
            backupLoop(
                remaining = { secondsUntilBackup(settings.backupIntervalSeconds, settings.lastBackupAt) },
                backup = { driveBackup.run() },
            )
        }
    }
}

class DiezApp : Application() {
    /** Perezoso: si la base está dañada lanza aquí, y la pantalla lo muestra. */
    val container by lazy { AppContainer(getDatabasePath("app.db"), cacheDir) }
}
