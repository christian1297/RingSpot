package io.github.christian1297.ringspot

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PersistableBundle
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger

/**
 * Registers the system signals (SPEC section 2). Nothing runs permanently; the system wakes the
 * app only for events.
 *
 * Wi-Fi works as a chain (tested on the device): the PendingIntent registration for "Wi-Fi available" (W+)
 * fires once and is then released by the system, and it fires at once if a Wi-Fi is already
 * connected. So W+ schedules the "Wi-Fi lost" job (W-), and the job registers W+ again.
 */
object Arming {
    private const val TAG = "RingSpot"
    private const val JOB_WIFI_LOST = 1
    private const val JOB_WIFI_RECHECK = 2
    /** Re-check interval while a rule applies because of a Wi-Fi without internet (SPEC 2.2). */
    private const val WIFI_RECHECK_MS = 15 * 60_000L
    private const val REQ_WIFI = 1
    private const val REQ_FENCE = 2
    private const val REQ_SCHEDULE = 3
    /** Bluetooth debounce jobs: one namespace, one job per device inside it (no id collisions). */
    private const val JOB_NAMESPACE_BT = "bt_disconnect"
    /** Play services accept at most 100 geofences per app. */
    private const val MAX_FENCES = 100

    /** Play services may report a transition up to this late, so they can check less often (SPEC 2.3). */
    private const val FENCE_RESPONSIVENESS_MS = 2 * 60_000

    /**
     * Registers everything needed for the current rules, or removes everything. Also applies changed
     * rules at once (saved, deleted, switched off, reordered, imported). [onDone] runs once the
     * Bluetooth start state has been read (in the background), so receivers can wait for it.
     * [atBoot]: devices remembered from before the restart are checked with a delay instead of
     * being dropped at once (the car kit often connects only after the phone has started).
     */
    fun armAll(context: Context, atBoot: Boolean = false, onDone: () -> Unit = {}) {
        val store = Store(context)
        Processor.handle(context, Event.Reevaluate)
        val rules = store.rules.filter { it.enabled }
        val active = store.automationEnabled && rules.isNotEmpty()
        setBluetoothReceiverEnabled(context, active && rules.any { it.bluetooth.isNotEmpty() })
        if (!active) {
            disarmAll(context)
            onDone()
            return
        }
        if (rules.any { it.usesWifi }) {
            armWifi(context)
            // After a restart without Wi-Fi, W+ does not fire and nothing would clear a remembered
            // Wi-Fi. The W- job only runs on mobile data after a minute and checks the Wi-Fi itself,
            // so a Wi-Fi that connects a little later is not taken for leaving.
            if (atBoot && store.engineState.rules.values.any { it.inWifi } && !Device.isOnWifi(context)) {
                scheduleWifiLostJob(context)
            }
        } else {
            unregisterWifi(context)
            cancelWifiLostJob(context)
        }
        syncGeofences(context, rules)
        armSchedule(context)
        // Bluetooth needs nothing registered (manifest receiver); only the start state is read.
        if (rules.none { it.bluetooth.isNotEmpty() }) {
            onDone()
        } else if (Bluetooth.hasPermission(context)) {
            Bluetooth.syncAsync(context, atBoot, onDone)
        } else {
            // Permission taken away: no disconnect would ever arrive, so the remembered devices are
            // dropped (the warning card asks for the permission again).
            if (store.engineState.btConnected.isNotEmpty()) {
                cancelAllBtDisconnects(context)
                Processor.handle(context, Event.BluetoothNoPermission, catchUp = true)
            }
            onDone()
        }
    }

    /** Process-wide: the situation in which [armOnAppStart] last re-armed everything. */
    @Volatile private var armedFor: String? = null

    /**
     * Safety net when the app is opened (SPEC 2.3/3.5): registrations can be lost, e.g. when location
     * was switched off or a permission was granted in the system settings. Re-arms once per process
     * and again only when permissions or the location setting changed, not on every return to the app.
     */
    fun armOnAppStart(context: Context) {
        val situation = listOf(
            Device.hasFineLocation(context), Device.hasBackgroundLocation(context), Device.isLocationOn(context),
            Bluetooth.hasPermission(context), Store(context).automationEnabled,
        ).joinToString()
        if (situation == armedFor) return
        armedFor = situation
        armAll(context)
    }

    fun disarmAll(context: Context) {
        unregisterWifi(context)
        cancelWifiLostJob(context)
        fenceGeneration.incrementAndGet() // a sync still waiting must not register again
        Notifier.clearProblem(context)
        runCatching { LocationServices.getGeofencingClient(context).removeGeofences(fenceIntent(context)) }
        context.getSystemService(AlarmManager::class.java).cancel(scheduleIntent(context))
        cancelAllBtDisconnects(context)
        setBluetoothReceiverEnabled(context, false)
    }

    private fun unregisterWifi(context: Context) {
        runCatching { context.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(wifiIntent(context)) }
    }

    /**
     * The Bluetooth receiver is only switched on while a rule needs it, so connecting earbuds or a
     * watch does not start the app for nothing.
     */
    private fun setBluetoothReceiverEnabled(context: Context, on: Boolean) {
        val pm = context.packageManager
        val component = ComponentName(context, BluetoothReceiver::class.java)
        val wanted = if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        if (pm.getComponentEnabledSetting(component) != wanted) {
            pm.setComponentEnabledSetting(component, wanted, PackageManager.DONT_KILL_APP)
        }
    }

    /**
     * Z+/Z-: checks the time windows now and sets ONE approximate alarm for the next change of
     * any of them (SPEC 2.5). Approximate on purpose: Android may deliver it a few minutes late
     * and bundle it with other wake-ups, which saves battery.
     */
    fun armSchedule(context: Context, fromAlarm: Boolean = false) {
        val store = Store(context)
        val am = context.getSystemService(AlarmManager::class.java)
        val schedules = store.rules.filter { it.enabled }.mapNotNull { it.schedule }
        if (!store.automationEnabled || schedules.isEmpty()) {
            am.cancel(scheduleIntent(context))
            return
        }
        val now = LocalDateTime.now()
        Processor.handle(context, Event.ScheduleCheck(now, fromAlarm))
        val next = schedules.mapNotNull { it.nextChange(now) }.minOrNull()
        if (next == null) {
            am.cancel(scheduleIntent(context))
            return
        }
        val millis = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, scheduleIntent(context))
        DebugTools.log { "Next schedule check about $next" }
    }

    private fun scheduleIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, REQ_SCHEDULE, Intent(context, ScheduleReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * W+: one-shot notification when a Wi-Fi network becomes available (fires at once if connected).
     * [withInternetOnly]: only for a Wi-Fi with working internet. Used while the phone still hangs on
     * a Wi-Fi without internet (car, printer, login page), which would otherwise fire at once.
     * A new registration with the same PendingIntent replaces the previous one.
     */
    fun armWifi(context: Context, withInternetOnly: Boolean = false) {
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).apply {
            if (withInternetOnly) {
                addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }
        }.build()
        runCatching { context.getSystemService(ConnectivityManager::class.java).registerNetworkCallback(request, wifiIntent(context)) }
            .onFailure { Log.w(TAG, "Wi-Fi registration failed", it) }
    }

    /**
     * Closes the gaps of the Wi-Fi chain without any extra wake-up: whenever the app runs anyway
     * (geofence, Bluetooth, time window, app opened), the current Wi-Fi is compared with the stored
     * state. Catches "Wi-Fi lost without mobile data" (the W- job never starts then) and a direct
     * change to another Wi-Fi while the W- job is still waiting.
     */
    fun recheckWifi(context: Context) {
        val store = Store(context)
        if (!store.automationEnabled || store.rules.none { it.enabled && it.usesWifi }) return
        if (Device.isOnWifi(context)) {
            // Same Wi-Fi: no transition, nothing happens. Unreadable name (location off): leave it.
            val ssid = Device.currentSsid(context) ?: return
            Processor.handle(context, Event.WifiConnected(ssid), catchUp = true)
        } else {
            if (store.engineState.rules.values.any { it.inWifi }) {
                Processor.handle(context, Event.WifiLost, catchUp = true)
                cancelWifiLostJob(context)
            }
            // No Wi-Fi now: make sure the next one is noticed, whatever happened to the chain
            // (e.g. left a foreign Wi-Fi without mobile data). Cheap, it replaces the old registration.
            armWifi(context)
        }
    }

    /** W-: starts only once the default network is mobile data, i.e. the Wi-Fi is gone. */
    fun scheduleWifiLostJob(context: Context) {
        val job = JobInfo.Builder(JOB_WIFI_LOST, ComponentName(context, WifiLostJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_CELLULAR)
            // Short Wi-Fi drop-outs should not count as leaving.
            .setMinimumLatency(60_000)
            // Not persisted on purpose: after a restart it could run before the Wi-Fi is back and end
            // the rule for nothing. armAll(atBoot) plans it again with a fresh delay instead.
            .build()
        context.getSystemService(JobScheduler::class.java).schedule(job)
    }

    /**
     * Gap of the chain: while the phone hangs on a Wi-Fi without internet, mobile data is already
     * the default network, so the W- job cannot notice when that Wi-Fi goes away, and W+ only waits
     * for a Wi-Fi with internet. Only while a remembered rule Wi-Fi is such a Wi-Fi, one job checks
     * again every 15 minutes (approximate, the system may bundle it). Never otherwise.
     * Not persisted: after a restart W+ fires at once on a connected Wi-Fi and the chain starts this
     * job again if needed.
     */
    fun scheduleWifiRecheck(context: Context) {
        val job = JobInfo.Builder(JOB_WIFI_RECHECK, ComponentName(context, WifiRecheckJob::class.java))
            .setMinimumLatency(WIFI_RECHECK_MS)
            .build()
        context.getSystemService(JobScheduler::class.java).schedule(job)
    }

    fun cancelWifiRecheck(context: Context) =
        context.getSystemService(JobScheduler::class.java).cancel(JOB_WIFI_RECHECK)

    /** True while the stored state says a rule applies because of the Wi-Fi (see [scheduleWifiRecheck]). */
    fun inRuleWifi(context: Context): Boolean {
        val store = Store(context)
        return store.automationEnabled && store.engineState.rules.values.any { it.inWifi }
    }

    /**
     * Bluetooth debounce (SPEC 2.4): a disconnect only counts if the device stays away for about a
     * minute. One job per device; reconnecting cancels it. No polling: the system runs the job once.
     */
    fun scheduleBtDisconnect(context: Context, address: String) {
        val js = btJobs(context)
        val id = btJobId(js, address)
        val job = JobInfo.Builder(id, ComponentName(context, BtDisconnectJob::class.java))
            .setMinimumLatency(BT_DEBOUNCE_MS)
            .setExtras(PersistableBundle().apply { putString(BtDisconnectJob.EXTRA_ADDRESS, address) })
            .build()
        js.schedule(job)
    }

    /** True if a disconnect of this device was waiting (and is now cancelled). */
    fun cancelBtDisconnect(context: Context, address: String): Boolean {
        val js = btJobs(context)
        val job = js.allPendingJobs.firstOrNull { it.extras.getString(BtDisconnectJob.EXTRA_ADDRESS) == address } ?: return false
        js.cancel(job.id)
        return true
    }

    fun cancelAllBtDisconnects(context: Context) = btJobs(context).cancelAll()

    private fun btJobs(context: Context) = context.getSystemService(JobScheduler::class.java).forNamespace(JOB_NAMESPACE_BT)

    /** The id of the device's waiting job, or the lowest free one: never two devices on one id. */
    private fun btJobId(js: JobScheduler, address: String): Int {
        val pending = js.allPendingJobs
        pending.firstOrNull { it.extras.getString(BtDisconnectJob.EXTRA_ADDRESS) == address }?.let { return it.id }
        val used = pending.map { it.id }.toSet()
        return generateSequence(1) { it + 1 }.first { it !in used }
    }

    const val BT_DEBOUNCE_MS = 60_000L

    /** Cancels both Wi-Fi jobs: the W- job and the re-check for a Wi-Fi without internet. */
    private fun cancelWifiLostJob(context: Context) {
        val js = context.getSystemService(JobScheduler::class.java)
        js.cancel(JOB_WIFI_LOST)
        js.cancel(JOB_WIFI_RECHECK)
    }

    /** Counts [syncGeofences] calls; see there. */
    private val fenceGeneration = AtomicInteger()

    private fun syncGeofences(context: Context, rules: List<Rule>) {
        val client = LocationServices.getGeofencingClient(context)
        val fences = rules.filter { it.fence != null }.take(MAX_FENCES).map { r ->
            val f = r.fence!!
            Geofence.Builder()
                .setRequestId(r.id)
                .setCircularRegion(f.latitude, f.longitude, f.radiusMeters)
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
                .setNotificationResponsiveness(FENCE_RESPONSIVENESS_MS)
                .build()
        }
        val pi = fenceIntent(context)
        // Only the newest call registers: if rules are saved again while an older call still waits for
        // its removal, the older one would otherwise add its outdated places after the newer removal.
        val generation = fenceGeneration.incrementAndGet()
        client.removeGeofences(pi).addOnCompleteListener {
            if (generation != fenceGeneration.get()) return@addOnCompleteListener
            if (fences.isEmpty()) return@addOnCompleteListener
            if (!Device.hasFineLocation(context) || !Device.hasBackgroundLocation(context)) return@addOnCompleteListener
            val request = GeofencingRequest.Builder()
                .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER or GeofencingRequest.INITIAL_TRIGGER_EXIT)
                .addGeofences(fences)
                .build()
            try {
                client.addGeofences(request, pi)
                    .addOnSuccessListener {
                        Store(context).geofenceUnavailable = false
                        // The places work again: an old "Location is off" notification is wrong now.
                        Notifier.clearProblem(context)
                    }
                    .addOnFailureListener {
                        Log.w(TAG, "Geofences not added", it)
                        Processor.problem(context, Trigger.FENCE_FAILED)
                        Store(context).geofenceUnavailable = true
                    }
            } catch (e: SecurityException) {
                // Permission taken away in between: same warning card as any other refusal.
                Log.w(TAG, "Geofences not added", e)
                Processor.problem(context, Trigger.FENCE_FAILED)
                Store(context).geofenceUnavailable = true
            }
        }
    }

    private fun wifiIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, REQ_WIFI, Intent(context, WifiReceiver::class.java),
        // Mutable: the system adds the network as extra.
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    private fun fenceIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, REQ_FENCE, Intent(context, GeofenceReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )
}
