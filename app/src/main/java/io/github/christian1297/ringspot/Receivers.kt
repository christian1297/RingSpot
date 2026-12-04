package io.github.christian1297.ringspot

import android.app.job.JobParameters
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingEvent

/** W+: a Wi-Fi network became available (one-shot registration, see [Arming]). */
class WifiReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Keep the chain going: the "Wi-Fi lost" job registers W+ again.
        Arming.scheduleWifiLostJob(context)
        // The chain runs again, the re-check for a Wi-Fi without internet is not needed any more.
        Arming.cancelWifiRecheck(context)
        val ssid = Device.currentSsid(context) ?: return // not readable: location off or permission missing
        Processor.handle(context, Event.WifiConnected(ssid))
    }
}

/** W-: the default network is mobile data now, the Wi-Fi is gone. */
class WifiLostJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        if (!Device.isOnWifi(this)) {
            Processor.handle(this, Event.WifiLost)
            Arming.armWifi(this)
        } else {
            // Mobile data is the default, but a Wi-Fi without internet is still connected (car,
            // printer, login page). Judge that Wi-Fi by its name, and keep the chain alive with a
            // registration that does not fire for it at once: only a Wi-Fi with internet triggers W+.
            Device.currentSsid(this)?.let { Processor.handle(this, Event.WifiConnected(it)) }
            Arming.armWifi(this, withInternetOnly = true)
            // Leaving this Wi-Fi would go unnoticed now (SPEC 2.2): re-check, but only while it counts for a rule.
            if (Arming.inRuleWifi(this)) Arming.scheduleWifiRecheck(this) else Arming.cancelWifiRecheck(this)
        }
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}

/** Re-check while a rule applies because of a Wi-Fi without internet (see [Arming.scheduleWifiRecheck]). */
class WifiRecheckJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        // Wi-Fi gone: W-, the chain is armed again and this job is cancelled.
        Arming.recheckWifi(this)
        // Only while it is still a Wi-Fi without internet: once the Wi-Fi is the default network,
        // the normal chain (W+ / W-) covers it, even if this job ran just before W+ could cancel it.
        if (Device.isOnWifi(this) && !Device.isDefaultWifi(this) && Arming.inRuleWifi(this)) Arming.scheduleWifiRecheck(this)
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) {
            if (event.errorCode == GeofenceStatusCodes.GEOFENCE_NOT_AVAILABLE) {
                // Location was turned off: Play services removed all geofences.
                Store(context).geofenceUnavailable = true
                Notifier.problem(context, Notifier.Problem.LOCATION_OFF)
                Processor.problem(context, Trigger.FENCE_UNAVAILABLE)
            }
            return
        }
        val ids = event.triggeringGeofences.orEmpty().map { it.requestId }.toSet()
        val located = event.triggeringLocation?.time
        // First bring the Wi-Fi state up to date, so leaving the fence is judged correctly.
        Arming.recheckWifi(context)
        when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> Processor.handle(context, Event.FenceEntered(ids, located))
            Geofence.GEOFENCE_TRANSITION_EXIT -> Processor.handle(context, Event.FenceExited(ids, located))
        }
    }
}

/** Registrations do not survive a reboot or an app update; a clock change moves the time windows. */
class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                // Keep the process alive until the Bluetooth start state has been read.
                val pending = goAsync()
                Arming.armAll(context, atBoot = intent.action == Intent.ACTION_BOOT_COMPLETED) { pending.finish() }
            }
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> Arming.armSchedule(context)
        }
    }
}

/** Z: approximate alarm for the next change of a time window (SPEC 2.5). */
class ScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Arming.recheckWifi(context)
        Arming.armSchedule(context, fromAlarm = true)
    }
}
