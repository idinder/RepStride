package com.example.repstride

/** Identity of one bounded completion vibration; stale buttons must not stop a newer rest. */
data class RestVibrationWindow(val owner: String, val completion: Long, val startedAt: Long) {
    fun remaining(now: Long): Long = if (now < startedAt) 0L
        else (DURATION_MS - (now - startedAt).coerceAtMost(DURATION_MS)).coerceAtLeast(0L)
    fun canStop(key: String, token: Long, now: Long): Boolean =
        owner == key && completion == token && remaining(now) > 0L
    companion object { const val DURATION_MS = 5000L }
}
