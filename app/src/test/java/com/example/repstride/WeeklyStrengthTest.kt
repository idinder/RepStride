package com.example.repstride
import org.junit.Test
class WeeklyStrengthTest { @Test fun weeklyIntegrationChecks() { WeeklyStrengthChecks.cases().forEach { (_,check) -> check() } } }
