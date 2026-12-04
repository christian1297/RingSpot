package io.github.christian1297.ringspot

import java.time.DayOfWeek
import java.time.LocalDateTime

/** The two ringer modes RingSpot switches between. Silent / Do Not Disturb are never touched. */
enum class RingMode { LOUD, VIBRATE }

/**
 * What happens outside all rules, i.e. when the last active rule ends (SPEC 3.3: one setting at the
 * end of the rule chain, like the default policy of a firewall).
 */
enum class OutsideAction {
    LOUD, VIBRATE, PREVIOUS, NOTHING
}

/** Symbol of a rule, chosen by the user (shown in the list and the editor). */
enum class PlaceIcon { PLACE, HOME, WORK, SCHOOL, SPORT, SHOP, FOOD, PEOPLE, HEALTH, SLEEP, CAR, HEADPHONES }

/** Circle around a point, handled by the Play services geofencing. */
data class Fence(val latitude: Double, val longitude: Double, val radiusMeters: Float)

/** A paired Bluetooth device. [name] is only for display; matching uses [address]. */
data class BtDevice(val address: String, val name: String)

/**
 * Weekly time window. [startMinute]/[endMinute] are minutes of the day (0..1439). If the end is
 * before the start, the window runs over midnight and belongs to the day it starts on.
 * Switching happens with approximate alarms, i.e. a few minutes late (SPEC 2.5).
 */
data class Schedule(val days: Set<DayOfWeek>, val startMinute: Int, val endMinute: Int) {
    val overnight: Boolean get() = endMinute < startMinute

    fun isActive(at: LocalDateTime): Boolean {
        val minute = at.hour * 60 + at.minute
        val day = at.dayOfWeek
        return if (!overnight) day in days && minute >= startMinute && minute < endMinute
        else (day in days && minute >= startMinute) || (day.minus(1) in days && minute < endMinute)
    }

    /** Next moment after [now] at which [isActive] changes, or null if it never does. */
    fun nextChange(now: LocalDateTime): LocalDateTime? {
        if (days.isEmpty() || startMinute == endMinute) return null
        val current = isActive(now)
        val today = now.toLocalDate()
        return (-1L..8L).asSequence()
            .map { today.plusDays(it) }
            .flatMap { d -> sequenceOf(startMinute, endMinute).map { d.atStartOfDay().plusMinutes(it.toLong()) } }
            .filter { it.isAfter(now) }
            .sorted()
            .firstOrNull { isActive(it) != current }
    }

    /** Latest start or end of the window at or before [now] (for the delay shown in the history). */
    fun lastChange(now: LocalDateTime): LocalDateTime? {
        if (days.isEmpty() || startMinute == endMinute) return null
        val today = now.toLocalDate()
        return (-8L..0L).asSequence()
            .map { today.plusDays(it) }
            .flatMap { d -> sequenceOf(startMinute, endMinute).map { d.atStartOfDay().plusMinutes(it.toLong()) } }
            .filter { !it.isAfter(now) && isActive(it) != isActive(it.minusMinutes(1)) }
            .maxOrNull()
    }
}

/**
 * A rule: how it is detected (Wi-Fi names, geofence, Bluetooth devices, time window), the mode while
 * it applies and what happens afterwards. At least one detection is set. [matchAll] = all detections
 * must apply at the same time; otherwise one is enough (SPEC 3.2). Several Wi-Fi names or Bluetooth
 * devices always count as one detection ("any of them").
 */
data class Rule(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val ssids: List<String> = emptyList(),
    val fence: Fence? = null,
    val modeAtPlace: RingMode = RingMode.VIBRATE,
    val icon: PlaceIcon = PlaceIcon.PLACE,
    val bluetooth: List<BtDevice> = emptyList(),
    val schedule: Schedule? = null,
    val matchAll: Boolean = false,
) {
    val usesWifi: Boolean get() = ssids.isNotEmpty()
    val hasDetection: Boolean get() = detectionCount > 0
    val detectionCount: Int get() = listOf(usesWifi, fence != null, bluetooth.isNotEmpty(), schedule != null).count { it }

    /** Whether the rule applies with these signals. Flags of detections the rule does not have are ignored. */
    fun isActive(s: RuleState?): Boolean {
        if (s == null) return false
        val checks = listOfNotNull(
            s.inWifi.takeIf { usesWifi },
            s.inFence.takeIf { fence != null },
            s.inBluetooth.takeIf { bluetooth.isNotEmpty() },
            s.inSchedule.takeIf { schedule != null },
        )
        return if (matchAll) checks.isNotEmpty() && checks.all { it } else checks.any { it }
    }
}

/** What the signals currently say about one rule. */
data class RuleState(
    val inWifi: Boolean = false,
    val inFence: Boolean = false,
    val inBluetooth: Boolean = false,
    val inSchedule: Boolean = false,
)

/** Everything the engine remembers between two events. */
data class EngineState(
    val rules: Map<String, RuleState> = emptyMap(),
    /** Id of the rule whose mode applies (the first active one in list order); null = none. */
    val winner: String? = null,
    /** Name of [winner], kept so that a deleted rule can still be named in the history. */
    val winnerName: String? = null,
    /** Ringer mode before the first rule became active (for [OutsideAction.PREVIOUS]); null = silent/unknown. */
    val modeBefore: RingMode? = null,
    /**
     * Mode of [winner] when it was last evaluated. If the user edits the mode of the rule that applies,
     * the new mode is set at once (otherwise the status would wrongly show "changed manually").
     * null = unknown (state from an older version): then nothing is switched.
     */
    val winnerMode: RingMode? = null,
    /** Addresses of the Bluetooth devices currently connected (only those used in rules matter). */
    val btConnected: Set<String> = emptySet(),
)

/** Signals coming from the system. */
sealed interface Event {
    data class WifiConnected(val ssid: String) : Event
    data object WifiLost : Event
    /** [locatedAt]: time of the location fix that triggered it (for the delay in the history). */
    data class FenceEntered(val ruleIds: Set<String>, val locatedAt: Long? = null) : Event
    data class FenceExited(val ruleIds: Set<String>, val locatedAt: Long? = null) : Event
    data class BluetoothConnected(val address: String) : Event
    data class BluetoothDisconnected(val address: String) : Event

    /**
     * Devices found connected by a query (start, app opened). Only adds: the query sees audio and
     * hands-free devices only, so a missing device (watch, fitness band) is no proof of a disconnect.
     */
    data class BluetoothSync(val addresses: Set<String>) : Event

    /** Bluetooth was switched off: no device is connected any more. */
    data object BluetoothOff : Event

    /**
     * "Nearby devices" was taken away: Android sends no connect or disconnect any more, so devices
     * remembered as connected would keep their rules active for good. Counts like Bluetooth off.
     */
    data object BluetoothNoPermission : Event

    /** No signal changed, but the rules did (saved, deleted, switched off, reordered, imported). */
    data object Reevaluate : Event

    /**
     * Time-based re-check of all schedules (alarm, app start, clock change, rules saved).
     * [fromAlarm]: the window-edge alarm woke the app; only then can a change be late (SPEC 8.1).
     */
    data class ScheduleCheck(val time: LocalDateTime, val fromAlarm: Boolean = false) : Event
}

/** Current ringer situation. [mode] is null when the phone is silent. */
data class RingerSituation(val mode: RingMode?, val doNotDisturb: Boolean)

/** Result of one event, used for the status line, history and notifications. */
sealed interface Outcome {
    /** Nothing relevant happened (no transition). */
    data object None : Outcome

    data class Entered(val ruleName: String, val mode: RingMode) : Outcome
    data class Left(val ruleName: String, val mode: RingMode) : Outcome

    /** The winning rule ended, another rule is still active and its mode applies. */
    data class Fallback(val leftRuleName: String, val ruleName: String, val mode: RingMode) : Outcome
    data class LeftUnchanged(val ruleName: String) : Outcome
    data class SkippedDoNotDisturb(val ruleName: String) : Outcome

    /** The mode of the rule that applies was changed in the editor and is now set. */
    data class ModeChanged(val ruleName: String, val mode: RingMode) : Outcome
}

/**
 * Rule names are unique (ignoring case and surrounding spaces): status, history and notifications
 * name a rule only by its name, so two rules called the same would be mixed up there.
 */
fun ruleNameKey(name: String): String = name.trim().lowercase(java.util.Locale.ROOT)

/** Limits shared by the editor and the CSV import (and Play services allow at most 100 geofences). */
object Limits {
    const val MAX_RULES = 50
    const val MAX_NAME = 60
    /** Wi-Fi names have at most 32 bytes. */
    const val MAX_SSID = 32
}
