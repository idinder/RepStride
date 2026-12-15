package com.example.repstride

/** A completion alert can only refer to the still-current finished countdown. */
object RestFullScreenPolicy {
    fun current(state: BackgroundRestState?, ownerMatches: Boolean, completion: Long): Boolean =
        ownerMatches && state != null && state.started && !state.running &&
            state.remainingMs == 0L && state.savedAt.elapsedMs == completion
    // Keep the completion identity stable when the UI saves its expanded/input preferences.
    fun retainCompletion(previous: BackgroundRestState?, next: BackgroundRestState): BackgroundRestState =
        if (previous != null && current(previous, true, previous.savedAt.elapsedMs) &&
            next.started && !next.running && next.remainingMs == 0L && next.durationMs == previous.durationMs)
            next.copy(savedAt = previous.savedAt) else next
    fun overlayAllowed(enabled: Boolean, permission: Boolean, unlocked: Boolean, interactive: Boolean): Boolean =
        enabled && permission && unlocked && interactive
}
