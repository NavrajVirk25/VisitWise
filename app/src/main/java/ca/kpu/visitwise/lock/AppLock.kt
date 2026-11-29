package ca.kpu.visitwise.lock

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.core.view.isInvisible
import ca.kpu.visitwise.data.repository.SettingsRepository
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.time.Clock

/**
 * The optional app lock. When the patient has turned it on, the app asks for their fingerprint,
 * face or the phone's PIN on a cold start and when it comes back after [LOCK_TIMEOUT] or more in
 * the background.
 *
 * This is the one place that decides. It watches every screen through Android's
 * ActivityLifecycleCallbacks, so no screen needs lock code of its own. ProcessLifecycleOwner
 * would also tell when the app comes and goes, but the app would have to add the
 * lifecycle-process library just for it.
 *
 * The app is in the foreground while at least one of its screens is started. A permission
 * dialog only pauses the screen behind it, so it never counts as leaving the app.
 *
 * When locked, [LockActivity] opens over whichever screen is showing. A whole screen on top,
 * rather than a cover drawn inside each screen, also hides any dialog that was open, so nothing
 * can be tapped until the patient unlocks.
 *
 * While the lock is on, the app is also hidden in the recent apps list. Android takes that
 * picture as the app leaves, before anyone knows whether it will be away long enough to lock,
 * so it is hidden whenever the lock is on. See [hideInRecents].
 *
 * @param clock Source of "now" for the time away.
 */
class AppLock(
    private val settingsRepository: SettingsRepository,
    private val screenLock: ScreenLock,
    clock: Clock,
) : Application.ActivityLifecycleCallbacks {

    private val state = AppLockState(clock)

    /** The screens that are started now, so a change of the switch reaches them straight away. */
    private val startedActivities = mutableListOf<Activity>()

    /** The saved switch, or null until it has been read for the first time. */
    private var savedEnabled: Boolean? = null

    /** True when the lock is on and can work, worked out again each time the app comes back. */
    private var isEnabled = false

    /** True from the moment the app locks until the patient unlocks it. */
    val isLocked: Boolean get() = state.isLocked

    /**
     * Starts watching the app's screens and the saved switch. Called once, from VisitWiseApp,
     * before any screen opens.
     */
    fun start(application: Application) {
        application.registerActivityLifecycleCallbacks(this)
        // Reads the switch straight away, so it is usually known before the first screen starts.
        // The scope lives as long as the app process, like this object.
        MainScope().launch {
            settingsRepository.observeAppLockEnabled().collect { enabled ->
                savedEnabled = enabled
                // Turning the switch on or off in Settings hides or shows the app in recent apps
                // at once. Turning it on never locks the screen the patient is on.
                isEnabled = enabled && screenLock.isSet()
                startedActivities.forEach(::hideInRecents)
            }
        }
    }

    /** Unlocks the app. Called by [LockActivity] once the patient has proved who they are. */
    fun unlock() {
        state.unlock()
    }

    override fun onActivityStarted(activity: Activity) {
        startedActivities += activity
        if (startedActivities.size == 1) {
            isEnabled = readSavedEnabled() && screenLock.isSet()
            state.onForeground(isEnabled)
        }
        // A patient who removed the phone's screen lock (which itself needs the PIN) could
        // never unlock, so the lock lets them in rather than shutting them out for good.
        if (state.isLocked && !screenLock.isSet()) state.unlock()
        hideInRecents(activity)
        val mustCover = state.isLocked && activity !is LockActivity
        // Hidden first, so the screen cannot show for a moment before the lock screen covers it.
        // Shown again when the screen starts after the patient unlocks.
        activity.findViewById<View>(android.R.id.content)?.isInvisible = mustCover
        if (mustCover && !activity.isFinishing) {
            // No animation, so the screen below cannot be seen sliding away.
            activity.startActivity(
                Intent(activity, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION),
            )
        }
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities -= activity
        // A rotation also passes through here with no screen started, but only for a moment,
        // which is far too short to lock.
        if (startedActivities.isEmpty()) state.onBackground()
    }

    override fun onActivityDestroyed(activity: Activity) {
        // Normally gone already in onActivityStopped; this makes sure no screen is kept by mistake.
        startedActivities -= activity
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    /**
     * The saved switch. On a cold start the first screen can start before the first read has
     * finished; it then waits for that read, because the decision must be made before the
     * screen is drawn. The file is a few bytes and is read on DataStore's own thread, so the
     * wait is a few milliseconds at most and happens at most once.
     */
    private fun readSavedEnabled(): Boolean =
        savedEnabled ?: runBlocking { settingsRepository.observeAppLockEnabled().first() }

    /**
     * Hides [activity] in the recent apps list while the lock is on, and shows it again when the
     * lock is turned off.
     *
     * Android 13 (API 33) and newer can hide just the recent apps picture with
     * setRecentsScreenshotEnabled(false), which keeps screenshots working, for example to show a
     * medication list to someone. Older versions have no such option, so they use FLAG_SECURE,
     * which also blocks screenshots and screen recording while the lock is on.
     */
    private fun hideInRecents(activity: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.setRecentsScreenshotEnabled(!isEnabled)
        } else if (isEnabled) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
