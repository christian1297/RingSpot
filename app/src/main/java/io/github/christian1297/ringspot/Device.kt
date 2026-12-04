package io.github.christian1297.ringspot

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager

/** Small wrappers around the system services RingSpot uses. */
object Device {

    fun ringer(context: Context): RingerSituation {
        val am = context.getSystemService(AudioManager::class.java)
        val nm = context.getSystemService(NotificationManager::class.java)
        val mode = when (am.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> RingMode.LOUD
            AudioManager.RINGER_MODE_VIBRATE -> RingMode.VIBRATE
            else -> null
        }
        val filter = nm.currentInterruptionFilter
        val dnd = filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        return RingerSituation(mode, dnd)
    }

    /**
     * Sets the ringer mode. Normal <-> vibrate needs no special access. Returns false if the
     * system refused (Do Not Disturb became active in between).
     */
    fun setRinger(context: Context, mode: RingMode): Boolean {
        val am = context.getSystemService(AudioManager::class.java)
        return try {
            am.ringerMode = when (mode) {
                RingMode.LOUD -> AudioManager.RINGER_MODE_NORMAL
                RingMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
            }
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /**
     * Name of the connected Wi-Fi, or null if not connected or not readable (permission missing,
     * location off). Tested on the device: only the older WifiManager call returns the name in the
     * background; NetworkCapabilities hides it.
     */
    @Suppress("DEPRECATION")
    fun currentSsid(context: Context): String? {
        val ssid = context.getSystemService(WifiManager::class.java).connectionInfo?.ssid ?: return null
        if (ssid == WifiManager.UNKNOWN_SSID || ssid.isBlank()) return null
        return Engine.normalizeSsid(ssid)
    }

    // allNetworks is deprecated, but it is the only one shot query that also sees a Wi-Fi without
    // internet (activeNetwork may be mobile data then). A callback would mean a permanent registration.
    @Suppress("DEPRECATION")
    fun isOnWifi(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
    }

    /** True if the default network is a Wi-Fi, i.e. one with working internet. */
    fun isDefaultWifi(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    fun hasFineLocation(context: Context) = granted(context, Manifest.permission.ACCESS_FINE_LOCATION)

    fun hasBackgroundLocation(context: Context) = granted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    fun hasNotificationPermission(context: Context) = granted(context, Manifest.permission.POST_NOTIFICATIONS)

    fun isLocationOn(context: Context) = context.getSystemService(LocationManager::class.java).isLocationEnabled

    /**
     * True when Android holds the app back in the background: battery usage set to "Restricted" by
     * the user, or the strictest standby bucket. Events then arrive late or not at all. Both
     * queries are about the own app and need no permission.
     */
    fun isBackgroundRestricted(context: Context): Boolean =
        context.getSystemService(ActivityManager::class.java).isBackgroundRestricted ||
            context.getSystemService(UsageStatsManager::class.java).appStandbyBucket == UsageStatsManager.STANDBY_BUCKET_RESTRICTED

    /**
     * True while "Pause app activity if unused" is on for RingSpot. Android then takes the
     * permissions away and deletes alarms and jobs once the app has not been opened for a few
     * months. RingSpot runs without being opened, so it is hit by exactly that. No permission needed.
     */
    fun canBeHibernated(context: Context): Boolean = !context.packageManager.isAutoRevokeWhitelisted

    private fun granted(context: Context, permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
}
