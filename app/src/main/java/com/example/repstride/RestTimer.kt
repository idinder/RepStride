package com.example.repstride

/** Countdown state independent of Android. All times use monotonic milliseconds. */
class RestTimer(val durationMs: Long = 60000L, private var leftMs: Long = durationMs,
                private var deadlineMs: Long? = null) {
    init { require(durationMs in 5000L..600000L && leftMs in 0..durationMs) }
    fun remaining(now: Long): Long = deadlineMs?.let { (it - now).coerceIn(0L, durationMs) } ?: leftMs
    fun running(now: Long): Boolean = deadlineMs != null && remaining(now) > 0
    fun start(now: Long) {
        if (running(now)) return
        if (remaining(now) == 0L) leftMs = durationMs
        deadlineMs = now + leftMs
    }
    fun pause(now: Long) { leftMs = remaining(now); deadlineMs = null }
    fun reset() { leftMs = durationMs; deadlineMs = null }
    fun deadline(): Long? = deadlineMs
    fun displaySeconds(now: Long): Long = (remaining(now) + 999L) / 1000L
}
