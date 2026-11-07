package ca.kpu.visitwise.core

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.provider.Settings
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import ca.kpu.visitwise.R
import com.google.android.material.appbar.MaterialToolbar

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
 * Pads this view by the left, right and bottom system-bar insets so its content never
 * sits under the navigation bar or a display cutout.
 *
 * The top inset is skipped because the shared toolbar's AppBarLayout already handles
 * it with android:fitsSystemWindows="true".
 *
 * @param includeKeyboard Also pad by the on-screen keyboard's height while it is open. Form
 * screens need this: drawing edge to edge stops the window shrinking for the keyboard, so
 * without it the lower fields would stay hidden behind the keyboard.
 */
fun View.applySystemBarInsetsExceptTop(includeKeyboard: Boolean = false) {
    val keyboard = if (includeKeyboard) WindowInsetsCompat.Type.ime() else 0
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        // Asking for several types returns the largest of them on each side, so the bottom
        // padding is the keyboard's height when it is open and the navigation bar's otherwise.
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or keyboard,
        )
        view.updatePadding(left = bars.left, right = bars.right, bottom = bars.bottom)
        // Returned unconsumed so the AppBarLayout inside still receives the top inset.
        insets
    }
}
