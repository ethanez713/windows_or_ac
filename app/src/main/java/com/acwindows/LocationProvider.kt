package com.acwindows

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * On-device location using only the platform [LocationManager] + [Geocoder] — no
 * Google Play Services dependency, so the app stays buildable/installable on any
 * device and free of proprietary libs. We request precise (ACCESS_FINE_LOCATION) for
 * metre-level coordinates so the hyperlocal forecast is pinned to the actual address,
 * with COARSE alongside so Android 12+ still works if the user picks Approximate; users
 * who don't want to share location at all can still type a lat/long by hand in settings.
 */
object LocationProvider {

    /** A cached fix must be at least this accurate (metres) to reuse when precise is requested. */
    private const val PRECISE_ACCURACY_M = 100f

    /** A cached fix older than this is only used when no fresh one arrives. */
    private const val RECENT_FIX_MS = 15 * 60_000L

    /**
     * What ConfigActivity requests. FINE (precise) first with COARSE alongside so the
     * Android 12+ permission dialog shows the Precise/Approximate toggle; if the user
     * grants only Approximate we still work at city level.
     */
    val permissions = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    /**
     * Where the forecast coordinates are coming from, for the pin the app and widget show.
     *
     * Deliberately answered from the settings and the permission/provider state rather than
     * from whether the last fetch actually got a fix: without ACCESS_BACKGROUND_LOCATION the
     * widget's background refresh is handed no fix at all (see [AppConfig.loadResolved]), so
     * a per-fetch answer would flap between LIVE and UNAVAILABLE every ten minutes while
     * following the phone perfectly well. [LIVE] therefore means "set to follow the phone,
     * and able to" — a fix that is one app-launch stale is still live.
     */
    enum class LocationMode(val iconRes: Int, val label: String) {
        LIVE(R.drawable.ic_location, "Live location"),
        MANUAL(R.drawable.ic_location_off, "Manually set location"),
        UNAVAILABLE(R.drawable.ic_location_off, "Location unavailable"),
    }

    fun mode(context: Context, useDeviceLocation: Boolean): LocationMode = when {
        !useDeviceLocation -> LocationMode.MANUAL
        !hasPermission(context) || !anyProviderEnabled(context) -> LocationMode.UNAVAILABLE
        else -> LocationMode.LIVE
    }

    /** True while at least one fix source is switched on — i.e. location isn't off system-wide. */
    private fun anyProviderEnabled(context: Context): Boolean = runCatching {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }.getOrDefault(false)

    fun hasPermission(context: Context): Boolean =
        granted(context, Manifest.permission.ACCESS_COARSE_LOCATION) ||
            granted(context, Manifest.permission.ACCESS_FINE_LOCATION)

    /** True only when metre-level ACCESS_FINE_LOCATION is granted (not just Approximate). */
    fun hasPrecise(context: Context): Boolean =
        granted(context, Manifest.permission.ACCESS_FINE_LOCATION)

    private fun granted(context: Context, perm: String) =
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

    /**
     * Best-effort current location: a cached fix if it is recent, else a single fresh one
     * (bounded by [timeoutMs]), else whatever the phone last knew. Returns null when location
     * is off/denied or there has never been a fix — the caller falls back to manual entry.
     * Safe to call from the main thread (the fresh-fix listener uses the main looper).
     */
    @SuppressLint("MissingPermission")   // gated on hasPermission()
    suspend fun currentLocation(context: Context, timeoutMs: Long = 12_000): Location? {
        if (!hasPermission(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val precise = hasPrecise(context)

        val cached = lm.allProviders.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
        recentFix(cached, precise, System.currentTimeMillis())?.let { return it }
        val lastKnown = cached.maxByOrNull { it.time }

        // With precise permission prefer GPS (metre-level) for the fresh fix; fall back to
        // the coarser NETWORK provider only when GPS is unavailable (indoors, disabled).
        val provider = when {
            precise && lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> return lastKnown
        }
        return withTimeoutOrNull(timeoutMs) { singleUpdate(lm, provider) } ?: lastKnown
    }

    /**
     * The newest of [fixes] that can stand in for a fresh read: at most [RECENT_FIX_MS] old,
     * so a trip doesn't keep forecasting the city you left, and metre-level when [precise].
     */
    internal fun recentFix(fixes: List<Location>, precise: Boolean, nowMs: Long): Location? = fixes
        .filter { nowMs - it.time <= RECENT_FIX_MS }
        .filter { !precise || (it.hasAccuracy() && it.accuracy <= PRECISE_ACCURACY_M) }
        .maxByOrNull { it.time }

    @SuppressLint("MissingPermission")
    private suspend fun singleUpdate(lm: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { cont ->
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    lm.removeUpdates(this)
                    if (cont.isActive) cont.resume(location)
                }
                // Required abstract methods pre-API-30 (no-ops here).
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
                @Deprecated("Required by LocationListener pre-API-30", ReplaceWith(""))
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            }
            cont.invokeOnCancellation { lm.removeUpdates(listener) }
            // Explicit main looper → deliverable even when called off the main thread.
            lm.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
        }

    /**
     * Reverse-geocode a coordinate to a short "City, ST" (or county) label, or null if
     * no geocoder backend is present / nothing resolves. Runs off the main thread.
     */
    suspend fun placeName(context: Context, lat: Double, lon: Double): String? =
        withContext(Dispatchers.IO) {
            if (!Geocoder.isPresent()) return@withContext null
            val geo = Geocoder(context, Locale.getDefault())
            val addr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                geocodeAsync { l -> geo.getFromLocation(lat, lon, 1, l) }
            } else {
                @Suppress("DEPRECATION")
                runCatching { geo.getFromLocation(lat, lon, 1) }.getOrNull()?.firstOrNull()
            }
            addr?.let { format(it) }
        }

    /** A typed address resolved to coordinates plus the label to show for them. */
    data class Geo(val lat: Double, val lon: Double, val label: String)

    /**
     * Forward-geocode a typed address ("221B Baker St", "Austin TX", a ZIP) to
     * coordinates. Returns null when the query doesn't resolve or the device has no
     * geocoder backend — the caller keeps the hand-entered lat/long. Off the main thread.
     */
    suspend fun geocodeAddress(context: Context, query: String): Geo? =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isEmpty() || !Geocoder.isPresent()) return@withContext null
            val geo = Geocoder(context, Locale.getDefault())
            val addr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                geocodeAsync { l -> geo.getFromLocationName(q, 1, l) }
            } else {
                @Suppress("DEPRECATION")
                runCatching { geo.getFromLocationName(q, 1) }.getOrNull()?.firstOrNull()
            }
            addr?.takeIf { it.hasLatitude() && it.hasLongitude() }?.let {
                // Prefer the geocoder's own "City, ST" for the label; fall back to what
                // the user typed so the widget footer always has something to show.
                Geo(it.latitude, it.longitude, format(it) ?: q)
            }
        }

    /**
     * What a place search box means: a bare "lat, lon" pair is taken as-is (and labelled by
     * reverse lookup, else by the numbers), anything else is geocoded. Coordinates come back
     * rounded with [AppConfig.round4]. Null when nothing resolves.
     */
    suspend fun resolve(context: Context, query: String): Geo? {
        val q = query.trim()
        val typed = parseLatLon(q)
        val hit = if (typed != null) {
            val (lat, lon) = typed
            Geo(lat, lon, placeName(context, lat, lon) ?: "$lat, $lon")
        } else {
            geocodeAddress(context, q)
        } ?: return null
        return hit.copy(lat = AppConfig.round4(hit.lat), lon = AppConfig.round4(hit.lon))
    }

    fun parseLatLon(q: String): Pair<Double, Double>? {
        val parts = q.split(',', ' ').filter { it.isNotBlank() }
        if (parts.size != 2) return null
        val lat = parts[0].toDoubleOrNull() ?: return null
        val lon = parts[1].toDoubleOrNull() ?: return null
        return if (lat in -90.0..90.0 && lon in -180.0..180.0) lat to lon else null
    }

    /**
     * API 33+ geocoder calls are callback-based. [start] hands our listener to whichever
     * of getFromLocation / getFromLocationName the caller wants; both deliver the same
     * address list, so one wrapper covers forward and reverse lookups.
     */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun geocodeAsync(
        start: (Geocoder.GeocodeListener) -> Unit,
    ): Address? = withTimeoutOrNull(8_000) {
        suspendCancellableCoroutine { cont ->
            start(object : Geocoder.GeocodeListener {
                override fun onGeocode(addresses: MutableList<Address>) {
                    if (cont.isActive) cont.resume(addresses.firstOrNull())
                }
                override fun onError(errorMessage: String?) {
                    if (cont.isActive) cont.resume(null)
                }
            })
        }
    }

    /** "City, ST" — city (or county) plus state, dropping either if missing/duplicated. */
    private fun format(a: Address): String? {
        val city = a.locality ?: a.subAdminArea ?: a.subLocality
        val region = a.adminArea
        return listOfNotNull(city, region?.takeIf { it != city })
            .joinToString(", ")
            .ifBlank { null }
    }
}
