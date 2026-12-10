package com.example.repstride

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RunningPresetPersistenceTest {
    @Test fun createReuseUpdateDeleteWithoutChangingPerformanceOrRealPresets() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="rs_preset_test_${UUID.randomUUID()}"
        val owner=ActiveProfile.key()
        val config=IntervalConfiguration("Example",IntervalMeasure(IntervalUnit.DISTANCE,400),IntervalMeasure(IntervalUnit.TIME,90),6,4,600,300,RecoveryType.JOGGING,true)
        try {
            val store=IntervalPresetStore(context,owner,name)
            assertTrue(store.load().isEmpty())
            store.save(config,"My preset",false)
            val reloaded=IntervalPresetStore(context,owner,name).load().single()
            assertEquals(IntervalMeasure(IntervalUnit.DISTANCE,400),reloaded.work)
            assertEquals(0,reloaded.completedRounds)
            assertNull(reloaded.finalRecovery)
            try { store.save(config,"my preset",false); fail("Expected duplicate name rejection") } catch (_:IllegalArgumentException) {}
            store.save(config.copy(plannedRounds=8),"My preset",true)
            assertEquals(8,store.load().single().plannedRounds)
            store.delete("my preset")
            assertTrue(store.load().isEmpty())
        } finally { context.getSharedPreferences(name,android.content.Context.MODE_PRIVATE).edit().clear().commit() }
    }
}
