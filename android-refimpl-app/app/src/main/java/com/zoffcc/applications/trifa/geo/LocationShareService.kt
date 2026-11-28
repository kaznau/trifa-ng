package com.zoffcc.applications.trifa.geo

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import com.zoffcc.applications.trifa.MapActivity
import com.zoffcc.applications.trifa.R
import com.zoffcc.applications.trifa.geoloc.GeoPosition

/**
 * Foreground service that publishes the own position to the friends the user
 * explicitly shares with.
 *
 * Design notes:
 *  - It is a *location* foreground service (`android:foregroundServiceType="location"`),
 *    which is the only legal way to keep receiving fixes on Android 10+ while the
 *    app is not in the foreground.
 *  - It refuses to run without a single enabled share target. Location privacy
 *    is opt-in, so a stale "running" notification without consent would be wrong.
 *  - It stops itself when the last share target is revoked, so the user can
 *    always end sharing from the notification or from the map screen.
 */
class LocationShareService : Service() {

    private var locationManager: LocationManager? = null
    private var listener: LocationListenerCompat? = null
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        GeoShareEngine.init(this)
        locationManager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSharing()
            return START_NOT_STICKY
        }

        if (GeoShareEngine.policy().enabledFriends().isEmpty()) {
            Log.i(TAG, "no share target, not starting the foreground service")
            stopSelf()
            return START_NOT_STICKY
        }

        if (!hasLocationPermission(this)) {
            Log.w(TAG, "location permission missing, refusing to start sharing")
            stopSelf()
            return START_NOT_STICKY
        }

        startInForeground()
        if (!started) {
            started = true
            requestLocationUpdates()
        }
        // Never restart silently after a kill: consent and the friend list may
        // have changed in the meantime.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        removeLocationUpdates()
        started = false
        super.onDestroy()
    }

    // ------------------------------------------------------------------

    private fun startInForeground() {
        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MapActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopSharing = PendingIntent.getService(
            this,
            1,
            Intent(this, LocationShareService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val shareCount = GeoShareEngine.policy().enabledFriends().size
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_location)
            .setContentTitle(getString(R.string.geo_service_title))
            .setContentText(resources.getQuantityString(R.plurals.geo_service_text, shareCount, shareCount))
            .setContentIntent(openApp)
            .addAction(0, getString(R.string.geo_stop_sharing), stopSharing)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.geo_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.geo_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun requestLocationUpdates() {
        val manager = locationManager ?: return
        val locationListener = object : LocationListenerCompat {
            override fun onLocationChanged(location: Location) {
                onNewLocation(location)
            }

            override fun onProviderEnabled(provider: String) {
                Log.i(TAG, "provider enabled: $provider")
            }

            override fun onProviderDisabled(provider: String) {
                Log.i(TAG, "provider disabled: $provider")
            }
        }
        listener = locationListener

        val request = LocationRequestCompat.Builder(UPDATE_INTERVAL_MS)
            .setMinUpdateIntervalMillis(UPDATE_INTERVAL_MS)
            .setMinUpdateDistanceMeters(UPDATE_MIN_DISTANCE_M)
            .build()
        for (provider in PROVIDERS) {
            try {
                if (manager.isProviderEnabled(provider)) {
                    LocationManagerCompat.requestLocationUpdates(
                        manager,
                        provider,
                        request,
                        locationListener,
                        Looper.getMainLooper(),
                    )
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "no permission for provider $provider")
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "provider $provider not available: ${e.message}")
            } catch (e: Exception) {
                Log.w(TAG, "could not listen to $provider: ${e.javaClass.simpleName}")
            }
        }

        // Seed the map with the last known fix so the user sees something
        // immediately instead of an empty map.
        try {
            val providers = manager.getProviders(true)
            var best: Location? = null
            for (provider in providers) {
                val candidate = manager.getLastKnownLocation(provider) ?: continue
                if (best == null || candidate.time > best.time) best = candidate
            }
            best?.let { onNewLocation(it) }
        } catch (e: SecurityException) {
            Log.w(TAG, "last known location not readable")
        } catch (e: Exception) {
            Log.w(TAG, "last known location failed: ${e.javaClass.simpleName}")
        }
    }

    private fun onNewLocation(location: Location) {
        val position = GeoPosition(
            latitude = location.latitude,
            longitude = location.longitude,
            altitudeMeters = if (location.hasAltitude()) location.altitude.toFloat() else 0f,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy else -1f,
            timestampMillis = if (location.time > 0) location.time else System.currentTimeMillis(),
            provider = location.provider ?: GeoPosition.UNKNOWN_PROVIDER,
            bearingDegrees = if (location.hasBearing()) location.bearing else null,
            speedMetersPerSecond = if (location.hasSpeed()) location.speed else null,
        )
        if (!position.isUsable) return
        if (GeoShareEngine.policy().enabledFriends().isEmpty()) {
            // The last target was revoked while we were running.
            stopSharing()
            return
        }
        GeoShareEngine.shareOwnPosition(position)
    }

    private fun removeLocationUpdates() {
        val manager = locationManager ?: return
        val locationListener = listener ?: return
        try {
            LocationManagerCompat.removeUpdates(manager, locationListener)
        } catch (e: Exception) {
            Log.w(TAG, "could not remove location updates: ${e.javaClass.simpleName}")
        }
        listener = null
    }

    private fun stopSharing() {
        removeLocationUpdates()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    companion object {
        private const val TAG = "trifa.LocationShare"
        const val ACTION_START = "com.zoffcc.applications.trifa.geo.START_SHARING"
        const val ACTION_STOP = "com.zoffcc.applications.trifa.geo.STOP_SHARING"
        private const val CHANNEL_ID = "trifa_location_sharing"
        private const val NOTIFICATION_ID = 0x6E01
        private const val UPDATE_INTERVAL_MS = 5_000L
        private const val UPDATE_MIN_DISTANCE_M = 5f
        private val PROVIDERS = arrayOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )

        fun hasLocationPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED

        /** Starts (or keeps) sharing. Safe to call repeatedly. */
        fun start(context: Context) {
            val intent = Intent(context, LocationShareService::class.java).setAction(ACTION_START)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                // Background start restrictions (Android 12+): when this fails
                // the user is not in the foreground, so the map screen will
                // start the service on its next resume.
                Log.w(TAG, "could not start sharing service: ${e.javaClass.simpleName}")
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, LocationShareService::class.java).setAction(ACTION_STOP)
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "could not stop sharing service: ${e.javaClass.simpleName}")
            }
        }
    }
}
