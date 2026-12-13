package com.soultechnologies.soultermx.sleep

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.soultechnologies.soultermx.Diag
import java.util.concurrent.TimeUnit

/**
 * Item 15: the nightly consolidation runs through WorkManager instead of a raw JobScheduler job.
 *
 * WorkManager is the supported path on Android 10: it survives reboots, it respects doze, and it
 * tells us whether the last run succeeded. The job itself is unchanged, so this is a scheduling
 * change and not a behaviour change.
 */
class SleepWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result = runCatching {
        Sleep.consolidate()
        Result.success()
    }.getOrElse {
        Diag.log("Sleep", "فشل التجميع الليلي: ${it.message}")
        Result.retry()
    }

    companion object {
        private const val NAME = "soultermx-nightly"

        /** One run a day, only when the phone is charging, which is when he is not using it. */
        fun schedule(ctx: Context) {
            val request = PeriodicWorkRequestBuilder<SleepWorker>(1, TimeUnit.DAYS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresCharging(true)
                        .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
                        .build()
                )
                .build()
            runCatching {
                WorkManager.getInstance(ctx)
                    .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
            }
        }

        fun cancel(ctx: Context) {
            runCatching { WorkManager.getInstance(ctx).cancelUniqueWork(NAME) }
        }
    }
}
