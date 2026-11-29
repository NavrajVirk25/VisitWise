package ca.kpu.visitwise

import android.app.Application
import android.os.StrictMode

/**
 * Custom [Application] that Android creates once, before any Activity, when the app
 * process starts. It owns the single [AppContainer] for the whole app.
 */
class VisitWiseApp : Application() {

    /** The app-wide dependencies. Set in [onCreate] because later dependencies (Room) need a Context. */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Only debug builds, so release users never pay the cost or see the log noise.
        if (BuildConfig.DEBUG) {
            enableStrictMode()
        }
        container = AppContainer(this)
        // Here, before any screen opens, so the app lock sees every screen start and stop.
        container.appLock.start(this)
    }

    /**
     * Turns on StrictMode, which writes a warning to Logcat when the app does slow work
     * such as disk or network access on the main thread (thread policy) or leaks
     * objects such as unclosed database cursors (VM policy).
     */
    private fun enableStrictMode() {
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectAll()
                .penaltyLog()
                .build()
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectAll()
                .penaltyLog()
                .build()
        )
    }
}
