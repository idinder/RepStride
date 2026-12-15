package com.example.repstride

object BackgroundRestChecks {
    private val start = RestClock(100000L, 2000000L, 7)
    private fun later(ms:Long) = RestClock(start.elapsedMs + ms, start.wallMs + ms, 7)
    private fun running(): BackgroundRestState = RestTimer(120000L).let {
        it.start(start.elapsedMs); BackgroundRestState.capture(it,true,"2",true,start)
    }
    fun cases(): List<Pair<String, () -> Unit>> = listOf(
        "Navigation away for 40 seconds" to { val s=running(); check(s.timerAt(later(40000L)).displaySeconds(later(40000L).elapsedMs)==80L) },
        "Screen off or process recreation uses elapsed deadline" to { val s=running(); check(s.timerAt(later(90000L)).remaining(later(90000L).elapsedMs)==30000L) },
        "Completed in background stays completed" to { val s=running(); val clock=later(150000L); val timer=s.timerAt(clock); check(!timer.running(clock.elapsedMs));check(timer.remaining(clock.elapsedMs)==0L);check(s.started) },
        "Paused countdown does not elapse" to { val timer=RestTimer(120000L);timer.start(start.elapsedMs);timer.pause(later(20000L).elapsedMs);val s=BackgroundRestState.capture(timer,true,"2",true,later(20000L));val clock=later(200000L);check(s.timerAt(clock).remaining(clock.elapsedMs)==100000L);check(!s.timerAt(clock).running(clock.elapsedMs)) },
        "Reset remains ready" to { val timer=RestTimer(90000L);timer.start(start.elapsedMs);timer.reset();val s=BackgroundRestState.capture(timer,false,"1.5",false,start);val clock=later(300000L);check(!s.started);check(s.timerAt(clock).remaining(clock.elapsedMs)==90000L);check(s.inputMinutes=="1.5") },
        "Wall clock change cannot affect same boot" to { val s=running();check(s.remainingAt(later(30000L).copy(wallMs=99999999L))==90000L);check(s.remainingAt(later(30000L).copy(wallMs=0L))==90000L) },
        "Reboot does not resurrect running timer" to { val s=running();check(s.remainingAt(later(1000L).copy(bootCount=8))==0L);check(s.remainingAt(start.copy(elapsedMs=100L,bootCount=-1))==0L) },
        "Unknown boot count conservatively uses elapsed time" to { val s=running().copy(savedAt=start.copy(bootCount=-1));check(s.remainingAt(later(20000L).copy(bootCount=-1))==100000L);check(s.remainingAt(later(20000L).copy(bootCount=-1,wallMs=start.wallMs-1000L))==100000L) },
        "Repeated restoration never extends countdown" to { val first=running();val c=later(30000L);val restored=first.timerAt(c);val second=BackgroundRestState.capture(restored,true,"2",true,c);check(second.remainingAt(later(50000L))==70000L) },
        "Automatic rest can start after expiry" to { val clock=later(200000L);val old=running().timerAt(clock);check(old.remaining(clock.elapsedMs)==0L);val next=RestTimer(90000L);next.start(clock.elapsedMs);val s=BackgroundRestState.capture(next,true,"1.5",false,clock);check(s.remainingAt(later(230000L))==60000L) }
    )
    @JvmStatic fun main(args:Array<String>) { cases().forEach { (name,test)->test();println("PASS $name") };println("${cases().size}/${cases().size} background rest checks passed") }
}
