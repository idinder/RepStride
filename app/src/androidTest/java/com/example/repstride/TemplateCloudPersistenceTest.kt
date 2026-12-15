package com.example.repstride

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class TemplateCloudPersistenceTest {
    @Test fun cloudEnvelopeRoundTrip(){
        val t=StrengthTemplate(name="Plan",exercises=listOf(StrengthPlanExercise("Plank",sets=2)))
        val r=TemplateCloudRecord(t.id,3,t)
        assertEquals(r,TemplateCloudCodec.parse(t.id,TemplateCloudCodec.fields(r)))
        val deleted=r.copy(revision=4,template=null)
        assertEquals(deleted,TemplateCloudCodec.parse(t.id,TemplateCloudCodec.fields(deleted)))
        assertTrue(runCatching{TemplateCloudCodec.parse(UUID.randomUUID().toString(),TemplateCloudCodec.fields(r))}.isFailure)
    }
    @Test fun staleEditorCannotOverwriteOrDeleteNewerPlan(){
        val c=InstrumentationRegistry.getInstrumentation().targetContext
        val owner="template-sync-test-${UUID.randomUUID()}";val a=StrengthPlanStore(c,owner)
        val t=StrengthTemplate(name="Original",exercises=listOf(StrengthPlanExercise("Push-up",sets=3)))
        try {
            assertTrue(a.saveExpected(t,null));val newer=t.copy(name="Newer")
            assertTrue(a.saveExpected(newer,t));assertFalse(a.saveExpected(t.copy(name="Stale"),t));assertFalse(a.deleteExpected(t))
            assertEquals(newer,a.templates().single());assertTrue(a.deleteExpected(newer));assertTrue(a.state(t.id).deleted)
            assertFalse(a.saveExpected(t,null));assertTrue(a.templates().isEmpty())
        } finally {val e=c.getSharedPreferences("repstride_strength_plans_v1",0).edit();listOf("templates:","template-cloud-base:","template-cloud-deleted:","template-cloud-status:").forEach{e.remove(it+owner)};e.commit()}
    }
}
