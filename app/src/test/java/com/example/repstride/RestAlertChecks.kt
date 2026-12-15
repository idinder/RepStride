package com.example.repstride
object RestAlertChecks {
    private val clock = RestClock(10000, 20000, 1)
    private val running = BackgroundRestState.capture(RestTimer(120000).apply { start(clock.elapsedMs) }, true, "2", false, clock)
    private fun later(ms: Long) = clock.copy(elapsedMs = clock.elapsedMs + ms, wallMs = clock.wallMs + ms)
    fun cases(): List<Pair<String, () -> Unit>> = listOf(
        "Default is two minutes" to { check(RestAlertPolicy.DEFAULT_SECONDS == 120) },
        "Three presets" to { check(RestAlertPolicy.presets == listOf(60, 120, 180)) },
        "Custom decimal minutes retained" to { check(RestMinutes.parse("1.5") == 90) },
        "Not due before deadline" to { check(!RestAlertPolicy.isDue(running, later(119999))) },
        "Due at deadline" to { check(RestAlertPolicy.isDue(running, later(120000))) },
        "Completion idempotent" to { val s = RestAlertPolicy.finished(running, later(120000))!!; check(!s.running && s.started && s.remainingMs == 0L); check(RestAlertPolicy.finished(s, later(130000)) == null) },
        "Paused never alerts" to { check(RestAlertPolicy.finished(running.copy(running=false), later(999999)) == null) },
        "Reboot never produces stale completion" to { check(RestAlertPolicy.finished(running, later(130000).copy(bootCount=2)) == null) },
        "Earlier monotonic clock never alerts" to { check(RestAlertPolicy.finished(running, clock.copy(elapsedMs=1)) == null) },
        "Old duration and input preserved" to { val s=running.copy(durationMs=90000, remainingMs=90000, inputMinutes="1.5"); val f=RestAlertPolicy.finished(s,later(90000))!!; check(f.durationMs==90000L && f.inputMinutes=="1.5") }
    )
    @JvmStatic fun main(args:Array<String>) { cases().forEach { (name,test)->test();println("PASS $name") };println("${cases().size}/${cases().size} rest alert checks passed") }
}
