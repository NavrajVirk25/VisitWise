package ca.kpu.visitwise

import android.app.Application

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
        container = AppContainer()
    }
}
