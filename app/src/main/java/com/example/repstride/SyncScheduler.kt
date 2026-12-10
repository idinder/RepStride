package com.example.repstride

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/** Only the currently signed-in account can run cloud work. Room remains the durable queue. */
object SyncScheduler {
    internal const val PERIODIC = "repstride-cloud-periodic-v1"
    private var configuredOwner: String? = null
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    internal fun immediateName(owner: String) = "repstride-cloud-now:$owner"

    @Synchronized fun activate(context: Context) {
        val app = context.applicationContext
        val owner = ActiveProfile.key()
        WidgetRefresh.request(app)
        try {
            val wm = WorkManager.getInstance(app)
            if (configuredOwner != owner) {
                configuredOwner?.takeIf { it != "guest" }?.let { wm.cancelUniqueWork(immediateName(it)) }
                if (owner == "guest") {
                    wm.cancelUniqueWork(PERIODIC)
                } else {
                    val work = PeriodicWorkRequestBuilder<CloudSyncWorker>(6, TimeUnit.HOURS)
                        .setInitialDelay(6, TimeUnit.HOURS)
                        .setConstraints(online)
                        .setInputData(workDataOf(CloudSyncWorker.OWNER to owner))
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                        .build()
                    wm.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, work)
                }
                configuredOwner = owner
            }
            request(app, owner)
        } catch (_: Exception) {
            // A scheduling error must never turn a committed local save into a failed save.
            Log.w("RepStrideSync", "Could not schedule cloud sync; local data retained.")
        }
    }

    /** KEEP coalesces bursts of saves. A revision check and periodic work cover races at completion. */
    fun request(context: Context, owner: String): Boolean {
        if (!owner.startsWith("uid:") || ActiveProfile.key() != owner) return false
        return try {
            val work = OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(online)
                .setInputData(workDataOf(CloudSyncWorker.OWNER to owner))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(immediateName(owner), ExistingWorkPolicy.KEEP, work)
            true // request submitted; not a promise of completion
        } catch (_: Exception) {
            Log.w("RepStrideSync", "Could not enqueue cloud sync; local data retained.")
            false
        }
    }
}
