package com.example.repstride

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class StrengthPlanPersistenceTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val t=StrengthTarget(3,8,12,1,2,120)
    @Test fun templateAndPersonalTargetProfileIsolation() {
        val a="uid:test-${UUID.randomUUID()}";val b="uid:test-${UUID.randomUUID()}"
        val store=StrengthPlanStore(context,a);val other=StrengthPlanStore(context,b)
        val template=StrengthTemplate(name="AM Monday",exercises=listOf(StrengthPlanExercise("Push-up","Close",t)))
        try {
            assertTrue(store.save(template));assertEquals(listOf(template),StrengthPlanStore(context,a).templates());assertTrue(other.templates().isEmpty())
            assertTrue(store.saveTarget("Push-up","Close",t));assertEquals(t,store.target("Push-up","close"));assertNull(store.target("Push-up","Wide"));assertNull(other.target("Push-up","Close"))
            val updated=template.copy(name="Monday Push");assertTrue(store.save(updated));assertEquals(listOf(updated),store.templates());assertTrue(store.delete(updated.id));assertTrue(store.templates().isEmpty())
        } finally {store.delete(template.id);store.saveTarget("Push-up","Close",null)}
    }
    @Test fun extendedDraftAndLegacyDraftRoundTrip() {
        val old=StrengthSessionDraft.fresh().copy(exercises=listOf(DraftStrengthExercise("Push-up",sets=listOf(DraftStrengthSet("10","0","2",true)))))
        assertEquals(old,StrengthDraftCodec.decode(JSONObject(StrengthDraftCodec.encode(old).toString())))
        val newer=old.copy(exercises=listOf(old.exercises.single().copy(target=t,techniqueConsistent=true)))
        assertEquals(newer,StrengthDraftCodec.decode(JSONObject(StrengthDraftCodec.encode(newer).toString())))
        val record=newer.record();assertEquals(t,record.workout!!.exercises.single().input.strengthTarget)
        assertEquals(record,CloudActivity.parse(record.id,CloudActivity(record.id,record).fields()).record)
    }
}
