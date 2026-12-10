package com.example.repstride
import org.junit.Test
class ReleaseRegressionTest {
    @Test fun finalReleaseChecks() { ReleaseRegressionChecks.cases().forEach { (name, check) -> try { check() } catch(e: Throwable) { throw AssertionError(name,e) } } }
}
