package ca.kpu.visitwise.core

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.view.View
import android.view.ViewGroup
import androidx.annotation.IdRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.marginBottom
import androidx.core.view.updateLayoutParams
import ca.kpu.visitwise.R
import ca.kpu.visitwise.ai.AiActivity
import ca.kpu.visitwise.home.HomeActivity
import ca.kpu.visitwise.medications.MedicationsActivity
import ca.kpu.visitwise.profile.ProfileActivity
import ca.kpu.visitwise.visits.VisitSummaryActivity
import com.google.android.material.bottomnavigation.BottomNavigationView

/**
 * The five main tabs of the bottom bar, in menu order, each with its screen.
 *
 * To add or change a tab: add the item to res/menu/menu_bottom_nav.xml, add it here, and give
 * the screen's layout the shared bar (include_bottom_nav) and call [setUpBottomNavigation].
 *
 * @property menuItemId The tab's item in res/menu/menu_bottom_nav.xml.
 * @property screen The Activity the tab opens.
 */
enum class MainTab(@IdRes val menuItemId: Int, val screen: Class<out Activity>) {
    HOME(R.id.nav_home, HomeActivity::class.java),
    MEDICATIONS(R.id.nav_medications, MedicationsActivity::class.java),
    AI(R.id.nav_ai, AiActivity::class.java),
    VISITS(R.id.nav_visits, VisitSummaryActivity::class.java),
    PROFILE(R.id.nav_profile, ProfileActivity::class.java),
    ;

    companion object {
        /** The tab for the menu item [menuItemId], or null if it is not a tab. */
        fun forMenuItem(@IdRes menuItemId: Int): MainTab? = entries.firstOrNull { it.menuItemId == menuItemId }
    }
}

/**
 * Shows [current] as selected in [bottomNav], makes the other tabs open their screens, and
 * keeps [content] clear of the bar.
 *
 * Each tab is its own Activity, as in the rest of the app. To keep Back predictable, Home always
 * stays at the bottom of the back stack with at most one other tab on top of it: switching
 * between two other tabs replaces the current one, and choosing Home returns to the existing
 * Home. So Back from any tab goes to Home, and Back from Home leaves the app. Tabs switch
 * without an animation, as tabs do, instead of sliding like a new screen.
 *
 * While the on-screen keyboard is open, the bar is hidden. The screen's root is then padded
 * by the keyboard (applySystemBarInsetsExceptTop with includeKeyboard), so a bar left showing
 * would sit on top of the keyboard and take 80dp from the little room the form has left.
 *
 * @param content The screen's main content, which the bar sits over. Its bottom margin is kept
 * equal to the bar's height, which grows with large font sizes, so the bar never hides it, and
 * drops to 0 while the bar is hidden for the keyboard.
 */
fun AppCompatActivity.setUpBottomNavigation(bottomNav: BottomNavigationView, current: MainTab, content: View) {
    keepClearOf(bottomNav, content)
    // Set before the listener, so it does not count as the user choosing this tab.
    bottomNav.selectedItemId = current.menuItemId
    bottomNav.setOnItemSelectedListener { item ->
        val target = MainTab.forMenuItem(item.itemId)
        if (target != null && target != current) openTab(target, current)
        // False keeps this screen's own tab selected; the new screen selects its tab itself.
        false
    }
    // Choosing the tab that is already open does nothing.
    bottomNav.setOnItemReselectedListener { }
}

/**
 * Keeps [content]'s bottom margin equal to the space [bar] takes, and hides [bar] while the
 * keyboard is open.
 */
private fun keepClearOf(bar: View, content: View) {
    // Called after every layout of the bar and every change of the keyboard, but only changes
    // the margin when it is wrong. Posted, because changing layout while Android is laying out
    // the screen is not allowed.
    fun matchBar() {
        val wanted = if (bar.isVisible) bar.height else 0
        if (content.marginBottom != wanted) {
            content.post {
                content.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin = wanted }
            }
        }
    }
    bar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> matchBar() }

    // This listener also replaces the bar's own one. The screen's root is already padded by the
    // navigation bar, and the bar would add that padding again (despite
    // paddingBottomSystemWindowInsets="false"), leaving an empty strip under its labels. The
    // bar's side padding for the cutout and a side navigation bar is set by the root's listener
    // in applySystemBarInsetsExceptTop instead.
    ViewCompat.setOnApplyWindowInsetsListener(bar) { _, insets ->
        bar.isVisible = !keyboardCoversBottom(insets)
        matchBar()
        insets
    }
}

/**
 * True when the on-screen keyboard takes up the bottom of the screen. Checked by height, not
 * just by "keyboard visible", because a floating keyboard or the small toolbar shown with a
 * hardware keyboard counts as visible but leaves the bottom free, and the bar should stay then.
 */
private fun keyboardCoversBottom(insets: WindowInsetsCompat): Boolean =
    insets.getInsets(WindowInsetsCompat.Type.ime()).bottom >
        insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom

/** Opens [target]'s screen and, unless this is Home, closes [current]'s. */
private fun AppCompatActivity.openTab(target: MainTab, current: MainTab) {
    val intent = Intent(this, target.screen).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
    if (target == MainTab.HOME) {
        // Returns to the Home already at the bottom of the stack instead of making a second one.
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
    startActivity(intent)
    if (current != MainTab.HOME) finishWithoutAnimation()
}

private fun Activity.finishWithoutAnimation() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        finish()
    } else {
        finish()
        // Replaced by overrideActivityTransition on Android 14, which older versions lack.
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
