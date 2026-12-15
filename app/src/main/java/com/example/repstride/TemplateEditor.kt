package com.example.repstride

import java.util.UUID

/** Working copies contain plans only. Nothing is persisted until the user saves. */
object TemplateEditor {
    fun effectiveSets(e: StrengthPlanExercise) = e.target?.sets ?: e.sets
    fun resize(e: StrengthPlanExercise, sets: Int): StrengthPlanExercise {
        require(sets in 1..10) { "Choose 1–10 working sets." }
        return e.copy(sets = sets, target = e.target?.copy(sets = sets))
    }
    fun move(items: List<StrengthPlanExercise>, from: Int, to: Int): List<StrengthPlanExercise> {
        require(from in items.indices && to in items.indices)
        return items.toMutableList().apply { add(to, removeAt(from)) }.toList()
    }
    fun append(items: List<StrengthPlanExercise>, names: List<String>, target: (String) -> StrengthTarget?): List<StrengthPlanExercise> {
        require(names.isNotEmpty() && names.distinct().size == names.size && items.size + names.size <= 10)
        require(names.all { it in ExerciseCatalog.names && items.none { e -> e.name == it } })
        return items + names.map { name -> val t = target(name); StrengthPlanExercise(name, target = t, sets = t?.sets ?: 3) }
    }
    fun build(id: String, name: String, description: String, items: List<StrengthPlanExercise>): StrengthTemplate =
        StrengthTemplate(id, name.trim(), items.toList(), description.trim())
    fun duplicate(t: StrengthTemplate): StrengthTemplate = t.copy(id = UUID.randomUUID().toString(), name = t.name.take(95).trimEnd() + " copy")
    fun configure(e: StrengthPlanExercise, variation: String, min: String, max: String, minRir: String, maxRir: String, rest: String): StrengthPlanExercise {
        val t = if (listOf(min,max,minRir,maxRir,rest).all { it.isBlank() }) null else
            StrengthPlanRules.target(e.name,effectiveSets(e).toString(),min,max,minRir,maxRir,rest)
        return e.copy(variation = variation.trim(), sets = effectiveSets(e), target = t)
    }
}
