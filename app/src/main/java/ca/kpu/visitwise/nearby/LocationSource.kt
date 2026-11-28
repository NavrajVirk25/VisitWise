package ca.kpu.visitwise.nearby

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import ca.kpu.visitwise.data.places.GeoPoint
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Where the phone is. An interface so tests can stand in for the phone's location. */
interface LocationSource {

    /** False when the patient has turned location off for the whole phone. */
    fun isLocationOn(): Boolean

    /** The phone's location now, or null when it cannot be found in time or is not allowed. */
    suspend fun currentLocation(): GeoPoint?
}

/**
 * The phone's location from Android's own LocationManager, so it works without Google Play
 * services. It uses whichever location permission the patient allowed: precise (GPS) or
 * approximate (network).
 *
 * @param context The application Context, which is safe to keep.
 */
class DeviceLocationSource(private val context: Context) : LocationSource {

    private val manager: LocationManager? = context.getSystemService(LocationManager::class.java)

    override fun isLocationOn(): Boolean = manager != null && LocationManagerCompat.isLocationEnabled(manager)

    /**
     * A recent last-known location if there is one, since it is instant; otherwise a new fix,
     * waiting at most [FIX_TIMEOUT_MILLIS]; otherwise any last-known location, however old.
     */
    override suspend fun currentLocation(): GeoPoint? {
        val manager = manager ?: return null
        val providers = usableProviders(manager)
        if (providers.isEmpty()) return null
        val lastKnown = providers.mapNotNull { lastKnown(manager, it) }.maxByOrNull { it.elapsedRealtimeNanos }
        val location = lastKnown?.takeIf { it.ageMillis() < RECENT_MILLIS }
            ?: withTimeoutOrNull(FIX_TIMEOUT_MILLIS) { firstFix(manager, providers) }
            ?: lastKnown
        return location?.let { GeoPoint(it.latitude, it.longitude) }
    }

    /**
     * Asks every provider at once and takes the first fix, then stops the others.
     *
     * Asking only the "best" one is not enough: the fused provider may never answer a
     * battery-saving request (the emulator's never does), while GPS or the network would.
     */
    private suspend fun firstFix(manager: LocationManager, providers: List<String>): Location? = coroutineScope {
        val first = CompletableDeferred<Location?>()
        val attempts = providers.map { provider ->
            launch { freshFix(manager, provider)?.let { first.complete(it) } }
        }
        // Every provider answered without a location: give up rather than wait for the timeout.
        launch {
            attempts.joinAll()
            first.complete(null)
        }
        first.await().also { coroutineContext.cancelChildren() }
    }

    /**
     * The turned-on providers this app may use, best first. Only precise location may use GPS;
     * the fused provider (Android 12 and newer) and the network provider take either permission.
     */
    private fun usableProviders(manager: LocationManager): List<String> {
        val precise = isGranted(Manifest.permission.ACCESS_FINE_LOCATION)
        if (!precise && !isGranted(Manifest.permission.ACCESS_COARSE_LOCATION)) return emptyList()
        return buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            if (precise) add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }.filter { it in manager.allProviders && manager.isProviderEnabled(it) }
    }

    // Each call below is reached only after usableProviders() found a location permission. Lint
    // cannot follow that, and the patient can still take the permission away in between, so a
    // SecurityException is treated as "no location".
    @SuppressLint("MissingPermission")
    private fun lastKnown(manager: LocationManager, provider: String): Location? =
        try {
            manager.getLastKnownLocation(provider)
        } catch (e: SecurityException) {
            null
        }

    @SuppressLint("MissingPermission")
    private suspend fun freshFix(manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(
                    manager,
                    provider,
                    signal,
                    ContextCompat.getMainExecutor(context),
                ) { location -> if (continuation.isActive) continuation.resume(location) }
            } catch (e: SecurityException) {
                continuation.resume(null)
            }
        }

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun Location.ageMillis(): Long =
        (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / NANOS_PER_MILLI

    private companion object {
        /** A last-known location younger than this is used as it is. */
        const val RECENT_MILLIS = 2 * 60 * 1000L

        /** How long to wait for a new fix; GPS indoors may never get one. */
        const val FIX_TIMEOUT_MILLIS = 20_000L

        const val NANOS_PER_MILLI = 1_000_000L
    }
}
