package dev.caraalink.aa

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.HandlerThread
import kotlin.math.roundToInt

/**
 * The phone's position for Android Auto's location sensor. Android Auto asks the head unit for it once the
 * sensor is declared; with nothing sent, Google Maps can sit without a position or a map on some phones.
 */
object AaLocation {

    /** `SensorBatch{location_data}` for one fix, in the units Android Auto's `LocationData` uses. */
    fun batch(
        timeMs: Long,
        latitude: Double,
        longitude: Double,
        accuracyM: Float?,
        altitudeM: Double?,
        speedMps: Float?,
        bearingDeg: Float?,
    ): ByteArray {
        val data = AaProtobuf.Writer()
            .varint(1, timeMs * 1_000_000L) // nanoseconds
            .int(2, (latitude * 1e7).roundToInt())
            .int(3, (longitude * 1e7).roundToInt())
        accuracyM?.let { data.int(4, (it * 1e3).roundToInt()) }
        altitudeM?.let { data.int(5, (it * 1e2).roundToInt()) }
        speedMps?.let { data.int(6, (it * 1e3).roundToInt()) }
        bearingDeg?.let { data.int(7, (it * 1e6).roundToInt()) }
        return AaProtobuf.Writer().message(1, data.build()).build()
    }

    fun batch(fix: Location): ByteArray = batch(
        fix.time, fix.latitude, fix.longitude,
        fix.accuracy.takeIf { fix.hasAccuracy() },
        fix.altitude.takeIf { fix.hasAltitude() },
        fix.speed.takeIf { fix.hasSpeed() },
        fix.bearing.takeIf { fix.hasBearing() },
    )

    /** Hands every fix to [onFix] once a second while it runs, starting with the last known one. */
    class Feed(private val context: Context, private val onFix: (Location) -> Unit) {
        private var thread: HandlerThread? = null
        private val listener = LocationListener { onFix(it) }

        @Synchronized
        fun start() {
            if (thread != null || !hasPermission()) return
            val lm = context.getSystemService(LocationManager::class.java) ?: return
            val t = HandlerThread("AaLocation").apply { start() }
            try {
                val providers = lm.getProviders(true).filter { it == LocationManager.GPS_PROVIDER || it == LocationManager.NETWORK_PROVIDER }
                providers.mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }?.let(onFix)
                providers.forEach { lm.requestLocationUpdates(it, 1000L, 0f, listener, t.looper) }
                thread = t
            } catch (e: SecurityException) {
                t.quitSafely()
            }
        }

        @Synchronized
        fun stop() {
            thread?.let {
                runCatching { context.getSystemService(LocationManager::class.java).removeUpdates(listener) }
                it.quitSafely()
            }
            thread = null
        }

        private fun hasPermission() =
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
}
