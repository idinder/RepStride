package com.example.repstride

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

class CloudSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val owner = inputData.getString(OWNER) ?: return Result.failure()
        if (!owner.startsWith("uid:") || ActiveProfile.key() != owner) return Result.success()
        // Serialise manual requests, periodic work and immediate work, including journal acknowledgement.
        return mutex.withLock {
            if (ActiveProfile.key() != owner) return@withLock Result.success()
            val journal = SyncJournal(RepStrideDatabase.get(applicationContext), owner)
            try {
                val generation = journal.begin()
                withTimeout(8 * 60_000L) { CloudActivitySync(applicationContext).sync(owner) }
                if (ActiveProfile.key() != owner) return@withLock Result.success()
                val moreChanges = journal.complete(generation)
                if (moreChanges) Result.retry() else Result.success()
            } catch (_: TimeoutCancellationException) {
                failure(journal, owner, "Sync timed out. Local data retained.", true)
            } catch (e: CancellationException) {
                throw e // WorkManager can stop work when network disappears.
            } catch (e: Exception) {
                val code = (e as? FirebaseFirestoreException)?.code
                val retry = e is FirebaseNetworkException || code in setOf(
                    FirebaseFirestoreException.Code.UNAVAILABLE,
                    FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
                    FirebaseFirestoreException.Code.ABORTED,
                    FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED,
                    FirebaseFirestoreException.Code.INTERNAL,
                    FirebaseFirestoreException.Code.UNKNOWN,
                    FirebaseFirestoreException.Code.CANCELLED
                )
                val conflict = generateSequence<Throwable>(e) { it.cause?.takeUnless { c -> c === it } }.take(12).any { it is ActivityRevisionConflict }
                val message = if (conflict) "Conflicting edits on two devices. Both copies retained; sync paused. Do not delete either copy." else when (code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Sync denied. Check Firestore rules and sign-in."
                    FirebaseFirestoreException.Code.UNAUTHENTICATED -> "Sign in again to sync."
                    FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> "Cloud quota or rate limit reached. Will retry."
                    else -> if (retry) "Temporary sync failure. Will retry online." else "Sync incomplete. Check configuration or retry manually."
                }
                failure(journal, owner, message, retry && !conflict)
            } finally {
                WidgetRefresh.request(applicationContext)
            }
        }
    }

    private suspend fun failure(journal: SyncJournal, owner: String, message: String, retry: Boolean): Result {
        if (ActiveProfile.key() != owner) return Result.success()
        try { journal.failed(message) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { return Result.retry() }
        return if (retry) Result.retry() else Result.failure()
    }

    companion object {
        const val OWNER = "owner"
        private val mutex = Mutex()
    }
}
