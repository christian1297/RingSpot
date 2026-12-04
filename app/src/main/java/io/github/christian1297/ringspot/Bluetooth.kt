package io.github.christian1297.ringspot

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.app.job.JobParameters
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Paired devices and their connection state (SPEC 2.4). No scan, no location. */
object Bluetooth {

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun isOn(context: Context): Boolean = try {
        val state = context.getSystemService(BluetoothManager::class.java)?.adapter?.state
        state == BluetoothAdapter.STATE_ON || state == BluetoothAdapter.STATE_TURNING_ON
    } catch (_: SecurityException) {
        true
    }

    /** Paired devices, sorted by name. Never shows the address as the name. */
    fun bondedDevices(context: Context): List<BtDevice> {
        if (!hasPermission(context)) return emptyList()
        return try {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
            val unnamed = context.getString(R.string.bt_unnamed)
            adapter.bondedDevices.orEmpty()
                .map { BtDevice(it.address, (it.alias ?: it.name ?: unnamed).take(Limits.MAX_NAME)) }
                .sortedBy { it.name.lowercase() }
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    /**
     * Devices with a Bluetooth LE (GATT) connection, e.g. fitness bands and many watches. The audio
     * profiles above do not see them. Synchronous, no permission beyond BLUETOOTH_CONNECT.
     */
    fun gattConnected(context: Context): Set<String> {
        if (!hasPermission(context)) return emptySet()
        return try {
            context.getSystemService(BluetoothManager::class.java)?.getConnectedDevices(BluetoothProfile.GATT)
                .orEmpty().mapNotNull { it.address }.toSet()
        } catch (_: SecurityException) {
            emptySet()
        }
    }

    private val PROFILES = intArrayOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET, BluetoothProfile.LE_AUDIO)

    /**
     * Addresses of devices currently connected for audio or hands-free (public profile API) or over LE.
     * Blocks for up to about 2 s, so only call it off the main thread.
     */
    fun connectedAddresses(context: Context): Set<String> {
        if (!hasPermission(context) || !isOn(context)) return emptySet()
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptySet()
        val found = Collections.synchronizedSet(mutableSetOf<String>())
        val latch = CountDownLatch(PROFILES.size)
        // Set once the wait is over: a proxy that connects later is only closed, not queried any more.
        val finished = AtomicBoolean(false)
        for (profile in PROFILES) {
            val requested = try {
                adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                        try {
                            if (!finished.get()) proxy.connectedDevices.forEach { found += it.address }
                        } catch (_: SecurityException) {
                        } finally {
                            // Every proxy is closed here, also one that arrives after the timeout.
                            runCatching { adapter.closeProfileProxy(p, proxy) }
                            latch.countDown()
                        }
                    }

                    override fun onServiceDisconnected(p: Int) = Unit
                }, profile)
            } catch (_: RuntimeException) {
                false
            }
            if (!requested) latch.countDown()
        }
        latch.await(2, TimeUnit.SECONDS)
        finished.set(true)
        return found.toSet() + gattConnected(context)
    }

    /**
     * Reads the current connections in the background and feeds them to the engine. The query sees
     * audio, hands-free and LE devices only, so it only adds devices (see [Event.BluetoothSync]).
     * [atBoot]: devices remembered from before the restart that are not connected now get the
     * usual delayed disconnect; if they connect in the meantime (car kit), nothing changes.
     */
    fun syncAsync(context: Context, atBoot: Boolean = false, done: () -> Unit = {}) {
        val app = context.applicationContext
        Thread {
            try {
                val found = connectedAddresses(app)
                Processor.handle(app, Event.BluetoothSync(found), catchUp = true)
                if (atBoot) {
                    (Store(app).engineState.btConnected - found).forEach { Arming.scheduleBtDisconnect(app, it) }
                }
            } finally {
                done()
            }
        }.start()
    }
}

/**
 * B+/B-: a device connected or disconnected (protected system broadcasts). Switching Bluetooth
 * off does not always report the disconnect, so adapter and audio profile changes count too.
 * Foreign devices are dropped at once. The receiver is only enabled while a rule uses Bluetooth.
 */
class BluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = Store(context)
        if (!store.automationEnabled) return
        val action = intent.action ?: return
        val connected = store.engineState.btConnected
        if (action != BluetoothDevice.ACTION_ACL_CONNECTED && action != BluetoothDevice.ACTION_ACL_DISCONNECTED) {
            if (connected.isNotEmpty() && !Bluetooth.isOn(context)) {
                DebugTools.log { "Bluetooth off" }
                Arming.cancelAllBtDisconnects(context)
                Processor.handle(context, Event.BluetoothOff)
            }
            return
        }
        val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
        val address = device.address ?: return
        val used = store.rules.any { r -> r.enabled && r.bluetooth.any { it.address == address } }
        if (!used && address !in connected) return
        if (action == BluetoothDevice.ACTION_ACL_CONNECTED) {
            // Back within the debounce time: the waiting disconnect is dropped, nothing changes.
            Arming.cancelBtDisconnect(context, address)
            Processor.handle(context, Event.BluetoothConnected(address))
        } else {
            // Short drop-outs (car kit at engine stop, watch reconnecting) should not switch:
            // the disconnect only counts if the device stays away (SPEC 2.4).
            Arming.scheduleBtDisconnect(context, address)
        }
        Arming.recheckWifi(context)
    }
}

/** Runs once about a minute after a disconnect, unless the device came back (see [Arming.scheduleBtDisconnect]). */
class BtDisconnectJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val address = params.extras.getString(EXTRA_ADDRESS) ?: return false
        // Still connected over LE (e.g. a watch after a restart, whose connect this app could not see):
        // not a disconnect.
        if (address in Bluetooth.gattConnected(this)) return false
        Processor.handle(this, Event.BluetoothDisconnected(address))
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        const val EXTRA_ADDRESS = "address"
    }
}
