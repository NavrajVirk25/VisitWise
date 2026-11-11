package ca.kpu.visitwise.visits

import android.Manifest
import android.content.DialogInterface
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.ConfirmDialogFragment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Checks that the "Ask your doctor first" dialog still works after the screen is re-created:
 * confirming records the agreement and starts listening, exactly once, and a later re-creation
 * does not deliver the answer again.
 *
 * Nothing is saved: the form is never submitted, so no visit is written to the database.
 */
@RunWith(AndroidJUnit4::class)
class RecordVisitConsentTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    /**
     * Grants the microphone up front, so confirming goes straight to listening instead of
     * opening Android's permission dialog, which a test cannot answer. The grant stays until the
     * app is uninstalled; revoking it here would stop the app's process and the test with it.
     */
    @Before
    fun grantMicrophone() {
        instrumentation.uiAutomation.grantRuntimePermission(
            instrumentation.targetContext.packageName,
            Manifest.permission.RECORD_AUDIO,
        )
    }

    @Test
    fun confirmAfterRecreate_startsListeningExactlyOnce() {
        // Counts each time listening switches on. The ViewModel outlives both re-creations, so
        // one collector sees everything. Main thread only, so a plain counter is safe.
        val watcher = CoroutineScope(Dispatchers.Main.immediate)
        var starts = 0
        ActivityScenario.launch(RecordVisitActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val listening = activity.viewModel().uiState.map { it.transcription.isListening }
                watcher.launch {
                    listening.distinctUntilChanged().collect { isListening -> if (isListening) starts++ }
                }
                activity.findViewById<View>(R.id.button_listen).performClick()
            }

            scenario.recreate()

            // The dialog delivers the click through a posted message, so wait for it to run.
            scenario.onActivity { activity ->
                activity.consentDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                // The recording dot and timer show exactly while listening.
                val isListening = activity.viewModel().uiState.value.transcription.isListening
                assertEquals(isListening, activity.findViewById<View>(R.id.layout_recording).isVisible)
                activity.viewModel().stopListening()
            }

            // An answer delivered a second time would switch listening on again here.
            scenario.recreate()
            instrumentation.waitForIdleSync()

            scenario.onActivity { activity ->
                assertTrue(activity.viewModel().uiState.value.draft.doctorAgreedToRecording)
                assertFalse(activity.supportFragmentManager.fragments.any { it is ConfirmDialogFragment })
            }
        }
        watcher.cancel()
        assertEquals(1, starts)
    }

    private fun RecordVisitActivity.consentDialog(): AlertDialog {
        val fragment = supportFragmentManager.findFragmentByTag(RecordVisitActivity.CONSENT_REQUEST_KEY)
        return (fragment as DialogFragment).dialog as AlertDialog
    }

    /** The screen's own ViewModel: the provider returns the instance the Activity already has. */
    private fun RecordVisitActivity.viewModel(): RecordVisitViewModel =
        ViewModelProvider(this, RecordVisitViewModel.Factory)[RecordVisitViewModel::class.java]
}
