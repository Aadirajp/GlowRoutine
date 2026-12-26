package com.glowroutine.app.data.drive

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.glowroutine.app.data.local.GlowDatabaseHelper
import com.glowroutine.app.data.local.PreferencesManager

class DriveSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db = GlowDatabaseHelper(applicationContext)
        val prefs = PreferencesManager(applicationContext)
        val driveClient = DriveApiClient(applicationContext)

        val account = driveClient.getSignedInAccount() ?: return Result.success()
        val androidAccount = account.account ?: return Result.success()
        if (!driveClient.hasDrivePermission(account)) return Result.success()

        return when (val tokenRes = driveClient.getAccessToken(androidAccount)) {
            is DriveResult.Success -> {
                val pending = db.getPendingPhotos().map { it.localPath to it.date }
                val syncRes = driveClient.syncHistoryAndPhotos(
                    token = tokenRes.data,
                    localRecords = db.getAllRecords(),
                    pendingPhotos = pending,
                    onPhotoUploaded = { path, fileId -> db.markPhotoUploaded(path, fileId) },
                    onRemoteMerged = { remote -> db.mergeRemoteRecords(remote) },
                )
                when (syncRes) {
                    is DriveResult.Success -> {
                        prefs.setLastDriveSyncMs(System.currentTimeMillis())
                        Result.success()
                    }
                    is DriveResult.Error -> Result.retry()
                    is DriveResult.NeedsConsent -> Result.success()
                }
            }
            is DriveResult.NeedsConsent -> Result.success()
            is DriveResult.Error -> Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "glow_drive_sync"

        fun enqueueSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<DriveSyncWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                req,
            )
        }
    }
}
