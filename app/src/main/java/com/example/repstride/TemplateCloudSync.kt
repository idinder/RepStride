package com.example.repstride

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import org.json.JSONObject

internal object TemplateCloudCodec {
    fun fields(r:TemplateCloudRecord):Map<String,Any> = mapOf("schemaVersion" to 1L,"revision" to r.revision,"deleted" to (r.template==null)) +
        (r.template?.let{mapOf("payloadJson" to StrengthPlanCodec.template(it).toString())}?:emptyMap())
    fun parse(id:String,d:Map<String,Any>):TemplateCloudRecord {
        require(d["schemaVersion"]==1L)
        val revision=d["revision"] as? Long?:error("Invalid template revision")
        val deleted=d["deleted"] as? Boolean?:error("Invalid template deletion flag")
        val keys=setOf("schemaVersion","revision","deleted")
        require(d.keys==if(deleted)keys else keys+"payloadJson")
        val t=if(deleted)null else (d["payloadJson"] as? String?:error("Missing template payload")).let{require(it.length<=20000);StrengthPlanCodec.template(JSONObject(it))}
        return TemplateCloudRecord(id,revision,t)
    }
}
internal class TemplateCloudSync(context:Context) {
    private val app=context.applicationContext
    data class Result(val conflicts:Int,val pending:Boolean,val copies:Int)
    suspend fun sync(owner:String,keepBoth:Boolean=false):Result=mutex.withLock { withContext(Dispatchers.IO){
        require(owner.startsWith("uid:"));ActiveProfile.requireCurrent(owner)
        val local=StrengthPlanStore(app,owner);val db=FirebaseFirestore.getInstance()
        val collection=db.collection("users").document(owner.removePrefix("uid:")).collection("templates")
        val remote=linkedMapOf<String,TemplateCloudRecord>();var cursor:DocumentSnapshot?=null;var size:Int
        do {
            ActiveProfile.requireCurrent(owner)
            var query=collection.orderBy(FieldPath.documentId()).limit(100)
            cursor?.let{query=query.startAfter(it)}
            val page=query.get(Source.SERVER).awaitTemplate()
            check(!page.metadata.isFromCache && !page.metadata.hasPendingWrites())
            for(doc in page.documents)remote[doc.id]=TemplateCloudCodec.parse(doc.id,requireNotNull(doc.data))
            cursor=page.documents.lastOrNull();size=page.size()
        }while(size==100)
        var conflicts=0;var pending=false;var copies=0
        for(id in (local.ids()+remote.keys).sorted()){
            ActiveProfile.requireCurrent(owner)
            val before=local.state(id);val known=remote[id]
            when(TemplateReconciliation.decide(before,known)){
                TemplateSyncDecision.NONE -> Unit
                TemplateSyncDecision.ACK,TemplateSyncDecision.DOWNLOAD -> if(!local.accept(id,before,requireNotNull(known)))pending=true
                TemplateSyncDecision.CONFLICT -> {
                    // Explicit opt-in only. Keep the local edit under a new ID and accept the cloud original.
                    if(keepBoth && known!=null && (before.base==null || known.revision>before.base.revision)){
                        if(local.accept(id,before,known,true)){if(before.template!=null)copies++;pending=true}else pending=true
                    }else conflicts++
                }
                TemplateSyncDecision.UPLOAD -> {
                    val next=TemplateReconciliation.next(id,before,known);val ref=collection.document(id)
                    val written=db.runTransaction{tx->
                        ActiveProfile.requireCurrent(owner)
                        val doc=tx.get(ref);val current=if(doc.exists())TemplateCloudCodec.parse(doc.id,requireNotNull(doc.data))else null
                        if(current==known){tx.set(ref,TemplateCloudCodec.fields(next));true}else false
                    }.awaitTemplate()
                    if(!written)pending=true
                    else if(!local.acknowledgeUpload(id,before,next) || local.state(id).template!=next.template)pending=true
                }
            }
        }
        ActiveProfile.requireCurrent(owner)
        Result(conflicts,pending,copies)
    }}
    companion object{private val mutex=Mutex()}
}
private suspend fun <T> Task<T>.awaitTemplate():T=withTimeout(30_000L){suspendCancellableCoroutine{c->addOnCompleteListener{task->if(c.isActive){when{task.isCanceled->c.cancel();task.isSuccessful->c.resume(task.result);else->c.resumeWithException(task.exception?:IllegalStateException("Template sync failed"))}}}}}
