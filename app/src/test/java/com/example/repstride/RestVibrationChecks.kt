package com.example.repstride

fun runRestVibrationChecks() {
    val w = RestVibrationWindow("owner", 100L, 100L)
    check(RestVibrationWindow.DURATION_MS == 5000L)
    check(w.remaining(100L) == 5000L)
    check(w.remaining(2100L) == 3000L)
    check(w.remaining(5099L) == 1L)
    check(w.remaining(5100L) == 0L)
    check(w.remaining(9000L) == 0L)
    check(w.remaining(99L) == 0L)
    check(w.canStop("owner", 100L, 101L))
    check(!w.canStop("other", 100L, 101L))
    check(!w.canStop("owner", 99L, 101L))
    check(!w.canStop("owner", 100L, 5100L))
    check(!RestVibrationWindow("owner", 200L, 200L).canStop("owner", 100L, 201L))
    println("12/12 vibration duration and stale-action checks passed")
}
