package ca.kpu.visitwise.core

import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.marginLeft
import androidx.core.view.marginRight
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.kpu.visitwise.R
import ca.kpu.visitwise.profile.ProfileActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Checks that in landscape the bottom bar's background still reaches both screen edges while
 * its tab items stay clear of the display cutout and a side navigation bar.
 *
 * Landscape is simulated by sending the screen the insets a cutout on the left and a navigation
 * bar on the right would cause, so the test does not rotate the emulator.
 */
@RunWith(AndroidJUnit4::class)
class BottomNavigationSideInsetsTest {

    @Test
    fun sideInsets_padTheBarInsteadOfMovingIt() {
        ActivityScenario.launch(ProfileActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val bar = activity.findViewById<View>(R.id.bottom_nav)
                // Portrait first, so the starting padding does not depend on how the emulator
                // happens to be turned.
                activity.sendInsets(systemBars = Insets.of(0, STATUS_BAR, 0, 0), cutout = Insets.NONE)
                val portraitLeft = bar.paddingLeft
                val portraitRight = bar.paddingRight

                activity.sendInsets(
                    systemBars = Insets.of(0, STATUS_BAR, NAVIGATION_BAR, 0),
                    cutout = Insets.of(CUTOUT, 0, 0, 0),
                )

                // No margins, so the background spans the screen; padding moves the items.
                assertEquals(0, bar.marginLeft)
                assertEquals(0, bar.marginRight)
                assertEquals(portraitLeft + CUTOUT, bar.paddingLeft)
                assertEquals(portraitRight + NAVIGATION_BAR, bar.paddingRight)
            }
        }
    }

    /** Sends the screen's root these system-bar and cutout insets, as Android would. */
    private fun ProfileActivity.sendInsets(systemBars: Insets, cutout: Insets) {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(), systemBars)
            .setInsets(WindowInsetsCompat.Type.displayCutout(), cutout)
            .build()
        val screenRoot = findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        ViewCompat.dispatchApplyWindowInsets(screenRoot, insets)
    }

    private companion object {
        /** Height of the status bar, in pixels. */
        const val STATUS_BAR = 60

        /** Width of a navigation bar on the right side in landscape, in pixels. */
        const val NAVIGATION_BAR = 120

        /** Width of a camera cutout on the left side in landscape, in pixels. */
        const val CUTOUT = 90
    }
}
