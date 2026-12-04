package io.github.christian1297.ringspot

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek

/** One entry of the history (SPEC 8.1). */
data class LastEvent(val timeMillis: Long, val outcome: Outcome, val details: EventDetails? = null)

/** Notification settings (SPEC section 6). */
data class NotifySettings(
    val enabled: Boolean = false,
    val switched: Boolean = true,
    val notSwitched: Boolean = false,
    val problems: Boolean = true,
)

/**
 * Local storage in private SharedPreferences. Nothing leaves the device: no backup
 * (allowBackup=false, data_extraction_rules), no network permission.
 */
class Store(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("ringspot", Context.MODE_PRIVATE)

    var automationEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTOMATION, true)
        set(value) = prefs.edit { putBoolean(KEY_AUTOMATION, value) }

    /** Set when Play services reported geofences as unavailable (location off); cleared on re-arming. */
    var geofenceUnavailable: Boolean
        get() = prefs.getBoolean(KEY_FENCE_UNAVAILABLE, false)
        set(value) = prefs.edit { putBoolean(KEY_FENCE_UNAVAILABLE, value) }

    var notify: NotifySettings
        get() = NotifySettings(
            enabled = prefs.getBoolean("notify_enabled", false),
            switched = prefs.getBoolean("notify_switched", true),
            notSwitched = prefs.getBoolean("notify_not_switched", false),
            problems = prefs.getBoolean("notify_problems", true),
        )
        set(v) = prefs.edit {
            putBoolean("notify_enabled", v.enabled)
            putBoolean("notify_switched", v.switched)
            putBoolean("notify_not_switched", v.notSwitched)
            putBoolean("notify_problems", v.problems)
        }

    var rules: List<Rule>
        get() = runCatching { rulesFromJson(JSONArray(prefs.getString(KEY_RULES, "[]"))) }.getOrDefault(emptyList())
        set(value) = prefs.edit { putString(KEY_RULES, rulesToJson(value).toString()) }

    /** What happens outside all rules (SPEC 3.3); "Change nothing" until the user picks something. */
    var outside: OutsideAction
        get() = prefs.getString(KEY_OUTSIDE, null)?.let { runCatching { OutsideAction.valueOf(it) }.getOrNull() } ?: OutsideAction.NOTHING
        set(value) = prefs.edit { putString(KEY_OUTSIDE, value.name) }

    var engineState: EngineState
        get() = runCatching { stateFromJson(JSONObject(prefs.getString(KEY_STATE, "{}")!!)) }.getOrDefault(EngineState())
        set(value) = prefs.edit { putString(KEY_STATE, stateToJson(value).toString()) }

    /** Newest first, at most [HISTORY_SIZE] entries. */
    val history: List<LastEvent>
        get() = entriesFromJson(prefs.getString(KEY_HISTORY, "[]"))

    fun addHistory(event: LastEvent) {
        val list = (listOf(event) + history).take(HISTORY_SIZE)
        prefs.edit { putString(KEY_HISTORY, entriesToJson(list).toString()) }
    }

    /**
     * Events that changed nothing and problems (SPEC 8.1), newest first, at most
     * [HISTORY_SIZE]. A repeat of one of the newest entries (same trigger and result, e.g. the checks
     * at each app start) replaces it, so routine checks do not push older entries out.
     */
    val quietEvents: List<LastEvent>
        get() = entriesFromJson(prefs.getString(KEY_QUIET, "[]"))

    fun addQuiet(event: LastEvent) {
        val old = quietEvents
        val repeat = old.take(QUIET_REPEAT_WINDOW).indexOfFirst { it.outcome == event.outcome && it.details == event.details }
        val rest = if (repeat >= 0) old.filterIndexed { i, _ -> i != repeat } else old
        val list = (listOf(event) + rest).take(HISTORY_SIZE)
        prefs.edit { putString(KEY_QUIET, entriesToJson(list).toString()) }
    }

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    companion object {
        const val HISTORY_SIZE = 50
        private const val QUIET_REPEAT_WINDOW = 5
        private const val KEY_AUTOMATION = "automation"
        private const val KEY_FENCE_UNAVAILABLE = "fence_unavailable"
        private const val KEY_RULES = "rules"
        private const val KEY_OUTSIDE = "outside_action"
        private const val KEY_STATE = "engine_state"
        private const val KEY_HISTORY = "history"
        private const val KEY_QUIET = "quiet_events"

        fun rulesToJson(rules: List<Rule>) = JSONArray().apply {
            rules.forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("enabled", r.enabled)
                    put("ssids", JSONArray(r.ssids))
                    r.fence?.let { f ->
                        put("fence", JSONObject().put("lat", f.latitude).put("lon", f.longitude).put("r", f.radiusMeters.toDouble()))
                    }
                    put("mode", r.modeAtPlace.name)
                    put("icon", r.icon.name)
                    if (r.matchAll) put("all", true)
                    put("bt", JSONArray().apply { r.bluetooth.forEach { put(JSONObject().put("a", it.address).put("n", it.name)) } })
                    r.schedule?.let { s ->
                        put("schedule", JSONObject()
                            .put("days", JSONArray(s.days.sorted().map { it.name }))
                            .put("s", s.startMinute).put("e", s.endMinute))
                    }
                })
            }
        }

        // One damaged rule is skipped instead of losing all of them (the next save would overwrite them).
        fun rulesFromJson(a: JSONArray): List<Rule> = (0 until a.length()).mapNotNull { i -> runCatching { ruleFromJson(a.getJSONObject(i)) }.getOrNull() }

        private fun ruleFromJson(o: JSONObject): Rule {
            val ssids = o.optJSONArray("ssids") ?: JSONArray()
            val bt = o.optJSONArray("bt") ?: JSONArray()
            return Rule(
                id = o.getString("id"),
                name = o.getString("name"),
                enabled = o.optBoolean("enabled", true),
                ssids = (0 until ssids.length()).map { ssids.getString(it) },
                fence = o.optJSONObject("fence")?.let { Fence(it.getDouble("lat"), it.getDouble("lon"), it.getDouble("r").toFloat()) },
                modeAtPlace = RingMode.valueOf(o.getString("mode")),
                // An unknown or missing icon falls back to the default.
                icon = runCatching { PlaceIcon.valueOf(o.getString("icon")) }.getOrDefault(PlaceIcon.PLACE),
                bluetooth = (0 until bt.length()).map { bt.getJSONObject(it).let { d -> BtDevice(d.getString("a"), d.optString("n")) } },
                schedule = o.optJSONObject("schedule")?.let { s ->
                    val days = s.getJSONArray("days")
                    Schedule((0 until days.length()).map { DayOfWeek.valueOf(days.getString(it)) }.toSet(), s.getInt("s"), s.getInt("e"))
                },
                matchAll = o.optBoolean("all", false),
            )
        }

        private fun stateToJson(s: EngineState) = JSONObject().apply {
            s.winner?.let { put("winner", it) }
            s.winnerName?.let { put("winnerName", it) }
            s.modeBefore?.let { put("before", it.name) }
            s.winnerMode?.let { put("winnerMode", it.name) }
            put("bt", JSONArray(s.btConnected.toList()))
            put("rules", JSONObject().apply {
                s.rules.forEach { (id, r) ->
                    put(id, JSONObject().put("wifi", r.inWifi).put("fence", r.inFence)
                        .put("bt", r.inBluetooth).put("time", r.inSchedule))
                }
            })
        }

        private fun stateFromJson(o: JSONObject): EngineState {
            val rules = o.optJSONObject("rules") ?: JSONObject()
            val bt = o.optJSONArray("bt") ?: JSONArray()
            return EngineState(
                rules = rules.keys().asSequence().associateWith { id ->
                    val r = rules.getJSONObject(id)
                    RuleState(r.optBoolean("wifi"), r.optBoolean("fence"), r.optBoolean("bt"), r.optBoolean("time"))
                },
                winner = o.optString("winner").takeIf { it.isNotEmpty() },
                winnerName = o.optString("winnerName").takeIf { it.isNotEmpty() },
                modeBefore = o.optString("before").takeIf { it.isNotEmpty() }?.let { runCatching { RingMode.valueOf(it) }.getOrNull() },
                winnerMode = o.optString("winnerMode").takeIf { it.isNotEmpty() }?.let { runCatching { RingMode.valueOf(it) }.getOrNull() },
                btConnected = (0 until bt.length()).map { bt.getString(it) }.toSet(),
            )
        }

        // One damaged entry is skipped instead of losing the whole list (like [rulesFromJson]).
        private fun entriesFromJson(text: String?): List<LastEvent> = runCatching {
            val a = JSONArray(text ?: "[]")
            (0 until a.length()).mapNotNull { i -> runCatching { entryFromJson(a.getJSONObject(i)) }.getOrNull() }
        }.getOrDefault(emptyList())

        private fun entryFromJson(o: JSONObject) =
            LastEvent(o.getLong("t"), outcomeFromJson(o), o.optJSONObject("d")?.let { EventLog.fromJson(it) })

        private fun entriesToJson(list: List<LastEvent>) = JSONArray().apply {
            list.forEach { e ->
                val o = outcomeToJson(e.outcome).put("t", e.timeMillis)
                e.details?.let { o.put("d", EventLog.toJson(it)) }
                put(o)
            }
        }

        private fun outcomeToJson(o: Outcome): JSONObject = JSONObject().apply {
            when (o) {
                Outcome.None -> put("k", "none")
                is Outcome.Entered -> put("k", "entered").put("rule", o.ruleName).put("mode", o.mode.name)
                is Outcome.Left -> put("k", "left").put("rule", o.ruleName).put("mode", o.mode.name)
                is Outcome.Fallback -> put("k", "fallback").put("left", o.leftRuleName).put("rule", o.ruleName).put("mode", o.mode.name)
                is Outcome.LeftUnchanged -> put("k", "left_unchanged").put("rule", o.ruleName)
                is Outcome.SkippedDoNotDisturb -> put("k", "dnd").put("rule", o.ruleName)
                is Outcome.ModeChanged -> put("k", "mode_changed").put("rule", o.ruleName).put("mode", o.mode.name)
            }
        }

        private fun outcomeFromJson(o: JSONObject): Outcome {
            val rule = o.optString("rule")
            val mode = o.optString("mode").let { m -> runCatching { RingMode.valueOf(m) }.getOrNull() } ?: RingMode.LOUD
            return when (o.getString("k")) {
                "entered" -> Outcome.Entered(rule, mode)
                "left" -> Outcome.Left(rule, mode)
                "fallback" -> Outcome.Fallback(o.optString("left"), rule, mode)
                "left_unchanged" -> Outcome.LeftUnchanged(rule)
                "dnd" -> Outcome.SkippedDoNotDisturb(rule)
                "mode_changed" -> Outcome.ModeChanged(rule, mode)
                else -> Outcome.None
            }
        }
    }
}
