package com.example.repstride
import org.junit.Test
class RestMinutesTest { @Test fun restMinutes() { RestMinutesChecks.cases().forEach { (_,check)->check() } } }
