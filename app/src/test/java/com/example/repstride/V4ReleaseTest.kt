package com.example.repstride
import org.junit.Test
class V4ReleaseTest {
    @Test fun cumulativeV4Checks() { V4ReleaseChecks.cases().forEach { (name, test) -> try { test() } catch(e:Throwable) { throw AssertionError(name,e) } } }
}
