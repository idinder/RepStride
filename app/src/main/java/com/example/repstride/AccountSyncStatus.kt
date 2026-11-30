package com.example.repstride

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.text.DateFormat
import java.util.Date

/** Read-only view of the Room journal and actual WorkManager states for this profile. */
class AccountSyncStatus(context: Context, private val owner: String) {
    private val app = context.applicationContext
    private val dao = RepStrideDatabase.get(app).activities()
    private val work = WorkManager.getInstance(app)
    init { require(owner.startsWith("uid:") && owner.length > 4) }

    data class Snapshot(val state: LocalSyncState?, val count: Int, val work: SyncStatusPolicy.Work) {
        val policy get() = SyncStatusPolicy.evaluate(state != null, state?.pending != false,
            state?.lastSuccessAt ?: 0L, state?.lastError, work)

        fun description(): String {
            val last = state?.lastSuccessAt?.takeIf { it > 0L }?.let {
                DateFormat.getDateTimeInstance().format(Date(it))
            } ?: "Not yet completed"
            return buildString {
                append(policy.headline)
                append("\nActivities stored on this device: $count")
                append("\nLast successful sync: $last")
                if (state == null || state.pending) append("\nLocal changes may not yet be backed up.")
                state?.lastError?.let { append("\n$it") }
                append("\nAutomatic sync when online. Status reflects the last completed pass, not live cloud contents.")
            }
        }
    }

    fun observe(): Flow<Snapshot> = combine(
        dao.observeSyncState(owner), dao.observeActivityChanges(owner),
        work.getWorkInfosForUniqueWorkFlow(SyncScheduler.immediateName(owner)),
        work.getWorkInfosForUniqueWorkFlow(SyncScheduler.PERIODIC)
    ) { state, count, immediate, periodic ->
        // A periodic request is normally ENQUEUED for hours; only RUNNING is relevant.
        // Its state alone is not an acknowledgement of local changes.
        val workState = when {
            (immediate + periodic).any { it.state == WorkInfo.State.RUNNING } -> SyncStatusPolicy.Work.RUNNING
            immediate.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED } -> SyncStatusPolicy.Work.QUEUED
            else -> SyncStatusPolicy.Work.IDLE
        }
        Snapshot(state, count, workState)
    }
}
