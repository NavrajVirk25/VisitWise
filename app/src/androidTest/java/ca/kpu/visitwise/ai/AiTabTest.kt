package ca.kpu.visitwise.ai

import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.kpu.visitwise.BuildConfig
import ca.kpu.visitwise.R
import ca.kpu.visitwise.healthinfo.HealthInfoActivity
import ca.kpu.visitwise.visits.VisitSummaryActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Checks the simplified AI tab and where Look up a word moved to (the Visits tab's top bar).
 *
 * These run on the app's own data, which may or may not hold visits, and with or without Ollama
 * running on the computer, so they check what must hold either way.
 */
@RunWith(AndroidJUnit4::class)
class AiTabTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun status_isAlwaysAShortWord_andNeverTheModelName() {
        ActivityScenario.launch(AiActivity::class.java).use { scenario ->
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                val status = activity.findViewById<TextView>(R.id.text_server_status).text.toString()
                val words = listOf(
                    R.string.ai_status_checking,
                    R.string.ai_status_ready,
                    R.string.ai_status_not_running,
                    R.string.ai_status_not_ready,
                    R.string.ai_status_needs_permission,
                ).map(activity::getString)
                assertTrue(status in words)
                assertFalse(status.contains(BuildConfig.OLLAMA_MODEL))
            }
        }
    }

    @Test
    fun showsEitherVisitsToSummarize_orAnEmptyMessage() {
        ActivityScenario.launch(AiActivity::class.java).use { scenario ->
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                val hasRows = activity.findViewById<LinearLayout>(R.id.list_visits).childCount > 0
                val empty = activity.findViewById<TextView>(R.id.text_empty)
                val emptyMessages = listOf(R.string.ai_no_visits, R.string.ai_all_summarized).map(activity::getString)
                assertTrue(hasRows != empty.isVisible)
                if (empty.isVisible) assertTrue(empty.text.toString() in emptyMessages)
            }
        }
    }

    @Test
    fun visitsTabSearchIcon_opensLookUpAWord() {
        val monitor = instrumentation.addMonitor(HealthInfoActivity::class.java.name, null, false)
        ActivityScenario.launch(VisitSummaryActivity::class.java).use {
            onView(withId(R.id.action_look_up_word)).perform(click())

            val opened = instrumentation.waitForMonitorWithTimeout(monitor, OPEN_TIMEOUT_MILLIS)
            assertNotNull(opened)
            // Word mode: no medicine was passed in.
            assertFalse(opened!!.intent.hasExtra(HealthInfoActivity.EXTRA_MEDICATION_ID))
            opened.finish()
        }
        instrumentation.removeMonitor(monitor)
    }

    private companion object {
        const val OPEN_TIMEOUT_MILLIS = 5_000L
    }
}
