package com.ascend.app.cloud

import android.content.Context
import androidx.work.*
import com.ascend.app.AscendApplication
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/** Pass no player data to WorkManager. Read the latest local snapshot only after reconnect. */
class ProgressWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as AscendApplication
        return try {
            app.repository.backupCurrentProgress()
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val reconnect = failure.message.orEmpty().contains("GOOGLE_SESSION_REQUIRED")
            if (reconnect || runAttemptCount >= 5) {
                app.cloudProgress.reportUploadIssue(reconnect)
                Result.failure()
            } else Result.retry()
        }
    }

    companion object {
        const val WORK = "ascend_progress_upload"
        fun request(delaySeconds: Long = 3) = OneTimeWorkRequestBuilder<ProgressWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request())
        }
    }
}
