package com.example.repstride

import org.junit.Assert.*
import org.junit.Test

class FitnessCalculatorTest {
    private fun exercise(name: String = "Push-up", sets: Int = 3, reps: Int = 10, actual: List<Int> = listOf(10, 8, 7)) = ExerciseInput(name, sets, reps, actual)
    @Test fun normalWorkout() {
        val r = FitnessCalculator.analyzeWorkout(listOf(exercise()))
        assertEquals(25, r.actual); assertEquals(30, r.target); assertEquals(3, r.sets)
        assertEquals(83.333333, r.completion, 0.00001); assertEquals(5, r.remaining)
    }
    @Test fun multipleExercises() {
        val r = FitnessCalculator.analyzeWorkout(listOf(exercise(), exercise("Pull-up", 2, 5, listOf(5, 4))))
        assertEquals(34, r.actual); assertEquals(40, r.target); assertEquals(85.0, r.completion, 0.001)
    }
    @Test fun surplusDoesNotCancelShortfall() {
        val r = FitnessCalculator.analyzeWorkout(listOf(exercise(actual=listOf(20,20,20)), exercise("Pull-up", 2, 5, listOf(2,3))))
        assertEquals(5, r.remaining); assertTrue(r.status.contains("exercise targets remain"))
    }
    @Test fun exactAndExceeded() {
        assertEquals("Target achieved", FitnessCalculator.status(30,30))
        assertEquals("Target exceeded", FitnessCalculator.status(31,30))
        assertEquals("Close to target", FitnessCalculator.status(75,100))
        assertEquals("Below target", FitnessCalculator.status(74,100))
    }
    @Test fun minimumAndMaximum() {
        assertEquals(1, FitnessCalculator.analyzeWorkout(listOf(exercise(sets=1,reps=1,actual=listOf(1)))).actual)
        assertEquals(1000, FitnessCalculator.analyzeWorkout(listOf(exercise(sets=10,reps=100,actual=List(10){100}))).actual)
    }
    @Test(expected=IllegalArgumentException::class) fun rejectsZero() { FitnessCalculator.analyzeWorkout(listOf(exercise(actual=listOf(0)))) }
    @Test(expected=IllegalArgumentException::class) fun rejectsDuplicate() { FitnessCalculator.analyzeWorkout(listOf(exercise(), exercise())) }
    @Test(expected=IllegalArgumentException::class) fun rejectsInvalidTarget() { FitnessCalculator.analyzeWorkout(listOf(exercise(sets=0))) }
}
