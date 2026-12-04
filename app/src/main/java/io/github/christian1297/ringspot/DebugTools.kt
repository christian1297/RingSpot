package io.github.christian1297.ringspot

import android.util.Log

/**
 * DEBUG TOOLS, for testing only.
 *
 * Everything that exists just to follow what the app does while testing goes through here.
 * The switch is `DEBUG_TOOLS` in app/build.gradle.kts: on in debug builds, always off in release
 * builds (R8 then drops the calls). To switch them off for test builds as well, set the debug value
 * there to false. To remove them for good, delete this file and every call to `DebugTools.`.
 *
 * Read the output with: adb logcat -s RingSpot
 * It may contain Wi-Fi names and times; Bluetooth addresses are shortened to their last part.
 */
object DebugTools {
    const val TAG = "RingSpot"

    /** Logs one step. [message] is only built when the tools are on. */
    inline fun log(message: () -> String) {
        if (BuildConfig.DEBUG_TOOLS) Log.i(TAG, message())
    }

    /** One event and what came of it. */
    fun event(event: Event, outcome: Outcome) = log { "${describe(event)} -> ${outcome::class.simpleName}" }

    private fun describe(event: Event): String = when (event) {
        is Event.BluetoothConnected -> "BluetoothConnected(${short(event.address)})"
        is Event.BluetoothDisconnected -> "BluetoothDisconnected(${short(event.address)})"
        is Event.BluetoothSync -> "BluetoothSync(${event.addresses.joinToString { short(it) }})"
        else -> event.toString()
    }

    private fun short(address: String) = "…" + address.takeLast(5)
}
