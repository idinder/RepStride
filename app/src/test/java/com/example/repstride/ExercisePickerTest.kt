package com.example.repstride
import org.junit.Test
class ExercisePickerTest { @Test fun exercisePickerChecks() { ExercisePickerChecks.cases().forEach { (_, check) -> check() } } }
