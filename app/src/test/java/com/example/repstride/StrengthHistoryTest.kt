package com.example.repstride
import org.junit.Test
class StrengthHistoryTest { @Test fun historyChecks() { StrengthHistoryChecks.cases().forEach { (_,check) -> check() } } }
