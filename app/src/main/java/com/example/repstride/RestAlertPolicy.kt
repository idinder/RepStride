package com.example.repstride

object RestAlertPolicy {
    const val DEFAULT_SECONDS = 120
    val presets = listOf(60, 120, 180)
    fun isDue(state: BackgroundRestState, now: RestClock): Boolean =
        state.running && state.started && state.remainingAt(now) == 0L &&
            now.elapsedMs >= state.savedAt.elapsedMs &&
            (now.bootCount < 0 || state.savedAt.bootCount < 0 || now.bootCount == state.savedAt.bootCount)
    fun finished(state: BackgroundRestState, now: RestClock): BackgroundRestState? =
        if (isDue(state, now)) state.copy(remainingMs = 0L, running = false, savedAt = now) else null
}
