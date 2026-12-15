package com.example.repstride

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BackgroundRestPersistenceTest {
    @Test fun countdownSurvivesNewStoreAndIsIsolatedByOwner() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val owner="test-rest-${UUID.randomUUID()}"
        val other="$owner-other"
        val prefs=context.getSharedPreferences("repstride_background_rest_v1",Context.MODE_PRIVATE)
        try {
            val store=BackgroundRestStore(context,owner)
            val clock=store.clock()
            val timer=RestTimer(120000L);timer.start(clock.elapsedMs)
            val snapshot=BackgroundRestState.capture(timer,true,"2",true,clock)
            assertTrue(store.save(snapshot))
            val reopened=BackgroundRestStore(context,owner).load()!!
            assertEquals(snapshot,reopened)
            val later=clock.copy(elapsedMs=clock.elapsedMs+40000L,wallMs=clock.wallMs+40000L)
            assertEquals(80000L,reopened.timerAt(later).remaining(later.elapsedMs))
            assertNull(BackgroundRestStore(context,other).load())
            val reset=RestTimer(90000L)
            assertTrue(store.save(BackgroundRestState.capture(reset,false,"1.5",false,later)))
            val saved=BackgroundRestStore(context,owner).load()!!
            assertFalse(saved.started);assertEquals(90000L,saved.remainingMs);assertEquals("1.5",saved.inputMinutes)
        } finally {
            val edit=prefs.edit();prefs.all.keys.filter { it.startsWith("$owner:") || it.startsWith("$other:") }.forEach { edit.remove(it) };edit.commit()
        }
    }
}
