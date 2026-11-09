package ca.kpu.visitwise.core

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.marginLeft
import androidx.core.view.marginRight
import androidx.core.view.updateLayoutParams
import androidx.core.view.updateMargins
import androidx.core.view.updatePadding
import ca.kpu.visitwise.R
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView

/**
 * Draws the app edge to edge (behind the status and navigation bars) with dark
 * system-bar icons.
 *
 * The plain enableEdgeToEdge() picks light icons when the phone is in dark mode, but
 * VisitWise keeps its light colours in dark mode, so those icons would be invisible.
 */
fun ComponentActivity.enableLightEdgeToEdge() {
    // The second colour is only used on Android 8.0, which cannot draw dark
    // navigation-bar icons, so it gives the white icons a dark bar to sit on.
    val lightBars = SystemBarStyle.light(
        Color.TRANSPARENT,
        ContextCompat.getColor(this, R.color.text_primary),
    )
    enableEdgeToEdge(statusBarStyle = lightBars, navigationBarStyle = lightBars)
}

/**
 * Opens this app's page in the phone's Settings, where a permission the user refused for good
 * (Android stops asking after two refusals) can still be turned on.
 */
fun Activity.openAppSettings() {
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
}

/**
 * Makes [toolbar] this screen's app bar, shows [titleRes] as its title, and shows the
 * up arrow when [showUpArrow] is true.
 *
 * The up arrow needs no click handling here: AppCompat opens the parentActivityName
 * declared for this Activity in AndroidManifest.xml.
 */
fun AppCompatActivity.setUpToolbar(
    toolbar: MaterialToolbar,
    @StringRes titleRes: Int,
    showUpArrow: Boolean,
) {
    setSupportActionBar(toolbar)
    supportActionBar?.setTitle(titleRes)
    supportActionBar?.setDisplayHomeAsUpEnabled(showUpArrow)
}

/**
 * Keeps this screen clear of the navigation bar, the display cutout and, if asked, the keyboard,
 * while the backgrounds of the top app bar and the bottom tab bar still reach both screen edges.
 * Call it on the screen's root view, after setContentView.
 *
 * Padding the root by the side insets would push every child inward, including both bars,
 * leaving a strip of page background beside them in landscape. So the side insets are given to
 * the root's children instead:
 * - The root keeps only the bottom inset, which lifts all of its children above the navigation
 *   bar or the keyboard.
 * - The AppBarLayout and the BottomNavigationView are padded. A view's background fills its
 *   whole width and only its children move inward, so each bar stays edge to edge while its
 *   toolbar or tab items stay clear of the cutout and a side navigation bar.
 * - Every other child gets a margin. Padding would make a floating button bigger instead of
 *   moving it, and a margin leaves the padding of the lists inside these views untouched.
 *
 * The XML padding and margins are saved first and each inset is added to them, because this
 * listener runs again on every rotation and every time the keyboard opens or closes.
 *
 * The top inset is skipped because the shared toolbar's AppBarLayout already handles it with
 * android:fitsSystemWindows="true". The root sets the AppBarLayout's padding from here because
 * a listener of its own would replace the one AppBarLayout uses to read that top inset.
 *
 * The bottom bar's own insets listener is replaced by setUpBottomNavigation, so nothing else
 * sets its side padding. Its padding is set here, not there, so that it starts from the same
 * saved XML values as everything else.
 *
 * Snackbars are added later, so they are not among these children; they read the insets
 * themselves.
 *
 * @param includeKeyboard Also pad by the on-screen keyboard's height while it is open. Form
 * screens need this: drawing edge to edge stops the window shrinking for the keyboard, so
 * without it the lower fields would stay hidden behind the keyboard.
 */
fun ViewGroup.applySystemBarInsetsExceptTop(includeKeyboard: Boolean = false) {
    val keyboard = if (includeKeyboard) WindowInsetsCompat.Type.ime() else 0
    val xmlBottomPadding = paddingBottom
    val xmlSideSpacing = children.associateWith { child -> child.sideSpacing() }
    ViewCompat.setOnApplyWindowInsetsListener(this) { root, insets ->
        // Asking for several types returns the largest of them on each side, so the bottom
        // padding is the keyboard's height when it is open and the navigation bar's otherwise.
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or keyboard,
        )
        root.updatePadding(bottom = xmlBottomPadding + bars.bottom)
        xmlSideSpacing.forEach { (child, xmlSpacing) ->
            child.setSideSpacing(xmlSpacing.left + bars.left, xmlSpacing.right + bars.right)
        }
        // Returned unconsumed so the AppBarLayout inside still receives the top inset.
        insets
    }
}

/** The space a view keeps on its left and right, in pixels. */
private data class SideSpacing(val left: Int, val right: Int)

/**
 * True for the top app bar and the bottom tab bar, whose backgrounds must reach both screen
 * edges, so they take the side insets as padding instead of margins.
 */
private fun View.isEdgeToEdgeBar(): Boolean = this is AppBarLayout || this is BottomNavigationView

/** Reads this view's side padding if it is an edge-to-edge bar, otherwise its side margins. */
private fun View.sideSpacing(): SideSpacing =
    if (isEdgeToEdgeBar()) {
        SideSpacing(paddingLeft, paddingRight)
    } else {
        SideSpacing(marginLeft, marginRight)
    }

/** Sets this view's side padding if it is an edge-to-edge bar, otherwise its side margins. */
private fun View.setSideSpacing(left: Int, right: Int) {
    if (isEdgeToEdgeBar()) {
        updatePadding(left = left, right = right)
    } else {
        updateLayoutParams<ViewGroup.MarginLayoutParams> {
            updateMargins(left = left, right = right)
        }
    }
}
