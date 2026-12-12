package dev.caraalink.aa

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
import java.util.TimeZone
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Day/night for AA's night-mode sensor.
 *
 * Android Auto picks its theme from the night-mode sensor event, and this is the only thing that
 * sends one. It used to answer "unknown" (null) whenever no location had been cached -- permission
 * not granted, GPS off, or nothing had asked for a fix yet -- and the caller then sent nothing at
 * all, so a session started at night stayed on the day theme until the next reconnect.
 *
 * Two things make it always answer:
 *  - a missing or stale fix is refreshed in the background, throttled, because the sensor is polled
 *    every few seconds and a GPS request per poll would be absurd;
 *  - with no location at all it falls back to the sun's position at the time zone's standard
 *    meridian, assuming the equator. In Indonesia that is within minutes of the real sunset; far
 *    north or south it can be an hour off, which is still far better than "always day".
 */
object NightMode {

    /** Older than this and a refresh is started; the old fix keeps answering meanwhile. */
    private const val STALE_MS = 6 * 60 * 60 * 1000L

    /** Floor between two location requests, so a 5 s sensor tick cannot become a GPS loop. */
    private const val REFRESH_MIN_INTERVAL_MS = 10 * 60 * 1000L

    @Volatile private var freshLocation: Location? = null
    @Volatile private var lastRefreshAt = 0L

    /**
     * Never null: the real sun position when a location is known, a time-zone estimate otherwise.
     *
     * Safe to call from any thread, and never blocks -- the refresh is asynchronous.
     */
    fun current(context: Context): Boolean {
        val now = System.currentTimeMillis()
        val location = bestLocation(context)
        if (location == null || now - location.time > STALE_MS) refresh(context, now)
        return if (location != null) {
            isNight(location.latitude, location.longitude, now)
        } else {
            isNightByTimeZone(now, TimeZone.getDefault())
        }
    }

    /**
     * Fallback without a location: the time zone's standard meridian (UTC offset x 15 degrees) is
     * treated as the longitude, and the latitude as the equator. Good enough to flip the theme at
     * roughly the right time; no location permission is involved.
     */
    fun isNightByTimeZone(epochMillis: Long, timeZone: TimeZone): Boolean {
        val offsetHours = timeZone.rawOffset / 3_600_000.0
        return isNight(0.0, offsetHours * 15.0, epochMillis)
    }

    private fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** The freshest fix this object has seen, or whatever the system cached. */
    @SuppressLint("MissingPermission")
    private fun bestLocation(context: Context): Location? {
        val fresh = freshLocation
        if (!hasPermission(context)) return fresh
        val lm = context.getSystemService(LocationManager::class.java) ?: return fresh
        val cached = try {
            lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
        } catch (e: Exception) {
            // A permission change or a dead provider is not worth losing the fallback over.
            null
        }
        return listOfNotNull(fresh, cached).maxByOrNull { it.time }
    }

    @SuppressLint("MissingPermission")
    private fun refresh(context: Context, now: Long) {
        if (now - lastRefreshAt < REFRESH_MIN_INTERVAL_MS || !hasPermission(context)) return
        lastRefreshAt = now
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) } ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                lm.getCurrentLocation(provider, null, context.mainExecutor) { location ->
                    if (location != null) freshLocation = location
                }
            } else {
                // On API 29 the listener's methods are still abstract: a lambda-only listener
                // crashes there, so every one of them is written out.
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        freshLocation = location
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

                    override fun onProviderEnabled(provider: String) {}

                    override fun onProviderDisabled(provider: String) {}
                }
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            }
        } catch (e: Exception) {
            // No fix this round; the time-zone fallback keeps answering.
        }
    }

    /** Sun below the standard sunset altitude (-0.833°). Low-precision Astronomical Almanac formula. */
    fun isNight(latitude: Double, longitude: Double, epochMillis: Long): Boolean {
        val n = epochMillis / 86_400_000.0 + 2440587.5 - 2451545.0
        val meanLongitude = 280.460 + 0.9856474 * n
        val anomaly = Math.toRadians(357.528 + 0.9856003 * n)
        val eclipticLongitude = Math.toRadians(meanLongitude + 1.915 * sin(anomaly) + 0.020 * sin(2 * anomaly))
        val obliquity = Math.toRadians(23.439 - 0.0000004 * n)
        val declination = asin(sin(obliquity) * sin(eclipticLongitude))
        val rightAscension = Math.toDegrees(atan2(cos(obliquity) * sin(eclipticLongitude), cos(eclipticLongitude)))
        val siderealDegrees = (18.697374558 + 24.06570982441908 * n) * 15
        val hourAngle = Math.toRadians(siderealDegrees + longitude - rightAscension)
        val lat = Math.toRadians(latitude)
        val altitude = Math.toDegrees(asin(sin(lat) * sin(declination) + cos(lat) * cos(declination) * cos(hourAngle)))
        return altitude < -0.833
    }
}
