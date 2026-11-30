package com.papiroscan.app.core.sync

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.papiroscan.app.core.security.KeystoreSecret
import com.papiroscan.app.core.settings.SettingsRepository
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Respaldo automático semanal, cifrado con la contraseña que el usuario eligió.
 * Solo corre con el teléfono cargando, batería no baja y (si va a WebDAV) con wifi: no gasta batería
 * ni datos. Destino: la carpeta elegida en Ajustes (o el WebDAV si no hay carpeta).
 */
class AutoBackupWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = SettingsRepository(applicationContext)
        val s = repo.settingsFlow.first()
        if (!s.autoBackupEnabled) return Result.success()
        val pass = KeystoreSecret.decrypt(s.autoBackupPasswordEnc) ?: return Result.failure()
        val sync = CloudAndBackupSyncManager(applicationContext)
        val r = when {
            s.safSyncTreeUri.isNotBlank() -> sync.syncToSafFolder(s.safSyncTreeUri, pass)
            // Modo "sin internet": nunca se sube nada a la red, ni siquiera en automático.
            s.webdavUrl.isNotBlank() && s.offlineOnlyMode -> return Result.success()
            s.webdavUrl.isNotBlank() -> sync.uploadBackupToWebdav(s.webdavUrl, s.webdavUsername, s.webdavPassword, pass, false, true)
            else -> return Result.failure()
        }
        return if (r.isSuccess) {
            repo.setLastSyncAt(System.currentTimeMillis())
            Result.success()
        } else {
            Log.w("AutoBackup", "Falló: ${r.exceptionOrNull()?.message}")
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val NAME = "papiroscan_auto_backup"

        /** Programa o cancela el respaldo según los ajustes. Seguro de llamar muchas veces. */
        fun schedule(context: Context, enabled: Boolean, usesNetwork: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) { wm.cancelUniqueWork(NAME); return }
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .setRequiresBatteryNotLow(true)
                .setRequiresStorageNotLow(true)
                .setRequiredNetworkType(if (usesNetwork) NetworkType.UNMETERED else NetworkType.NOT_REQUIRED)
                .build()
            val req = PeriodicWorkRequestBuilder<AutoBackupWorker>(7, TimeUnit.DAYS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}
