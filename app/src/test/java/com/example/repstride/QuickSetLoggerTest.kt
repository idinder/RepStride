package com.example.repstride
import org.junit.Test
class QuickSetLoggerTest { @Test fun quickLoggerChecks() { QuickSetLoggerChecks.cases().forEach { (_,check) -> check() } } }
