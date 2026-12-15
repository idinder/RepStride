package com.example.repstride
import org.junit.Test
class FullStrengthEditTest { @Test fun fullEditChecks() { FullStrengthEditChecks.cases().forEach { (_,check) -> check() } } }
