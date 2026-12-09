package com.example.repstride

import org.junit.Assert.*
import org.junit.Test

class ActivityNamingTest {
    private fun workout(vararg names: String, legacy: Boolean = false): ActivityRecord = ActivityRecord(
        workout = FitnessCalculator.analyzeWorkout(names.map {
            ExerciseInput(it, if (legacy) 2 else null, if (legacy) 10 else null, listOf(8, 7))
        })
    )

    @Test fun singleExerciseUsesName() {
        assertEquals("Pull-up", workout("Pull-up").title)
        assertEquals("Plank", workout("Plank").title)
    }
    @Test fun multiExerciseUsesOrderedNames() {
        assertEquals("Pull-up + Push-up + Decline Push-up", workout("Pull-up", "Push-up", "Decline Push-up").title)
    }
    @Test fun legacyWorkoutUsesName() {
        assertEquals("Calf Raises", workout("Calf Raises", legacy = true).title)
    }
    @Test fun everyRunTypeRetainsItsName() {
        assertEquals(8, RunningCalculator.runTypes.size)
        RunningCalculator.runTypes.forEach { type ->
            assertEquals(type, ActivityRecord(run = RunningCalculator.analyze(RunInput(type, 300, 30, 0, null))).title)
        }
    }
    @Test fun briskWalkingMetricsAndFilter() {
        val record = ActivityRecord(run = RunningCalculator.analyze(RunInput("Brisk Walking", 300, 30, 0, null, 120, 135, 3)))
        assertEquals(600.0, record.run!!.paceSeconds, 0.0)
        assertEquals(6.0, record.run.speedKmh, 0.0)
        assertTrue(HistoryFilter.all.single { it.kind == HistoryFilter.Kind.RUN_TYPE && it.name == "Brisk Walking" }.matches(record))
        assertFalse(HistoryFilter.all.single { it.kind == HistoryFilter.Kind.RUN_TYPE && it.name == "Easy run" }.matches(record))
        assertEquals(120, record.run.input.avgHr)
        assertTrue(ShareText.activity(record).contains("Brisk Walking"))
    }
    @Test fun briskWalkingComparisonUsesSameTypeOnly() {
        val priorWalk = ActivityRecord("walk", 1000, run = RunningCalculator.analyze(RunInput("Brisk Walking", 300, 33, 0, null)))
        val priorRun = ActivityRecord("run", 2000, run = RunningCalculator.analyze(RunInput("Easy run", 300, 20, 0, null)))
        val now = ActivityRecord("now", 3000, run = RunningCalculator.analyze(RunInput("Brisk Walking", 300, 30, 0, null)))
        assertTrue(ActivityComparison.describe(now, listOf(priorRun, priorWalk)).contains("1:00 min/km faster"))
    }
}
