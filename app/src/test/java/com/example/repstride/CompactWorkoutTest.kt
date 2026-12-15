package com.example.repstride
import org.junit.Test
class CompactWorkoutTest { @Test fun compactWorkoutChecks() { CompactWorkoutChecks.cases().forEach { (_,check) -> check() } } }
