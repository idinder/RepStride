package com.example.repstride
import org.junit.Test
class StrengthSessionTest {
    @Test fun strengthSessionDraftRules(){ StrengthSessionChecks.cases().forEach { (name, check) -> try { check() } catch(e:Throwable){ throw AssertionError(name,e) } } }
}
