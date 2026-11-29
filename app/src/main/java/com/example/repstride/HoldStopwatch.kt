package com.example.repstride

/** Monotonic elapsed time, limited to ten minutes per set. */
class HoldStopwatch {
    private var accumulated = 0L
    private var startedAt: Long? = null
    fun elapsed(now: Long): Long = (accumulated + (startedAt?.let { (now - it).coerceAtLeast(0L) } ?: 0L)).coerceAtMost(600000L)
    fun running(now: Long) = startedAt != null && elapsed(now) < 600000L
    fun start(now: Long) { if (startedAt == null && accumulated < 600000L) startedAt = now }
    fun pause(now: Long) { accumulated = elapsed(now); startedAt = null }
    fun reset() { accumulated = 0L; startedAt = null }
    fun seconds(now: Long): Int = (elapsed(now) / 1000L).toInt()
}
