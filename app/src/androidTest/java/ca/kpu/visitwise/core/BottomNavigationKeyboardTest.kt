package ca.kpu.visitwise.core

import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.marginBottom
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.kpu.visitwise.R
import ca.kpu.visitwise.profile.ProfileActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Checks that the bottom bar gets out of the way of the on-screen keyboard on a tab with text
 * fields (Profile), and comes back when the keyboard closes.
 *
 * The keyboard is simulated by sending the screen the window insets a real keyboard would
 * cause, so the test does not depend on which keyboard the device or emulator has.
 */
@RunWith(AndroidJUnit4::class)
class BottomNavigationKeyboardTest {

    @Test
    fun keyboardCoveringTheBottom_hidesTheBarAndFreesItsSpace() {
        ActivityScenario.launch(ProfileActivity::class.java).use { scenario ->
            sendInsets(scenario, keyboardVisible = true, keyboardHeight = KEYBOARD_HEIGHT)

            scenario.onActivity { activity ->
                assertFalse(activity.bar().isVisible)
                assertEquals(0, activity.content().marginBottom)
            }
        }
    }

    @Test
    fun keyboardClosing_bringsTheBarBack() {
        ActivityScenario.launch(ProfileActivity::class.java).use { scenario ->
            sendInsets(scenario, keyboardVisible = true, keyboardHeight = KEYBOARD_HEIGHT)
            sendInsets(scenario, keyboardVisible = false, keyboardHeight = 0)

            scenario.onActivity { activity ->
                val bar = activity.bar()
                assertTrue(bar.isVisible)
                assertTrue(bar.height > 0)
                assertEquals(bar.height, activity.content().marginBottom)
            }
        }
    }

    @Test
    fun floatingKeyboard_keepsTheBar() {
        // A floating keyboard, or the small toolbar shown with a hardware keyboard, counts as
        // visible but leaves the bottom of the screen free.
        ActivityScenario.launch(ProfileActivity::class.java).use { scenario ->
            sendInsets(scenario, keyboardVisible = true, keyboardHeight = 0)

            scenario.onActivity { activity ->
                assertTrue(activity.bar().isVisible)
                assertEquals(activity.bar().height, activity.content().marginBottom)
            }
        }
    }

    /** Sends the screen the insets of a keyboard [keyboardHeight] pixels tall, then waits for layout. */
    private fun sendInsets(
        scenario: ActivityScenario<ProfileActivity>,
        keyboardVisible: Boolean,
        keyboardHeight: Int,
    ) {
        scenario.onActivity { activity ->
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, SYSTEM_BAR, 0, SYSTEM_BAR))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboardHeight))
                .setVisible(WindowInsetsCompat.Type.ime(), keyboardVisible)
                .build()
            val screenRoot = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            ViewCompat.dispatchApplyWindowInsets(screenRoot, insets)
        }
        // Lets the posted margin change and the layout pass that follows it finish.
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }

    private fun ProfileActivity.bar(): View = findViewById(R.id.bottom_nav)

    private fun ProfileActivity.content(): View = findViewById(R.id.scroll_content)

    private companion object {
        /** Height of the status and navigation bars, in pixels. */
        const val SYSTEM_BAR = 60

        /** Height of a typical phone keyboard, in pixels. */
        const val KEYBOARD_HEIGHT = 900
    }
}
