package com.example.repstride

import java.security.MessageDigest
import java.util.UUID
import org.json.JSONObject
import org.json.JSONArray

class ActivityRevisionConflict : IllegalStateException("Conflicting activity revisions. Local and cloud copies retained.")

object RunRevision {
    // Sort object keys so a serializer's property ordering cannot change the base digest.
    private fun canonical(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "null"
        is JSONObject -> value.keys().asSequence().sorted().joinToString(",", "{", "}") { key ->
            JSONObject.quote(key) + ":" + canonical(value.get(key))
        }
        is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonical(value.get(it)) }
        is String -> JSONObject.quote(value)
        else -> value.toString()
    }
    private fun lineage(record: ActivityRecord): List<String> = record.revisionTrail.ifEmpty {
        val bytes = canonical(ActivityRecordCodec.encode(record)).toByteArray(Charsets.UTF_8)
        listOf(MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) })
    }
    fun relation(local: ActivityRecord, remote: ActivityRecord): RevisionLineage.Relation {
        if (local == remote) return RevisionLineage.Relation.SAME
        if (local.id != remote.id || local.isRun != remote.isRun) return RevisionLineage.Relation.CONFLICT
        val relation = RevisionLineage.compare(lineage(local), lineage(remote))
        // Same revision with different payload is corruption, not a tie to overwrite.
        return if (relation == RevisionLineage.Relation.SAME) RevisionLineage.Relation.CONFLICT else relation
    }
    fun editWorkout(original: ActivityRecord, result: WorkoutResult): ActivityRecord {
        require(original.workout != null)
        val validated = FitnessCalculator.analyzeWorkout(result.exercises.map { it.input },result.session)
        if(original.workout==validated) return original
        return original.copy(workout=validated,revisionTrail=lineage(original)+UUID.randomUUID().toString()).also { ActivityRecordCodec.encode(it) }
    }
    fun edit(original: ActivityRecord, result: RunResult, timestamp: Long): ActivityRecord {
        require(original.isRun)
        RunningCalculator.analyze(result.input)
        RunningEntryInput.validateSession(result)
        if (original.run == result && original.timestamp == timestamp) return original
        return original.copy(timestamp = timestamp, run = result,
            revisionTrail = lineage(original) + UUID.randomUUID().toString()).also { ActivityRecordCodec.encode(it) }
    }
}
