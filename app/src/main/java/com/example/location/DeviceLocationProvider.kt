package com.example.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Outcome of a single location request. */
sealed interface LocationFix {
    /** [isFresh] is false when only a recent last-known position could be used. */
    data class Found(val latitude: Double, val longitude: Double, val isFresh: Boolean) : LocationFix
    data object PermissionDenied : LocationFix
    data object LocationDisabled : LocationFix
    data object Unavailable : LocationFix
}

/**
 * Asks the device for a fresh position and never hangs: Google Play location first,
 * then the platform LocationManager, then a recent last-known position. Every step is
 * bounded by a timeout, so the caller always gets an answer.
 */
class DeviceLocationProvider(private val context: Context) {

    fun hasPermission(): Boolean =
        granted(Manifest.permission.ACCESS_COARSE_LOCATION) || granted(Manifest.permission.ACCESS_FINE_LOCATION)

    fun isLocationEnabled(): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return LocationManagerCompat.isLocationEnabled(lm)
    }

    suspend fun fetch(
        playTimeoutMillis: Long = PLAY_TIMEOUT_MS,
        platformTimeoutMillis: Long = PLATFORM_TIMEOUT_MS,
    ): LocationFix {
        if (!hasPermission()) return LocationFix.PermissionDenied
        if (!isLocationEnabled()) {
            return lastKnown()?.let { LocationFix.Found(it.latitude, it.longitude, isFresh = false) }
                ?: LocationFix.LocationDisabled
        }

        val fresh = withTimeoutOrNull(playTimeoutMillis) { fromPlayServices() }
            ?: withTimeoutOrNull(platformTimeoutMillis) { fromLocationManager() }
        if (fresh != null) return LocationFix.Found(fresh.latitude, fresh.longitude, isFresh = true)

        return lastKnown()?.let { LocationFix.Found(it.latitude, it.longitude, isFresh = false) }
            ?: LocationFix.Unavailable
    }

    @SuppressLint("MissingPermission")
    private suspend fun fromPlayServices(): Location? = runCatching {
        val client = LocationServices.getFusedLocationProviderClient(context)
        suspendCancellableCoroutine<Location?> { cont ->
            val token = CancellationTokenSource()
            client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, token.token)
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                .addOnCanceledListener { if (cont.isActive) cont.resume(null) }
            cont.invokeOnCancellation { token.cancel() }
        }
    }.getOrNull()

    @SuppressLint("MissingPermission")
    private suspend fun fromLocationManager(): Location? {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        for (provider in platformProviders(lm)) {
            val loc = runCatching {
                suspendCancellableCoroutine<Location?> { cont ->
                    val signal = CancellationSignal()
                    LocationManagerCompat.getCurrentLocation(
                        lm,
                        provider,
                        signal,
                        ContextCompat.getMainExecutor(context),
                    ) { location -> if (cont.isActive) cont.resume(location) }
                    cont.invokeOnCancellation { signal.cancel() }
                }
            }.getOrNull()
            if (loc != null) return loc
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private fun lastKnown(): Location? {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val now = SystemClock.elapsedRealtimeNanos()
        return platformProviders(lm, includePassive = true)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .filter { now - it.elapsedRealtimeNanos <= MAX_LAST_KNOWN_AGE_NANOS }
            .maxByOrNull { it.elapsedRealtimeNanos }
    }

    private fun platformProviders(lm: LocationManager, includePassive: Boolean = false): List<String> {
        val enabled = runCatching { lm.getProviders(true) }.getOrDefault(emptyList())
        val preferred = buildList {
            add("fused")
            add(LocationManager.NETWORK_PROVIDER)
            if (granted(Manifest.permission.ACCESS_FINE_LOCATION)) add(LocationManager.GPS_PROVIDER)
            if (includePassive) add(LocationManager.PASSIVE_PROVIDER)
        }
        return preferred.filter { it in enabled }
    }

    private fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val PLAY_TIMEOUT_MS = 10_000L
        const val PLATFORM_TIMEOUT_MS = 8_000L

        /** A cached position older than this may be from another city, so it is not used. */
        private const val MAX_LAST_KNOWN_AGE_NANOS = 20L * 60 * 1_000_000_000
    }
}
