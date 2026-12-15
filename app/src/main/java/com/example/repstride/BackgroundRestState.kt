package com.example.repstride

/** Only a clock snapshot is persisted, not a running thread or an activity reference. */
data class RestClock(val elapsedMs: Long, val wallMs: Long, val bootCount: Int = -1)

data class BackgroundRestState(
    val durationMs: Long, val remainingMs: Long, val running: Boolean,
    val started: Boolean, val inputMinutes: String, val expanded: Boolean, val savedAt: RestClock
) {
    init {
        require(durationMs in 5000L..600000L && remainingMs in 0L..durationMs)
        require(!running || (started && remainingMs > 0L))
        require(savedAt.elapsedMs >= 0L && savedAt.wallMs >= 0L)
    }
    fun remainingAt(now: RestClock): Long {
        if (!running) return remainingMs
        // A reboot invalidates a monotonic deadline. Never resume an old running timer after reboot.
        if (now.bootCount >= 0 && savedAt.bootCount >= 0 && now.bootCount != savedAt.bootCount) return 0L
        if (now.elapsedMs < savedAt.elapsedMs) return 0L
        val elapsed = if (now.bootCount >= 0 && savedAt.bootCount == now.bootCount) {
            now.elapsedMs - savedAt.elapsedMs
        } else {
            // If Android cannot expose a boot count, conservatively use the larger elapsed time.
            maxOf(now.elapsedMs - savedAt.elapsedMs, (now.wallMs - savedAt.wallMs).coerceAtLeast(0L))
        }
        return (remainingMs - elapsed.coerceAtMost(remainingMs)).coerceAtLeast(0L)
    }
    fun timerAt(now: RestClock): RestTimer {
        val left = remainingAt(now)
        return RestTimer(durationMs, left, if (running && left > 0L) now.elapsedMs + left else null)
    }
    companion object {
        fun capture(timer: RestTimer, started: Boolean, input: String, expanded: Boolean, now: RestClock) =
            BackgroundRestState(timer.durationMs, timer.remaining(now.elapsedMs), timer.running(now.elapsedMs), started, input, expanded, now)
    }
}
