package com.example.repstride

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** One server-confirmed, idempotent sync pass, invoked by CloudSyncWorker. */
class CloudActivitySync(context: Context) {
    private val app = context.applicationContext
    data class Result(val uploaded: Int, val downloadedChanges: Int)

    suspend fun sync(owner: String): Result = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            require(owner.startsWith("uid:") && owner.length > 4)
            ActiveProfile.requireCurrent(owner)
            // Complete the local legacy migration before considering cloud records.
            StorageManager(app, owner).prepareHistory()
            val local = CloudLocalStore(RepStrideDatabase.get(app), owner)
            val firestore = FirebaseFirestore.getInstance()
            val collection = firestore.collection("users").document(owner.removePrefix("uid:")).collection("activities")
            val remote = linkedMapOf<String, CloudActivity>()
            var cursor: DocumentSnapshot? = null
            var pageSize: Int
            do {
                ActiveProfile.requireCurrent(owner)
                var query = collection.orderBy(FieldPath.documentId()).limit(200)
                cursor?.let { query = query.startAfter(it) }
                val page = query.get(Source.SERVER).awaitCloud()
                check(!page.metadata.isFromCache && !page.metadata.hasPendingWrites()) { "Server data not confirmed." }
                for (doc in page.documents) {
                    remote[doc.id] = CloudActivity.parse(doc.id, requireNotNull(doc.data))
                }
                cursor = page.documents.lastOrNull()
                pageSize = page.size()
            } while (pageSize == 200)

            ActiveProfile.requireCurrent(owner)
            var downloaded = local.merge(remote.values.toList())
            var uploaded = 0
            val (rows, deletions) = local.snapshot()
            // A deletion overrides an earlier live record. Upload only missing records or new tombstones.
            val candidates = deletions.map { CloudActivity(it.recordId, null) } +
                rows.map { CloudActivity(it.recordId, CloudLocalStore.decode(it)) }
            for (item in candidates) {
                currentCoroutineContext().ensureActive()
                ActiveProfile.requireCurrent(owner)
                val known = remote[item.id]
                if (known == item || (known?.deleted == true)) continue
                val ref = collection.document(item.id)
                // The transaction rechecks the server even if another device changed it after our pull.
                val outcome = firestore.runTransaction { tx ->
                    ActiveProfile.requireCurrent(owner)
                    val doc = tx.get(ref)
                    val current = if (doc.exists()) CloudActivity.parse(doc.id, requireNotNull(doc.data)) else null
                    when {
                        current?.deleted == true -> WriteOutcome(current, false)
                        item.deleted -> { tx.set(ref, item.fields()); WriteOutcome(item, true) }
                        current == null -> { tx.set(ref, item.fields()); WriteOutcome(item, true) }
                        current == item -> WriteOutcome(requireNotNull(current), false)
                        else -> when (RunRevision.relation(requireNotNull(item.record), requireNotNull(current.record))) {
                            RevisionLineage.Relation.LOCAL_NEWER -> { tx.set(ref, item.fields()); WriteOutcome(item, true) }
                            RevisionLineage.Relation.REMOTE_NEWER, RevisionLineage.Relation.SAME -> WriteOutcome(current, false)
                            RevisionLineage.Relation.CONFLICT -> throw ActivityRevisionConflict()
                        }
                    }
                }.awaitCloud()
                ActiveProfile.requireCurrent(owner)
                if (outcome.written) uploaded++
                downloaded += local.merge(listOf(outcome.item))
            }
            ActiveProfile.requireCurrent(owner)
            Result(uploaded, downloaded)
        }
    }

    private data class WriteOutcome(val item: CloudActivity, val written: Boolean)
    companion object { private val syncMutex = Mutex() }
}

/** Bounded wait; cancellation never discards local data. A late server commit is safe to retry by ID. */
private suspend fun <T> Task<T>.awaitCloud(): T = withTimeout(30_000L) {
    suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { task ->
            if (!continuation.isActive) return@addOnCompleteListener
            when {
                task.isCanceled -> continuation.cancel()
                task.isSuccessful -> continuation.resume(task.result)
                else -> continuation.resumeWithException(task.exception ?: IllegalStateException("Cloud request failed."))
            }
        }
    }
}
