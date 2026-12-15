package com.example.repstride
import org.junit.Test
class StrengthPlanTest {
    @Test fun planRules(){StrengthPlanChecks.cases().forEach{(name,check)->try{check()}catch(e:Throwable){throw AssertionError(name,e)}}}
}
