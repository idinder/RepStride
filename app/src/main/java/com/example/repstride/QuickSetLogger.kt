package com.example.repstride

/** Quick-entry operations never create saved activities or mark copied sets complete. */
object QuickSetLogger {
    fun step(name:String, raw:String, direction:Int):String? {
        if(name !in ExerciseCatalog.names || direction !in listOf(-1,1)) return null
        val max=ExerciseUnits.max(name)
        val value=if(raw.isBlank()) 0 else raw.trim().toIntOrNull()?.takeIf { it in 0..max } ?: return null
        val delta=if(ExerciseUnits.timed(name)) 5 else 1
        return (value+direction*delta).coerceIn(0,max).let { if(it==0) "" else it.toString() }
    }
    fun valid(name:String,set:DraftStrengthSet):Boolean = name in ExerciseCatalog.names &&
        (set.quantity.trim().toIntOrNull()?.let { it in 1..ExerciseUnits.max(name) } == true) &&
        (set.load.isBlank() || AddedLoad.parse(set.load)!=null) &&
        (ExerciseUnits.timed(name) || set.rir.isBlank() || set.rir.toIntOrNull()?.let { it in 0..5 } == true)
    fun copy(name:String,source:DraftStrengthSet,target:DraftStrengthSet):DraftStrengthSet? =
        if(source.done && !target.done && valid(name,source)) source.copy(rir=if(ExerciseUnits.timed(name)) "" else source.rir,done=false) else null
    fun newSet(prior:DraftStrengthSet?):DraftStrengthSet = DraftStrengthSet(load=prior?.load?.takeIf { AddedLoad.parse(it)!=null }.orEmpty())
    fun next(index:Int?,offset:Int,size:Int):Int? = index?.let { it+offset }?.takeIf { it in 0 until size }
    fun restSeconds(preferred:Int?,configured:String):Int? = (preferred ?: configured.trim().toIntOrNull())?.takeIf { it in 5..600 }
}
