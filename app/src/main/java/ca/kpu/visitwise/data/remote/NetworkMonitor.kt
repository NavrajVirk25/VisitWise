package ca.kpu.visitwise.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** Whether the phone can reach the internet. An interface so tests can stand in for the phone. */
interface NetworkMonitor {

    /** True when the phone's network reaches the internet right now. */
    fun isOnline(): Boolean
}

/**
 * Asks Android whether the phone is online before an online lookup.
 *
 * Without this, a lookup in airplane mode waits for the connection to time out (about 15
 * seconds) and then blames a slow service. Android already knows the phone is offline, so the
 * patient can be told straight away.
 *
 * Only a "validated" network counts: one Android has itself reached the internet through. A
 * Wi-Fi that still wants a sign-in page, as in many hospitals and cafés, does not.
 *
 * @param context The application Context, which is safe to keep.
 */
class ConnectivityNetworkMonitor(context: Context) : NetworkMonitor {

    private val manager: ConnectivityManager? = context.getSystemService(ConnectivityManager::class.java)

    override fun isOnline(): Boolean {
        // Without Android's answer the lookup is simply tried, and its own error says what went wrong.
        val manager = manager ?: return true
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
