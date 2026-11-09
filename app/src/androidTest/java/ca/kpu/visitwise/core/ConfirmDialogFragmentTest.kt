package ca.kpu.visitwise.core

import android.content.DialogInterface
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.kpu.visitwise.R
import ca.kpu.visitwise.profile.ProfileActivity
import ca.kpu.visitwise.settings.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Checks that a confirmation survives the Activity being re-created and reports back correctly.
 *
 * These run on real screens, so they must never confirm the screens' own dialogs: that would
 * delete or replace the device's data. The first test leaves Profile's Remove data dialog
 * unanswered. The others use [TEST_REQUEST_KEY] on SettingsActivity, which no screen listens for,
 * so pressing confirm there does nothing but reach the listener added by the test.
 */
@RunWith(AndroidJUnit4::class)
class ConfirmDialogFragmentTest {

    @Test
    fun removeDataDialog_isStillShowingAfterRecreate() {
        ActivityScenario.launch(ProfileActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.button_delete_all_data).performClick()
            }

            scenario.recreate()

            scenario.onActivity { activity ->
                val fragmentManager = activity.supportFragmentManager
                val dialog = fragmentManager.confirmDialog(ProfileActivity.REMOVE_DATA_REQUEST_KEY)
                assertTrue(dialog?.dialog?.isShowing == true)
            }
            onView(withText(R.string.profile_remove_data_dialog_title))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun confirm_afterRecreate_returnsThePayload() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { it.supportFragmentManager.showTestDialog(payload = TEST_PAYLOAD) }

            scenario.recreate()

            var received: Long? = null
            scenario.onActivity { activity ->
                val fragmentManager = activity.supportFragmentManager
                fragmentManager.setFragmentResultListener(TEST_REQUEST_KEY, activity) { _, result ->
                    received = ConfirmDialogFragment.payloadFrom(result)
                }
                fragmentManager.pressTestDialogButton(DialogInterface.BUTTON_POSITIVE)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            assertEquals(TEST_PAYLOAD, received)
        }
    }

    @Test
    fun cancel_sendsNoResult() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            var resultCount = 0
            scenario.onActivity { activity ->
                val fragmentManager = activity.supportFragmentManager
                fragmentManager.setFragmentResultListener(TEST_REQUEST_KEY, activity) { _, _ ->
                    resultCount++
                }
                fragmentManager.showTestDialog(payload = TEST_PAYLOAD)
                fragmentManager.pressTestDialogButton(DialogInterface.BUTTON_NEGATIVE)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            assertEquals(0, resultCount)
        }
    }

    @Test
    fun showOnce_whenAlreadyShowing_keepsTheFirstDialog() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val fragmentManager = activity.supportFragmentManager
                fragmentManager.showTestDialog()
                val first = fragmentManager.confirmDialog(TEST_REQUEST_KEY)

                fragmentManager.showTestDialog()

                assertEquals(1, fragmentManager.fragments.count { it is ConfirmDialogFragment })
                assertTrue(first === fragmentManager.confirmDialog(TEST_REQUEST_KEY))
            }
        }
    }

    @Test
    fun showOnce_afterStateIsSaved_showsNothing() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.CREATED)

            scenario.onActivity { activity ->
                val fragmentManager = activity.supportFragmentManager
                assertTrue(fragmentManager.isStateSaved)

                fragmentManager.showTestDialog()

                assertNull(fragmentManager.confirmDialog(TEST_REQUEST_KEY))
                assertFalse(fragmentManager.fragments.any { it is ConfirmDialogFragment })
            }
        }
    }

    private fun FragmentManager.confirmDialog(tag: String): DialogFragment? =
        findFragmentByTag(tag) as? DialogFragment

    private fun FragmentManager.showTestDialog(payload: Long? = null) {
        ConfirmDialogFragment.newInstance(
            requestKey = TEST_REQUEST_KEY,
            titleRes = R.string.settings_demo_dialog_title,
            messageRes = R.string.settings_demo_dialog_message,
            confirmRes = R.string.settings_demo_dialog_confirm,
            payload = payload,
        ).showOnce(this)
    }

    private fun FragmentManager.pressTestDialogButton(button: Int) {
        val dialog = confirmDialog(TEST_REQUEST_KEY)?.dialog as AlertDialog
        dialog.getButton(button).performClick()
    }

    private companion object {
        const val TEST_REQUEST_KEY = "test_only_request"
        const val TEST_PAYLOAD = 42L
    }
}
