package com.example.repstride
import org.junit.Test
class RunningProgressTest { @Test fun progressionCases(){RunningProgressChecks.cases().forEach { (name,test) -> try { test() } catch(e:Throwable) { throw AssertionError(name,e) } }} }
