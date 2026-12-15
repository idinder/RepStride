package com.example.repstride

fun runRestFullScreenChecks() {
    val now = RestClock(120000L, 120000L, 1)
    val done = BackgroundRestState(120000L,0L,false,true,"2",true,now)
    check(RestFullScreenPolicy.current(done,true,120000L))
    check(!RestFullScreenPolicy.current(done,false,120000L))
    check(!RestFullScreenPolicy.current(done,true,119999L))
    check(!RestFullScreenPolicy.current(null,true,120000L))
    check(!RestFullScreenPolicy.current(done.copy(started=false),true,120000L))
    check(!RestFullScreenPolicy.current(done.copy(remainingMs=1000L,running=true),true,120000L))
    check(RestFullScreenPolicy.overlayAllowed(true,true,true,true))
    check(!RestFullScreenPolicy.overlayAllowed(false,true,true,true))
    check(!RestFullScreenPolicy.overlayAllowed(true,false,true,true))
    check(!RestFullScreenPolicy.overlayAllowed(true,true,false,true))
    check(!RestFullScreenPolicy.overlayAllowed(true,true,true,false))
    val later = done.copy(savedAt = RestClock(125000L,125000L,1), expanded = false)
    check(RestFullScreenPolicy.retainCompletion(done,later).savedAt == done.savedAt)
    check(!RestFullScreenPolicy.retainCompletion(done,later).expanded)
    check(RestFullScreenPolicy.retainCompletion(done,later.copy(started=false)).savedAt == later.savedAt)
    println("14/14 full-screen alert policy checks passed")
}
