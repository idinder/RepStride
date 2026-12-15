package com.example.repstride

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RestReturnButtonsTest {
    private fun buttons(view: View): List<Button> = when (view) {
        is Button -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { buttons(view.getChildAt(it)) }
        else -> emptyList()
    }

    @Test fun returnAndDismissAreSeparateActions() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            var returned = 0
            var dismissed = 0
            val page = RestFullScreen.page(instrumentation.targetContext,
                dismiss = { dismissed++ }, returnToApp = { returned++ })
            val actions = buttons(page)
            assertEquals(setOf("Return to app", "Dismiss"), actions.map { it.text.toString() }.toSet())
            assertEquals(2, actions.size)
            assertTrue(actions.single { it.text.toString() == "Return to app" }.performClick())
            assertEquals(1, returned)
            assertEquals(0, dismissed)
            assertTrue(actions.single { it.text.toString() == "Dismiss" }.performClick())
            assertEquals(1, returned)
            assertEquals(1, dismissed)
        }
    }
}
