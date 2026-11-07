package ca.kpu.visitwise.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.net.URI

/**
 * Android 17's runtime permission for reaching other devices on the local network, such as the
 * computer that runs Ollama for AI summaries. Without it the connection is silently dropped and
 * only times out.
 *
 * The constant comes from Android 17's SDK, but it is only a text name copied into the app, and
 * it is only ever requested on Android 17 or later ([needsLocalNetworkPermission]).
 */
@SuppressLint("InlinedApi")
const val LOCAL_NETWORK_PERMISSION: String = Manifest.permission.ACCESS_LOCAL_NETWORK

/**
 * True when reaching [url] needs [LOCAL_NETWORK_PERMISSION] and the app does not have it yet.
 *
 * Only Android 17 and later ask for it, and only for addresses off the phone: the emulator's
 * 10.0.2.2 or a computer's network address. "localhost" (a real phone after
 * "adb reverse tcp:11434 tcp:11434") stays on the phone and needs no permission.
 */
fun Context.needsLocalNetworkPermission(url: String): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN &&
        !isOnThisDevice(url) &&
        ContextCompat.checkSelfPermission(this, LOCAL_NETWORK_PERMISSION) != PackageManager.PERMISSION_GRANTED

/** True when [url] points at the phone itself (localhost or a loopback address). */
fun isOnThisDevice(url: String): Boolean {
    val host = runCatching { URI(url).host }.getOrNull()?.removeSurrounding("[", "]") ?: return false
    return host.equals("localhost", ignoreCase = true) || host.startsWith("127.") || host == "::1"
}
