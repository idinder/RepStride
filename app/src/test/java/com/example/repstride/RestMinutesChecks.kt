package com.example.repstride

object RestMinutesChecks {
    fun cases(): List<Pair<String, () -> Unit>> = listOf(
        "Whole minutes" to { check(RestMinutes.parse("2")==120); check(RestMinutes.parse("10")==600) },
        "Fractional minutes" to { check(RestMinutes.parse("1.5")==90); check(RestMinutes.parse("0.5")==30); check(RestMinutes.parse("1,5")==90) },
        "Every supported old duration round trips exactly" to { (5..600).forEach { check(RestMinutes.parse(RestMinutes.format(it))==it) { "Lost duration $it" } } },
        "Invalid values rejected" to { listOf("","0","-1","10.001","0.01","NaN","1e1","1:30","1.2.3").forEach { check(RestMinutes.parse(it)==null) } },
        "Optional target input remains optional" to { check(RestMinutes.optionalSeconds("")==""); check(RestMinutes.optionalSeconds("2.5")=="150"); check(runCatching { RestMinutes.optionalSeconds("bad") }.isFailure) },
        "Automatic rest uses seconds preference unchanged" to { check(RestMinutes.resolve(180,"1.5")==180); check(RestMinutes.resolve(null,"1.5")==90); check(RestMinutes.resolve(601,"2")==null) },
        "Legacy timer bundle seconds migrate only once" to { check(RestMinutes.restore("90",false,60)=="1.5"); check(RestMinutes.restore("2",true,60)=="2"); check(RestMinutes.restore(null,false,60)=="1"); check(RestMinutes.restore("",false,60)=="") },
        "Existing template targets preserve internal seconds" to { val t=StrengthPlanRules.target("Push-up","3","8","12","1","2",RestMinutes.optionalSeconds("1.5")); check(t.restSeconds==90); check(RestMinutes.format(t.restSeconds!!)=="1.5") }
    )
    @JvmStatic fun main(args:Array<String>) { cases().forEach { (name,test)->test();println("PASS $name") }; println("${cases().size}/${cases().size} rest minute checks passed") }
}
