package com.example.repstride

/** Compare complete ancestry, never timestamps or device clocks. */
object RevisionLineage {
    enum class Relation { SAME, LOCAL_NEWER, REMOTE_NEWER, CONFLICT }
    fun compare(local: List<String>, remote: List<String>): Relation = when {
        local == remote -> Relation.SAME
        local.size > remote.size && local.take(remote.size) == remote -> Relation.LOCAL_NEWER
        remote.size > local.size && remote.take(local.size) == local -> Relation.REMOTE_NEWER
        else -> Relation.CONFLICT
    }
    fun validate(trail: List<String>) {
        require(trail.isEmpty() || (trail.size in 2..128 && trail.first().matches(Regex("[a-f0-9]{64}")) &&
            trail.drop(1).all { it.matches(Regex("[a-f0-9-]{36}")) } && trail.distinct().size == trail.size)) { "Invalid activity revision trail." }
    }
}
