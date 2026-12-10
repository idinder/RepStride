package com.example.repstride

import org.junit.Test

class RunningEntryTest {
    @Test fun entryScenarios() { RunningEntryChecks.cases().forEach { (name, test) -> try { test() } catch (e: Throwable) { throw AssertionError(name,e) } } }
}
