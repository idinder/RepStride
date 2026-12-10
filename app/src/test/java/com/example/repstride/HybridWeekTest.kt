package com.example.repstride
import org.junit.Test
class HybridWeekTest { @Test fun hybridWeekChecks() { HybridWeekChecks.cases().forEach { (name, check) -> try { check() } catch (e:Throwable) { throw AssertionError(name,e) } } } }
