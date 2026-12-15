package com.example.repstride

import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.CheckBox
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** UI structure only: does not read or mutate the user's history. */
@RunWith(AndroidJUnit4::class)
class QuickSetLayoutTest {
    private fun descendant(view:View,ancestor:View):Boolean {
        var p=view.parent
        while(p!=null){if(p===ancestor)return true;p=p.parent}
        return false
    }
    @Test fun quickControlsAndNavigationInflate() {
        val inst=InstrumentationRegistry.getInstrumentation()
        inst.runOnMainSync {
            val inflater=LayoutInflater.from(ContextThemeWrapper(inst.targetContext,R.style.Theme_RepStride_Foundation))
            val root=inflater.inflate(R.layout.fragment_track,null,false)
            val scroll=root.findViewById<View>(R.id.rsTrackScroll)
            val nav=root.findViewById<View>(R.id.rsFocusNavigation)
            assertFalse(descendant(nav,scroll));assertEquals(View.GONE,nav.visibility)
            assertTrue(descendant(root.findViewById(R.id.rsFocusNext),nav))
            assertFalse(root.findViewById<CheckBox>(R.id.rsAutoRest).isChecked)
            assertTrue(descendant(root.findViewById(R.id.rsQuickRestStatus),root.findViewById(R.id.rsWorkoutFooter)))
            val exercise=inflater.inflate(R.layout.item_rs_exercise,null,false)
            val settings=exercise.findViewById<View>(R.id.rsExerciseSettingsPanel)
            assertEquals(View.GONE,settings.visibility)
            assertFalse(descendant(exercise.findViewById(R.id.rsSetContainer),settings))
            val row=inflater.inflate(R.layout.item_rs_set,null,false)
            for(id in listOf(R.id.rsActualReps,R.id.rsAddedLoad,R.id.rsSetRir,R.id.rsSetDone,R.id.rsSetMinus,R.id.rsSetPlus,R.id.rsCopySet,R.id.rsTimeSet,R.id.rsPreviousSet)) assertNotNull(row.findViewById<View>(id))
        }
    }
}
