package com.diezapp.diezapp

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.diezapp.diezapp.data.BackupStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** La copia automática, aunque la app esté cerrada. Si falla, la siguiente revisión lo vuelve a intentar. */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val summary = (applicationContext as DiezApp).container.runAutomaticBackup()
        if (summary?.status == BackupStatus.FAILED) Result.failure() else Result.success()
    }
}

/**
 * Revisa si toca copiar ahora, y cada hora aunque se cierre la app o se reinicie el teléfono. Cada hora
 * y no cada intervalo: así cambiar la frecuencia o copiar a mano no obliga a programar nada de nuevo.
 */
fun scheduleBackups(context: Context) {
    val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    val manager = WorkManager.getInstance(context)
    manager.enqueueUniqueWork(
        "backup_on_open",
        ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<BackupWorker>().setConstraints(online).build(),
    )
    manager.enqueueUniquePeriodicWork(
        "backup_hourly",
        ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.HOURS).setConstraints(online).build(),
    )
}
