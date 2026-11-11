package ca.kpu.visitwise.visits

import android.view.View
import android.widget.Button
import androidx.core.view.isVisible
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.kpu.visitwise.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Checks the simplified record screen: the transcript is closed at first, Show transcript and
 * Type instead open it, and an open transcript stays open when the screen is re-created.
 *
 * Nothing is saved: the form is never submitted, so no visit is written to the database.
 */
@RunWith(AndroidJUnit4::class)
class RecordVisitScreenTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun transcript_isClosedAtFirst_andNothingShowsRecording() {
        ActivityScenario.launch(RecordVisitActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertFalse(activity.view(R.id.layout_transcript_section).isVisible)
                assertFalse(activity.view(R.id.layout_recording).isVisible)
                assertTrue(activity.view(R.id.button_type_instead).isVisible)
                assertEquals(activity.getString(R.string.record_visit_show_transcript), activity.toggleText())
            }
        }
    }

    @Test
    fun showTranscript_opensIt_andItStaysOpenAfterRecreate() {
        ActivityScenario.launch(RecordVisitActivity::class.java).use { scenario ->
            scenario.onActivity { it.view(R.id.button_toggle_transcript).performClick() }
            instrumentation.waitForIdleSync()

            scenario.recreate()

            scenario.onActivity { activity ->
                assertTrue(activity.view(R.id.layout_transcript_section).isVisible)
                assertFalse(activity.view(R.id.button_type_instead).isVisible)
                assertEquals(activity.getString(R.string.record_visit_hide_transcript), activity.toggleText())
            }
        }
    }

    @Test
    fun typeInstead_opensTheTranscriptWithTheCursorInIt() {
        ActivityScenario.launch(RecordVisitActivity::class.java).use { scenario ->
            scenario.onActivity { it.view(R.id.button_type_instead).performClick() }
            // The focus is posted, so let it run.
            instrumentation.waitForIdleSync()

            scenario.onActivity { activity ->
                assertTrue(activity.view(R.id.layout_transcript_section).isVisible)
                assertTrue(activity.view(R.id.input_transcript).hasFocus())
            }
        }
    }

    private fun RecordVisitActivity.view(id: Int): View = findViewById(id)

    private fun RecordVisitActivity.toggleText(): String =
        findViewById<Button>(R.id.button_toggle_transcript).text.toString()
}
