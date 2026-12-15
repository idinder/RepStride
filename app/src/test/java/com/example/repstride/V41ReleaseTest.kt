package com.example.repstride

import org.junit.Test
class V41ReleaseTest {
    @Test fun releaseInvariants() { V41ReleaseChecks.cases().forEach { (name, test) ->
        try { test() } catch (e: Throwable) { throw AssertionError(name,e) }
    } }
}
