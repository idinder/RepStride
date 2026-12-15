package com.example.repstride
import org.junit.Test
class StrengthFoundationTest {
    @Test fun strengthFoundation() { StrengthFoundationChecks.cases().forEach { (name,test) -> try { test() } catch(e:Throwable) { throw AssertionError(name,e) } } }
}
