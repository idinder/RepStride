package com.example.repstride

import android.content.Context
import org.json.JSONObject
import org.json.JSONArray

object StrengthPlanCodec {
    fun target(t:StrengthTarget)=JSONObject().apply{put("sets",t.sets);put("min",t.minQuantity);put("max",t.maxQuantity);t.minRir?.let{put("minRir",it)};t.maxRir?.let{put("maxRir",it)};t.restSeconds?.let{put("rest",it)}}
    fun target(o:JSONObject):StrengthTarget { fun opt(k:String)=if(o.isNull(k))null else o.getInt(k)
        return StrengthTarget(o.getInt("sets"),o.getInt("min"),o.getInt("max"),opt("minRir"),opt("maxRir"),opt("rest")) }
    fun template(t:StrengthTemplate)=JSONObject().apply{put("id",t.id);put("name",t.name);if(t.description.isNotBlank())put("description",t.description);put("exercises",JSONArray().apply{t.exercises.forEach{e->put(JSONObject().apply{put("name",e.name);put("variation",e.variation);put("sets",e.sets);e.target?.let{put("target",target(it))}})}})}
    fun template(o:JSONObject):StrengthTemplate {val a=o.getJSONArray("exercises");require(a.length() in 1..10);return StrengthTemplate(o.getString("id"),o.getString("name"),(0 until a.length()).map{val e=a.getJSONObject(it);StrengthPlanExercise(e.getString("name"),e.getString("variation"),e.optJSONObject("target")?.let{target(it)},e.getInt("sets"))},o.optString("description",""))}
}
/** Local plan data and its sync checkpoint are committed atomically. No activity writes. */
class StrengthPlanStore(context:Context,private val owner:String) {
    private val app=context.applicationContext
    private val prefs=app.getSharedPreferences("repstride_strength_plans_v1",Context.MODE_PRIVATE)
    private val templateKey="templates:$owner"
    private val baseKey="template-cloud-base:$owner"
    private val deletedKey="template-cloud-deleted:$owner"
    private val statusKey="template-cloud-status:$owner"
    private fun targetKey(name:String,variation:String)="target:$owner:${StrengthPlanRules.key(name,variation)}"
    fun target(name:String,variation:String):StrengthTarget?=prefs.getString(targetKey(name,variation),null)?.let{StrengthPlanCodec.target(JSONObject(it)).also{t->t.validateFor(name)}}
    fun saveTarget(name:String,variation:String,t:StrengthTarget?):Boolean {t?.validateFor(name);val edit=prefs.edit();val key=targetKey(name,variation);if(t==null)edit.remove(key)else edit.putString(key,StrengthPlanCodec.target(t).toString());return edit.commit()}
    private fun read():List<StrengthTemplate> {val a=JSONArray(prefs.getString(templateKey,"[]")?:"[]");require(a.length()<=50);return (0 until a.length()).map{StrengthPlanCodec.template(a.getJSONObject(it))}.also{require(it.map{t->t.id}.distinct().size==it.size)}}
    private fun bases():Map<String,TemplateCloudRecord> {val o=JSONObject(prefs.getString(baseKey,"{}")?:"{}");return o.keys().asSequence().associateWith{id->val v=o.getJSONObject(id);TemplateCloudRecord(id,v.getLong("revision"),v.optJSONObject("template")?.let(StrengthPlanCodec::template))}}
    private fun deleted():Set<String> = prefs.getStringSet(deletedKey,emptySet())?.toSet().orEmpty()
    fun templates():List<StrengthTemplate> = synchronized(lock){read()}
    private fun write(items:List<StrengthTemplate>,base:Map<String,TemplateCloudRecord>,removed:Set<String>):Boolean {
        require(items.size<=50){"Maximum 50 templates. Free space before syncing additional templates."}
        require(items.map{it.id}.distinct().size==items.size)
        val encoded=JSONObject().apply{base.forEach{(id,r)->put(id,JSONObject().apply{put("revision",r.revision);r.template?.let{put("template",StrengthPlanCodec.template(it))}})}}
        return prefs.edit().putString(templateKey,JSONArray().apply{items.forEach{put(StrengthPlanCodec.template(it))}}.toString()).putString(baseKey,encoded.toString()).putStringSet(deletedKey,removed).commit()
    }
    private fun change(t:StrengthTemplate,expected:StrengthTemplate?,checkExpected:Boolean):Boolean = synchronized(lock){
        val items=read();val old=items.firstOrNull{it.id==t.id};val b=bases();val d=deleted()
        if(checkExpected && old!=expected) return@synchronized false
        if(t.id in d || (b[t.id]!=null && b[t.id]?.template==null)) return@synchronized false
        write(if(old==null)items+t else items.map{if(it.id==t.id)t else it},b,d)
    }
    fun save(t:StrengthTemplate):Boolean=change(t,null,false).also{if(it)requestSync()}
    fun saveExpected(t:StrengthTemplate,expected:StrengthTemplate?):Boolean=change(t,expected,true).also{if(it)requestSync()}
    private fun remove(id:String,expected:StrengthTemplate?,checkExpected:Boolean):Boolean=synchronized(lock){
        val items=read();val old=items.firstOrNull{it.id==id}?:return@synchronized false
        if(checkExpected && old!=expected)return@synchronized false
        write(items.filterNot{it.id==id},bases(),deleted()+id)
    }
    fun delete(id:String)=remove(id,null,false).also{if(it)requestSync()}
    fun deleteExpected(t:StrengthTemplate)=remove(t.id,t,true).also{if(it)requestSync()}
    fun requestSync():Boolean=TemplateSyncScheduler.request(app,owner)
    fun cloudStatus():String=if(!owner.startsWith("uid:"))"Sign in to sync templates. Plans stay on this device." else prefs.getString(statusKey,"Templates are saved locally. Sync when online.").orEmpty()
    internal fun setCloudStatus(text:String){prefs.edit().putString(statusKey,text).apply()}
    internal fun ids():Set<String> = synchronized(lock){read().map{it.id}.toSet()+bases().keys+deleted()}
    internal fun state(id:String):TemplateLocalState=synchronized(lock){TemplateLocalState(read().firstOrNull{it.id==id},id in deleted(),bases()[id])}
    /** Compare the original snapshot before applying a remote version. A newer local edit is never lost. */
    internal fun accept(id:String,expected:TemplateLocalState,remote:TemplateCloudRecord,keepBoth:Boolean=false):Boolean=synchronized(lock){
        ActiveProfile.requireCurrent(owner)
        if(state(id)!=expected)return@synchronized false
        if(!keepBoth && expected.base==remote && expected.template==remote.template && expected.deleted==(remote.template==null))return@synchronized true
        val previous=read()
        val items=previous.filterNot{it.id==id}.toMutableList()
        if(keepBoth)expected.template?.let{items.add(TemplateReconciliation.conflictCopy(it))}
        remote.template?.let{val index=previous.indexOfFirst{p->p.id==id};if(index<0)items.add(it)else items.add(index.coerceAtMost(items.size),it)}
        val removed=if(remote.template==null)deleted()+id else deleted()-id
        write(items,bases()+(id to remote),removed)
    }
    /** A confirmed upload advances the base even when the user edited again during the network call. */
    internal fun acknowledgeUpload(id:String,expected:TemplateLocalState,remote:TemplateCloudRecord):Boolean=synchronized(lock){
        ActiveProfile.requireCurrent(owner)
        if(bases()[id]!=expected.base)return@synchronized false
        write(read(),bases()+(id to remote),if(remote.template==null)deleted()+id else deleted())
    }
    companion object { private val lock=Any() }
}
