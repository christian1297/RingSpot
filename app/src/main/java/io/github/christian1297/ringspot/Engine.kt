package io.github.christian1297.ringspot

/**
 * The rule logic, free of Android classes (unit tested in EngineTest).
 *
 * Principles (SPEC section 3):
 * - A rule is active while one of its detections applies (Wi-Fi, geofence, Bluetooth, time window),
 *   or, with [Rule.matchAll], while all of them apply.
 * - Only transitions count: the rule that takes over sets its mode.
 * - Order decides, like firewall rules: the first active rule in the list wins. A rule below it
 *   has lower priority while the one above applies, and takes over when that one ends.
 * - When the last active rule ends, the setting "outside all rules" applies; "Nothing" (the
 *   default) leaves the mode alone.
 * - Do Not Disturb / silent always wins: then nothing is changed.
 */
object Engine {

    data class Result(val state: EngineState, val outcome: Outcome, val setMode: RingMode?)

    fun process(
        rules: List<Rule>, state: EngineState, event: Event, ringer: RingerSituation,
        outside: OutsideAction = OutsideAction.NOTHING,
    ): Result {
        val enabled = rules.filter { it.enabled }
        val byId = enabled.associateBy { it.id }
        // Forget state of rules that were deleted or switched off, and of detections that were
        // removed from a rule: no event would ever clear them again.
        val old = state.rules.filterKeys { it in byId }.mapValues { (id, s) -> s.onlyDetectionsOf(byId.getValue(id)) }

        val beforeActive = old.filter { (id, s) -> byId.getValue(id).isActive(s) }.keys
        val anyWasActive = state.winner != null || beforeActive.isNotEmpty()
        // The rule that applied so far (stored, so that a new order takes effect at the next event).
        // It may have been switched off or deleted since: then it counts as ended.
        val previousWinner = state.winner?.takeIf { it in state.rules } ?: winner(enabled, old)
        val previousName = previousWinner?.let { id -> rules.firstOrNull { it.id == id }?.name ?: state.winnerName }

        // Without an enabled Bluetooth rule the receiver is off and no disconnect would ever arrive:
        // forget the devices, the start query reads them again when such a rule is switched on.
        val btConnected = if (enabled.none { it.bluetooth.isNotEmpty() }) emptySet() else when (event) {
            is Event.BluetoothConnected -> state.btConnected + event.address
            is Event.BluetoothDisconnected -> state.btConnected - event.address
            is Event.BluetoothSync -> state.btConnected + event.addresses
            Event.BluetoothOff, Event.BluetoothNoPermission -> emptySet()
            else -> state.btConnected
        }

        val updated = byId.mapValues { (id, rule) ->
            val s = old[id] ?: RuleState()
            when (event) {
                is Event.WifiConnected -> s.copy(inWifi = rule.ssids.any { sameSsid(it, event.ssid) })
                Event.WifiLost -> s.copy(inWifi = false)
                is Event.FenceEntered -> if (id in event.ruleIds && rule.fence != null) s.copy(inFence = true) else s
                is Event.FenceExited -> if (id in event.ruleIds) s.copy(inFence = false) else s
                is Event.BluetoothConnected, is Event.BluetoothDisconnected, is Event.BluetoothSync, Event.BluetoothOff,
                Event.BluetoothNoPermission ->
                    s.copy(inBluetooth = rule.bluetooth.any { it.address in btConnected })
                is Event.ScheduleCheck -> s.copy(inSchedule = rule.schedule?.isActive(event.time) == true)
                Event.Reevaluate -> s
            }
        }

        val newWinner = winner(enabled, updated)
        val newWinnerName = newWinner?.let { byId.getValue(it).name }
        val newWinnerMode = newWinner?.let { byId.getValue(it).modeAtPlace }
        var newState = state.copy(
            rules = updated, winner = newWinner, winnerName = newWinnerName, winnerMode = newWinnerMode, btConnected = btConnected,
        )

        if (newWinner == previousWinner) {
            // Same rule, but its mode was changed in the editor: the new mode applies at once.
            // Unknown old mode (state of an older version): nothing is switched.
            val oldMode = state.winnerMode
            if (newWinner == null || newWinnerMode == null || oldMode == null || oldMode == newWinnerMode) {
                return Result(newState, Outcome.None, null)
            }
            if (blocked(ringer)) return Result(newState, Outcome.SkippedDoNotDisturb(newWinnerName.orEmpty()), null)
            return Result(newState, Outcome.ModeChanged(newWinnerName.orEmpty(), newWinnerMode), newWinnerMode)
        }

        // Entering: a rule that just became active is now the winner, or a rule above the one that
        // applied so far takes over (e.g. after the list was reordered) while that one is still active.
        val previousStillActive = previousWinner != null && byId[previousWinner]?.isActive(updated[previousWinner]) == true
        if (newWinner != null && (newWinner !in beforeActive || previousStillActive)) {
            val rule = byId.getValue(newWinner)
            if (!anyWasActive) newState = newState.copy(modeBefore = ringer.mode)
            if (blocked(ringer)) {
                return Result(newState, Outcome.SkippedDoNotDisturb(rule.name), null)
            }
            return Result(newState, Outcome.Entered(rule.name, rule.modeAtPlace), rule.modeAtPlace)
        }

        // Leaving: the previous winner is no longer active (ended, switched off or deleted).
        if (previousWinner == null) return Result(newState, Outcome.None, null)
        val leftName = previousName.orEmpty()
        val fallback = newWinner?.let { byId.getValue(it) }
        val target: RingMode? = fallback?.modeAtPlace ?: when (outside) {
            OutsideAction.LOUD -> RingMode.LOUD
            OutsideAction.VIBRATE -> RingMode.VIBRATE
            OutsideAction.PREVIOUS -> state.modeBefore
            OutsideAction.NOTHING -> null
        }
        if (fallback == null) newState = newState.copy(modeBefore = null)

        return when {
            target == null -> Result(newState, Outcome.LeftUnchanged(leftName), null)
            blocked(ringer) -> Result(newState, Outcome.SkippedDoNotDisturb(leftName), null)
            fallback != null -> Result(newState, Outcome.Fallback(leftName, fallback.name, target), target)
            else -> Result(newState, Outcome.Left(leftName, target), target)
        }
    }

    /** Clears the flags of detections the rule no longer has. */
    private fun RuleState.onlyDetectionsOf(rule: Rule) = RuleState(
        inWifi = inWifi && rule.usesWifi,
        inFence = inFence && rule.fence != null,
        inBluetooth = inBluetooth && rule.bluetooth.isNotEmpty(),
        inSchedule = inSchedule && rule.schedule != null,
    )

    /** Id of the first enabled rule in list order that is active, or null. */
    fun winner(rules: List<Rule>, states: Map<String, RuleState>): String? =
        rules.firstOrNull { it.enabled && it.isActive(states[it.id]) }?.id

    private fun blocked(ringer: RingerSituation) = ringer.doNotDisturb || ringer.mode == null

    /** Wi-Fi names are compared exactly, apart from surrounding quotes and whitespace. */
    fun sameSsid(a: String, b: String): Boolean = normalizeSsid(a) == normalizeSsid(b)

    fun normalizeSsid(ssid: String): String = ssid.trim().removeSurrounding("\"")
}
