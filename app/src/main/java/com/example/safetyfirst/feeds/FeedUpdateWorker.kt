package com.example.safetyfirst.feeds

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
import com.example.safetyfirst.data.EventStore
import com.example.safetyfirst.ui.AppPrefs
import java.util.concurrent.TimeUnit

/**
 * Background job that keeps the feeds fresh. Android's WorkManager runs it on the
 * chosen interval (even when the app is closed), only when there is a network, and
 * retries with backoff if a download fails.
 */
class FeedUpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        EventStore.get(applicationContext).prune()
        val ok = FeedRepository.refresh(applicationContext)
        return if (ok || runAttemptCount >= 3) Result.success() else Result.retry()
    }

    companion object {
        private const val PERIODIC = "feed-refresh"
        private const val NOW = "feed-refresh-now"

        private val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        /** (Re)schedules the periodic refresh using the interval from Settings. */
        fun schedule(context: Context, replace: Boolean = false) {
            val hours = AppPrefs.getRefreshHours(context).toLong()
            val request = PeriodicWorkRequestBuilder<FeedUpdateWorker>(hours, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC,
                if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        /** Runs a refresh right away (e.g. the first time the app starts). */
        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<FeedUpdateWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, request)
        }
    }
}
