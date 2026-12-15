package com.example.repstride

import java.util.Locale

/** Pure selection rules. Only catalog names can enter a new workout. */
object ExercisePicker {
    const val LIMIT = 10
    enum class Section(val label: String) { ALL("All exercises"), FAVOURITES("Favourites"), RECENT("Recently used") }
    private fun key(s: String) = s.trim().lowercase(Locale.ROOT)
    fun canonical(names: Iterable<String>): List<String> {
        val catalog = ExerciseCatalog.names.associateBy(::key)
        return names.mapNotNull { catalog[key(it)] }.distinct()
    }
    fun recent(records: List<ActivityRecord>): List<String> = canonical(
        records.sortedWith(compareByDescending<ActivityRecord> { it.timestamp }.thenByDescending { it.id })
            .flatMap { r -> r.workout?.exercises?.map { it.input.name }.orEmpty() })
    fun available(existing: List<DraftStrengthExercise>): List<String> {
        val used = existing.map { key(it.name) }.toSet()
        return ExerciseCatalog.names.filter { key(it) !in used }
    }
    fun capacity(existing: List<DraftStrengthExercise>): Int =
        (LIMIT - existing.size + if (CompactWorkout.reusablePlaceholder(existing)) 1 else 0).coerceAtLeast(0)
    fun visible(available: List<String>, query: String, favourites: Set<String>, recent: List<String>,
                section: Section = Section.ALL, muscle: MuscleGroup? = null): List<String> {
        val fav = canonical(favourites).toSet(); val used = canonical(recent)
        val terms = key(query).replace('-', ' ').split(Regex("\\s+")).filter { it.isNotEmpty() }
        return canonical(available).filter { name ->
            val mapping = StrengthMuscles.of(name)
            val searchable = key(name).replace('-', ' ')
            terms.all { it in searchable } && (muscle == null || muscle in mapping?.direct.orEmpty()) &&
                when (section) { Section.ALL -> true; Section.FAVOURITES -> name in fav; Section.RECENT -> name in used }
        }.sortedWith(compareBy<String> { if (section == Section.RECENT) 0 else if (it in fav) 0 else 1 }
            .thenBy { used.indexOf(it).let { i -> if (i < 0) Int.MAX_VALUE else i } }.thenBy { key(it) })
    }
    /** Do not drop a filled placeholder, truncate a selection, or overwrite existing sets. */
    fun append(existing: List<DraftStrengthExercise>, selected: List<String>, target: (String) -> StrengthTarget?): List<DraftStrengthExercise> {
        require(selected.isNotEmpty() && selected.size <= capacity(existing)) { "Select up to ${capacity(existing)} exercises." }
        require(selected.distinct().size == selected.size && selected.all { it in available(existing) }) { "Choose unique available exercises." }
        val kept = if (CompactWorkout.reusablePlaceholder(existing)) emptyList() else existing
        val added = selected.map { name ->
            val t = target(name)?.also { it.validateFor(name) }
            DraftStrengthExercise(name = name, sets = List(t?.sets ?: 1) { DraftStrengthSet() }, target = t)
        }
        return kept + added
    }
}
