// SpektraCam - Privacy-First Zero-GMS Camera GPS Location Tagging Helper
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import app.spektracam.util.AppLogger

/**
 * Lightweight, GMS-free Android LocationManager helper for optional photo & video geo-tagging.
 * - Strictly opt-in (OFF by default); never requests updates unless enabled AND permission granted.
 * - Zero background battery drain: automatically unregisters on camera pause or toggle OFF.
 * - Works reliably on all China & Global OEM ROMs (ColorOS, HyperOS, OriginOS, MagicOS, OneUI, Pixel).
 */
class LocationTagHelper(private val context: Context) {

    companion object {
        private const val TAG = "LocationTagHelper"
        private const val MAX_LOCATION_AGE_MS = 30L * 60L * 1000L // 30 minutes freshness window
        private const val MIN_UPDATE_INTERVAL_MS = 15_000L
        private const val MIN_UPDATE_DISTANCE_M = 20f
    }

    private val locationManager: LocationManager? =
        runCatching { context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager }.getOrNull()

    @Volatile
    private var cachedLocation: Location? = null

    @Volatile
    private var isListening: Boolean = false

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            acceptIfBetter(location)
        }

        @Deprecated("Deprecated in Android API 29")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (!hasLocationPermission()) return
        val lm = locationManager ?: return
        seedFromLastKnown(lm)
        if (isListening) return
        val providers = buildCandidateProviders(lm)
        var attachedAny = false
        for (p in providers) {
            runCatching {
                if (lm.isProviderEnabled(p)) {
                    lm.requestLocationUpdates(
                        p,
                        MIN_UPDATE_INTERVAL_MS,
                        MIN_UPDATE_DISTANCE_M,
                        listener,
                        Looper.getMainLooper()
                    )
                    attachedAny = true
                }
            }
        }
        isListening = attachedAny
        AppLogger.i(TAG, "LocationTagHelper started (attached=$attachedAny, hasSeed=${cachedLocation != null})")
    }

    fun stop() {
        if (!isListening) return
        isListening = false
        runCatching { locationManager?.removeUpdates(listener) }
    }

    /**
     * Returns the freshest valid Location if permission is granted, refreshing from system
     * last-known cache if needed. Returns null cleanly if unavailable.
     */
    @SuppressLint("MissingPermission")
    fun latestLocation(): Location? {
        if (!hasLocationPermission()) return null
        val lm = locationManager ?: return cachedLocation
        val cur = cachedLocation
        val now = System.currentTimeMillis()
        if (cur == null || (now - cur.time) > 60_000L) {
            seedFromLastKnown(lm)
        }
        val best = cachedLocation ?: return null
        if (!best.latitude.isFinite() || !best.longitude.isFinite()) return null
        if (best.latitude == 0.0 && best.longitude == 0.0) return null
        return best
    }

    private fun buildCandidateProviders(lm: LocationManager): List<String> {
        val list = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list.add(LocationManager.FUSED_PROVIDER)
        }
        list.add(LocationManager.NETWORK_PROVIDER)
        list.add(LocationManager.GPS_PROVIDER)
        val available = runCatching { lm.allProviders }.getOrDefault(emptyList())
        return list.filter { it in available }
    }

    @SuppressLint("MissingPermission")
    private fun seedFromLastKnown(lm: LocationManager) {
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }
        val all = runCatching { lm.allProviders }.getOrDefault(emptyList())
        for (p in providers) {
            if (p !in all) continue
            val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
            acceptIfBetter(loc)
        }
    }

    private fun acceptIfBetter(candidate: Location) {
        if (!candidate.latitude.isFinite() || !candidate.longitude.isFinite()) return
        if (candidate.latitude == 0.0 && candidate.longitude == 0.0) return
        val now = System.currentTimeMillis()
        if (candidate.time > 0L && (now - candidate.time) > MAX_LOCATION_AGE_MS && cachedLocation != null) {
            return
        }
        val cur = cachedLocation
        if (cur == null) {
            cachedLocation = Location(candidate)
            return
        }
        val timeDelta = candidate.time - cur.time
        val isMuchNewer = timeDelta > 120_000L
        val isMuchOlder = timeDelta < -120_000L
        val isMoreAccurate = candidate.hasAccuracy() && (!cur.hasAccuracy() || candidate.accuracy <= cur.accuracy)
        if (isMuchNewer || (!isMuchOlder && (timeDelta > 0L || isMoreAccurate))) {
            cachedLocation = Location(candidate)
        }
    }
}
