package com.example.repstride

import org.junit.Test

class RunningFoundationTest {
    @Test fun foundationCases() {
        RunningFoundationChecks.cases().forEach { (name,test) ->
            try { test() } catch (failure: Throwable) { throw AssertionError(name,failure) }
        }
    }
}
