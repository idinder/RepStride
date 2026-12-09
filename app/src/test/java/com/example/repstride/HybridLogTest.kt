package com.example.repstride

import org.junit.Assert.*
import org.junit.Test

class HybridLogTest {
    @Test fun catalogAndFilters() {
        assertEquals(21, ExerciseCatalog.names.size)
        assertTrue(ExerciseCatalog.names.all { n -> HistoryFilter.all.any { it.name == n } })
        assertTrue("Hard run" in RunningCalculator.runTypes)
    }
    @Test fun optionalLoadAndDecimalPrecision() {
        assertEquals(125, AddedLoad.parse("1.25"))
        assertEquals(0, AddedLoad.parse("0"))
        assertEquals(500, AddedLoad.parse("5"))
        listOf("", "-1", "500.01", "1.234", "NaN", "1e2").forEach { assertNull(AddedLoad.parse(it)) }
    }
    @Test fun targetFreeMixedWorkout() {
        val w = FitnessCalculator.analyzeWorkout(listOf(ExerciseInput("Pull-up",null,null,listOf(8,6),listOf(0,500)), ExerciseInput("Plank",null,null,listOf(60,45))))
        assertEquals(14,w.actual); assertEquals(105,w.holdSeconds); assertEquals(4,w.sets)
        assertFalse(w.breakdownText().contains("Target")); assertTrue(w.breakdownText().contains("5 kg"))
        assertEquals("Logged",w.status)
    }
    @Test fun splitSquatBothLegsCount() {
        val w = FitnessCalculator.analyzeWorkout(listOf(ExerciseInput("Bulgarian Split Squat",null,null,listOf(10,8))))
        assertEquals(36,w.actual); assertEquals(2,w.sets); assertTrue(w.breakdownText().contains("reps/leg"))
    }
    @Test fun runWithoutTargetsOrHeartRate() {
        val r = RunningCalculator.analyze(RunInput("Easy run",500,40,0,null))
        assertNull(r.input.avgHr); assertEquals("8:00",RunningCalculator.paceText(r.paceSeconds)); assertEquals("Logged",r.status)
    }
    @Test fun runningEffortAndComparison() {
        val r = RunningCalculator.analyze(RunInput("Hard run",500,40,0,null,145,156,4))
        assertTrue(r.effortText().contains("145 bpm")); assertTrue(r.effortText().contains("156 bpm")); assertTrue(r.effortText().contains("4/10"))
        val previous = ActivityRecord("old",1000L,run=r)
        val now = ActivityRecord("new",2000L,run=r)
        assertTrue(ActivityComparison.describe(now,listOf(previous)).contains("145 bpm"))
    }
    @Test(expected=IllegalArgumentException::class) fun rejectsMaxBelowAvg() { RunningCalculator.analyze(RunInput("Easy run",500,40,0,null,150,140)) }
    @Test(expected=IllegalArgumentException::class) fun rejectsBadLoad() { FitnessCalculator.analyzeWorkout(listOf(ExerciseInput("Push-up",null,null,listOf(10),listOf(-1)))) }
    @Test(expected=IllegalArgumentException::class) fun rejectsMismatchedLoadCount() { FitnessCalculator.analyzeWorkout(listOf(ExerciseInput("Push-up",null,null,listOf(10,8),listOf(100)))) }
    @Test(expected=IllegalArgumentException::class) fun rejectsInvalidRpe() { RunningCalculator.analyze(RunInput("Easy run",500,40,0,null,rpe=11)) }
}
