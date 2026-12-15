package com.example.repstride
import org.junit.Test
class StrengthProgressTest { @Test fun analyticsChecks() { StrengthProgressChecks.cases().forEach { (_,check) -> check() } } }
