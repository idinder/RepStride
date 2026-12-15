package com.example.repstride

import java.util.UUID

/** Cloud revisions are server-ordered, not based on device clocks. */
data class TemplateCloudRecord(val id: String, val revision: Long, val template: StrengthTemplate?) {
    init { require(UUID.fromString(id).toString()==id && revision>0 && (template==null || template.id==id)) }
}
data class TemplateLocalState(val template: StrengthTemplate?, val deleted: Boolean, val base: TemplateCloudRecord?)
enum class TemplateSyncDecision { NONE, ACK, DOWNLOAD, UPLOAD, CONFLICT }
object TemplateReconciliation {
    fun decide(local: TemplateLocalState, remote: TemplateCloudRecord?): TemplateSyncDecision {
        val (plan, deleted, base) = local
        if (remote == null && base != null) return TemplateSyncDecision.CONFLICT // never infer deletion from absence
        if (remote != null && base != null && (remote.revision < base.revision || (remote.revision == base.revision && remote != base))) return TemplateSyncDecision.CONFLICT
        if (remote == null) return if(plan!=null || deleted) TemplateSyncDecision.UPLOAD else TemplateSyncDecision.NONE
        if (plan == remote.template && (plan != null || deleted || base?.template == null)) return TemplateSyncDecision.ACK
        val changed = if (base == null) plan != null || deleted else plan != base.template || (deleted && base.template != null)
        if (!changed) return TemplateSyncDecision.DOWNLOAD
        if (remote.template == null) return TemplateSyncDecision.CONFLICT // tombstones cannot be resurrected
        return if (remote == base) TemplateSyncDecision.UPLOAD else TemplateSyncDecision.CONFLICT
    }
    fun next(id:String, local:TemplateLocalState, remote:TemplateCloudRecord?):TemplateCloudRecord =
        TemplateCloudRecord(id, Math.addExact(remote?.revision?:0L,1L),local.template)
    fun conflictCopy(t:StrengthTemplate)=t.copy(id=UUID.randomUUID().toString(),name=t.name.take(87).trimEnd()+" (local copy)")
}
