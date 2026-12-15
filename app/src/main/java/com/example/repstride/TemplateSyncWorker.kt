package com.example.repstride

import android.content.Context
import androidx.work.*
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.util.concurrent.TimeUnit

/** Independent work queue: template errors cannot block activity history sync. */
object TemplateSyncScheduler {
    fun request(context:Context,owner:String):Boolean {
        if(!owner.startsWith("uid:") || ActiveProfile.key()!=owner)return false
        return try{
            val work=OneTimeWorkRequestBuilder<TemplateSyncWorker>().setInputData(workDataOf("owner" to owner))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork("repstride-template-sync:$owner",ExistingWorkPolicy.APPEND_OR_REPLACE,work);true
        }catch(_:Exception){false}
    }
}
class TemplateSyncWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params){
    override suspend fun doWork():Result{
        val owner=inputData.getString("owner")?:return Result.failure()
        if(!owner.startsWith("uid:")||ActiveProfile.key()!=owner)return Result.success()
        val store=StrengthPlanStore(applicationContext,owner)
        return try{
            val r=withTimeout(5*60_000L){TemplateCloudSync(applicationContext).sync(owner)}
            if(ActiveProfile.key()!=owner)return Result.success()
            store.setCloudStatus(templateSyncStatus(r))
            if(r.pending)Result.retry()else Result.success()
        }catch(_:TimeoutCancellationException){store.setCloudStatus("Template sync timed out. Local plans retained; retrying.");Result.retry()}
        catch(e:CancellationException){throw e}
        catch(e:Exception){
            if(ActiveProfile.key()!=owner)return Result.success()
            val code=(e as? FirebaseFirestoreException)?.code
            store.setCloudStatus(if(code==FirebaseFirestoreException.Code.PERMISSION_DENIED)"Template sync denied. Publish the Phase 6 Firestore rules. Local plans retained." else "Template sync incomplete. Local plans retained. Sync again when online.")
            if(code in setOf(FirebaseFirestoreException.Code.UNAVAILABLE,FirebaseFirestoreException.Code.ABORTED,FirebaseFirestoreException.Code.DEADLINE_EXCEEDED))Result.retry()else Result.success()
        }
    }
}
internal fun templateSyncStatus(r:TemplateCloudSync.Result):String=when{
    r.conflicts>0 -> "${r.conflicts} template conflict(s). Both versions retained. Use Keep both to resolve."
    r.pending -> "Local changes retained; another sync is needed."
    else -> "Templates synced with server."
}
