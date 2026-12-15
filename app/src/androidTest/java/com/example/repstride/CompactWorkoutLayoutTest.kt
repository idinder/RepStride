package com.example.repstride

import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Inflate only; no account, database, or Firebase mutation. */
@RunWith(AndroidJUnit4::class)
class CompactWorkoutLayoutTest {
    private fun descendant(view:View,ancestor:View):Boolean {
        var p=view.parent
        while(p!=null){if(p===ancestor)return true;p=p.parent}
        return false
    }
    @Test fun controlsAreOutsideScrollAndExerciseFieldsAreRetained() {
        val inst=InstrumentationRegistry.getInstrumentation()
        inst.runOnMainSync {
            val context=ContextThemeWrapper(inst.targetContext,R.style.Theme_RepStride_Foundation)
            val inflater=LayoutInflater.from(context)
            val root=inflater.inflate(R.layout.fragment_track,null,false)
            val scroll=root.findViewById<View>(R.id.rsTrackScroll)
            val footer=root.findViewById<View>(R.id.rsWorkoutFooter)
            assertFalse(descendant(footer,scroll))
            assertTrue(descendant(root.findViewById(R.id.rsAddExercise),footer))
            assertTrue(descendant(root.findViewById(R.id.rsAnalyzeWorkout),footer))
            assertTrue(descendant(root.findViewById(R.id.rsWorkoutReport),scroll))
            assertEquals(View.GONE,root.findViewById<View>(R.id.rsSessionFields).visibility)
            assertFalse(descendant(root.findViewById(R.id.rsStrengthTemplates),root.findViewById(R.id.rsSessionFields)))
            val card=inflater.inflate(R.layout.item_rs_exercise,null,false)
            val body=card.findViewById<ViewGroup>(R.id.rsExerciseBody)
            assertEquals(View.GONE,body.visibility)
            assertFalse(descendant(card.findViewById(R.id.rsExerciseExpand),body))
            assertTrue(descendant(card.findViewById(R.id.rsSetContainer),body))
            assertTrue(descendant(card.findViewById(R.id.rsExerciseType),body))
        }
    }
}
