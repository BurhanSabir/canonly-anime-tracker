package com.canonly.app.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.canonly.app.data.CanonlyContainer

class WatchlistSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        CanonlyContainer.init(applicationContext)
        val coordinator = CanonlyContainer.syncCoordinator ?: return Result.success()
        return when (coordinator.uploadPendingEntries()) {
            UploadOutcome.SUCCESS -> Result.success()
            UploadOutcome.RETRY -> if (runAttemptCount < 6) Result.retry() else Result.failure()
        }
    }
}
