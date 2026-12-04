package io.github.christian1297.ringspot

import org.json.JSONArray
import org.json.JSONObject

/**
 * Details of one processed event for the history (SPEC 8.1): what triggered it, how every
 * rule stood afterwards and what was set. Built only while an event is processed anyway, so it costs
 * no extra wake-up. Wi-Fi names are not stored; [Trigger.WIFI_CONNECTED] names the matching rules.
 */
data class EventDetails(
    val trigger: Trigger,
    /** Rules the trigger concerns (geofence, matching Wi-Fi) or Bluetooth device names. */
    val names: List<String> = emptyList(),
    val modeBefore: RingMode? = null,
    val dndBefore: Boolean = false,
    val winnerBefore: String? = null,
    val winnerAfter: String? = null,
    val rules: List<RuleCheck> = emptyList(),
    val setMode: RingMode? = null,
    /** False when the system refused the change (Do Not Disturb became active in between). */
    val applied: Boolean = true,
    /** A check found a change that no event had reported: an event was missed (e.g. app asleep). */
    val caughtUp: Boolean = false,
    /** How late the event came (geofence: since the location fix, schedule: since the window's edge); only from [EventLog.LATE_MINUTES]. */
    val lateMinutes: Int? = null,
) {
    val isProblem get() = trigger == Trigger.FENCE_UNAVAILABLE || trigger == Trigger.FENCE_FAILED
}

enum class Trigger {
    WIFI_CONNECTED, WIFI_LOST, FENCE_ENTERED, FENCE_EXITED,
    BT_CONNECTED, BT_DISCONNECTED, BT_SYNC, BT_OFF, BT_NO_PERMISSION, REEVALUATE, SCHEDULE,
    /** Problems, not events of the engine. */
    FENCE_UNAVAILABLE, FENCE_FAILED,
}

enum class Detection { WIFI, FENCE, BLUETOOTH, SCHEDULE }

/** One rule after the event: is it active, and what each of its detections says. */
data class RuleCheck(
    val name: String, val active: Boolean, val matchAll: Boolean, val checks: List<Pair<Detection, Boolean>>,
    /** Switched off rules are listed too (greyed, "off"), so a rule that is missing is explained. */
    val enabled: Boolean = true,
)

object EventLog {

    /** Details for [event], from the rules and the engine states before and after. */
    fun details(
        rules: List<Rule>, event: Event, ringer: RingerSituation,
        before: EngineState, after: EngineState, setMode: RingMode?, applied: Boolean,
        catchUp: Boolean = false, nowMillis: Long = 0,
    ): EventDetails {
        val enabled = rules.filter { it.enabled }
        val byId = rules.associateBy { it.id }
        fun name(id: String?) = id?.let { byId[it]?.name }
        val (trigger, names) = when (event) {
            is Event.WifiConnected -> Trigger.WIFI_CONNECTED to enabled.filter { r -> r.ssids.any { Engine.sameSsid(it, event.ssid) } }.map { it.name }
            Event.WifiLost -> Trigger.WIFI_LOST to emptyList()
            is Event.FenceEntered -> Trigger.FENCE_ENTERED to event.ruleIds.mapNotNull { name(it) }
            is Event.FenceExited -> Trigger.FENCE_EXITED to event.ruleIds.mapNotNull { name(it) }
            is Event.BluetoothConnected -> Trigger.BT_CONNECTED to listOf(device(rules, event.address))
            is Event.BluetoothDisconnected -> Trigger.BT_DISCONNECTED to listOf(device(rules, event.address))
            is Event.BluetoothSync -> Trigger.BT_SYNC to event.addresses.map { device(rules, it) }
            Event.BluetoothOff -> Trigger.BT_OFF to emptyList()
            Event.BluetoothNoPermission -> Trigger.BT_NO_PERMISSION to emptyList()
            Event.Reevaluate -> Trigger.REEVALUATE to emptyList()
            is Event.ScheduleCheck -> Trigger.SCHEDULE to emptyList()
        }
        return EventDetails(
            trigger = trigger,
            names = names,
            modeBefore = ringer.mode,
            dndBefore = ringer.doNotDisturb,
            winnerBefore = name(before.winner) ?: before.winnerName,
            winnerAfter = name(after.winner),
            rules = rules.map { r ->
                val s = after.rules[r.id] ?: RuleState()
                RuleCheck(
                    r.name, r.enabled && r.isActive(s), r.matchAll,
                    listOfNotNull(
                        (Detection.WIFI to s.inWifi).takeIf { r.usesWifi },
                        (Detection.FENCE to s.inFence).takeIf { r.fence != null },
                        (Detection.BLUETOOTH to s.inBluetooth).takeIf { r.bluetooth.isNotEmpty() },
                        (Detection.SCHEDULE to s.inSchedule).takeIf { r.schedule != null },
                    ),
                    enabled = r.enabled,
                )
            },
            setMode = setMode,
            applied = applied,
            caughtUp = catchUp && before.winner != after.winner,
            lateMinutes = lateMinutes(rules, event, before, after, nowMillis)?.takeIf { it >= LATE_MINUTES },
        )
    }

    /** Delays below this are normal (approximate alarms, location accuracy) and not shown. */
    const val LATE_MINUTES = 5

    private fun lateMinutes(rules: List<Rule>, event: Event, before: EngineState, after: EngineState, nowMillis: Long): Int? = when (event) {
        is Event.FenceEntered -> event.locatedAt?.let { ((nowMillis - it) / 60_000).toInt() }
        is Event.FenceExited -> event.locatedAt?.let { ((nowMillis - it) / 60_000).toInt() }
        // Only a check woken by the window-edge alarm can be late. A rule saved or switched on in the
        // middle of its window, or the app being opened, is not a missed switch.
        is Event.ScheduleCheck -> if (!event.fromAlarm) null else rules
            .filter { r -> r.schedule != null && before.rules[r.id]?.inSchedule != after.rules[r.id]?.inSchedule }
            .mapNotNull { it.schedule?.lastChange(event.time) }
            .maxOrNull()
            ?.let {
                // With the zone, so a clock change (DST) does not add or remove an hour.
                val zone = java.time.ZoneId.systemDefault()
                java.time.Duration.between(it.atZone(zone), event.time.atZone(zone)).toMinutes().toInt()
            }
        else -> null
    }

    /** Name of a known device; an unknown one only by the end of its address. */
    private fun device(rules: List<Rule>, address: String) =
        rules.flatMap { it.bluetooth }.firstOrNull { it.address.equals(address, ignoreCase = true) }?.name ?: ("…" + address.takeLast(5))

    fun toJson(d: EventDetails): JSONObject = JSONObject().apply {
        put("tr", d.trigger.name)
        if (d.names.isNotEmpty()) put("n", JSONArray(d.names))
        d.modeBefore?.let { put("mb", it.name) }
        if (d.dndBefore) put("dnd", true)
        d.winnerBefore?.let { put("wb", it) }
        d.winnerAfter?.let { put("wa", it) }
        put("r", JSONArray().apply {
            d.rules.forEach { c ->
                put(JSONObject().put("n", c.name).put("a", c.active).put("all", c.matchAll).apply { if (!c.enabled) put("off", true) }
                    .put("c", JSONObject().apply { c.checks.forEach { (k, v) -> put(k.name, v) } }))
            }
        })
        d.setMode?.let { put("set", it.name) }
        if (!d.applied) put("ok", false)
        if (d.caughtUp) put("cu", true)
        d.lateMinutes?.let { put("late", it) }
    }

    fun fromJson(o: JSONObject): EventDetails? = runCatching {
        val n = o.optJSONArray("n") ?: JSONArray()
        val r = o.optJSONArray("r") ?: JSONArray()
        EventDetails(
            trigger = Trigger.valueOf(o.getString("tr")),
            names = (0 until n.length()).map { n.getString(it) },
            modeBefore = o.optString("mb").takeIf { it.isNotEmpty() }?.let { RingMode.valueOf(it) },
            dndBefore = o.optBoolean("dnd", false),
            winnerBefore = o.optString("wb").takeIf { it.isNotEmpty() },
            winnerAfter = o.optString("wa").takeIf { it.isNotEmpty() },
            rules = (0 until r.length()).map { i ->
                val c = r.getJSONObject(i)
                val checks = c.getJSONObject("c")
                RuleCheck(
                    c.getString("n"), c.getBoolean("a"), c.optBoolean("all"),
                    Detection.entries.filter { checks.has(it.name) }.map { it to checks.getBoolean(it.name) },
                    enabled = !c.optBoolean("off", false),
                )
            },
            setMode = o.optString("set").takeIf { it.isNotEmpty() }?.let { RingMode.valueOf(it) },
            applied = o.optBoolean("ok", true),
            caughtUp = o.optBoolean("cu", false),
            lateMinutes = if (o.has("late")) o.getInt("late") else null,
        )
    }.getOrNull()
}
