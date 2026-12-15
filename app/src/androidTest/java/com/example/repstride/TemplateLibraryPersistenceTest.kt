package com.example.repstride

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class TemplateLibraryPersistenceTest {
    @Test fun legacyAndNewTemplatesRoundTrip(){
        val id=UUID.randomUUID().toString()
        val old=JSONObject("""{"id":"$id","name":"Old","exercises":[{"name":"Push-up","variation":"","sets":3}]}""")
        val t=StrengthPlanCodec.template(old);assertEquals("",t.description);assertEquals(3,t.exercises.single().sets)
        val updated=t.copy(description="Push day");assertEquals(updated,StrengthPlanCodec.template(StrengthPlanCodec.template(updated)))
    }
    @Test fun profileIsolationAndIndependentEditing(){
        val c=InstrumentationRegistry.getInstrumentation().targetContext
        val owner="template-test-${UUID.randomUUID()}";val a=StrengthPlanStore(c,owner);val b=StrengthPlanStore(c,"$owner-other")
        val t=StrengthTemplate(name="Original",exercises=listOf(StrengthPlanExercise("Push-up",sets=3)))
        try{assertTrue(a.save(t));val draft=t.start();assertTrue(a.save(t.copy(name="Edited",description="New")));assertEquals("Original",draft.name);assertEquals("Edited",a.templates().single().name);assertTrue(b.templates().isEmpty());assertTrue(a.delete(t.id));assertTrue(a.templates().isEmpty())}finally{c.getSharedPreferences("repstride_strength_plans_v1",0).edit().remove("templates:$owner").remove("templates:$owner-other").commit()}
    }
}
