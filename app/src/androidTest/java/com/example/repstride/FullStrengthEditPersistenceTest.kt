package com.example.repstride

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FullStrengthEditPersistenceTest {
    @Test fun missedExerciseRevisesOriginalWithoutDuplicate()=runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val db=Room.inMemoryDatabaseBuilder(context,RepStrideDatabase::class.java).build()
        try {
            val a=CloudLocalStore(db,"uid:edit-a");val b=CloudLocalStore(db,"uid:edit-b")
            val w=FitnessCalculator.analyzeWorkout(listOf(ExerciseInput("Push-up",null,null,listOf(12,10),listOf(0,null))),WorkoutSessionInfo("AM Monday"))
            val old=ActivityRecord("missed-exercise",1000L,workout=w);a.save(old);b.save(old)
            val edits=w.exercises.map{StrengthHistory.ExerciseEdit(it.input)}+StrengthHistory.newExercise("Plank").copy(sets=listOf(StrengthHistory.SetEdit("45","","")))
            val next=a.editWorkout(old,StrengthHistory.editFull(w,"AM Monday","",edits))
            assertEquals(old.id,next.id);assertEquals(old.timestamp,next.timestamp)
            assertEquals(w.exercises.single(),next.workout!!.exercises.first())
            assertEquals(45,next.workout!!.holdSeconds);assertEquals(1,a.snapshot().first.size)
            assertEquals(next,ActivityRecordCodec.decode(ActivityRecordCodec.encode(next)))
            assertEquals(1,b.merge(listOf(CloudActivity(next.id,next))))
            assertEquals(0,b.merge(listOf(CloudActivity(old.id,old))))
            assertEquals(next,CloudLocalStore.decode(b.snapshot().first.single()))
        } finally { db.close() }
    }
}
