package io.github.christian1297.ringspot

import android.content.Context

/** Runs one event through the [Engine], applies the result and records it. */
object Processor {

    @Synchronized
    /**
     * [catchUp]: the event comes from a check that compares the real state with the stored one (app
     * opened, Bluetooth query, Wi-Fi re-check). If it changes something, an event was missed before,
     * e.g. because Android let the app sleep; the history marks it as caught up.
     */
    fun handle(context: Context, event: Event, catchUp: Boolean = false) {
        val store = Store(context)
        if (!store.automationEnabled) return
        val ringer = Device.ringer(context)
        val rules = store.rules
        val before = store.engineState
        val result = Engine.process(rules, before, event, ringer, store.outside)

        var outcome = result.outcome
        val state = result.state
        var applied = true
        // True only if the ringer really changed; a mode that was already set is not a switch.
        var changed = false
        result.setMode?.let { mode ->
            if (ringer.mode == mode) return@let
            if (Device.setRinger(context, mode)) {
                changed = true
            } else {
                // Do Not Disturb became active in between: the system refused the change.
                val name = when (val o = outcome) {
                    is Outcome.Entered -> o.ruleName
                    is Outcome.Left -> o.ruleName
                    is Outcome.Fallback -> o.leftRuleName
                    is Outcome.ModeChanged -> o.ruleName
                    else -> ""
                }
                outcome = Outcome.SkippedDoNotDisturb(name)
                applied = false
            }
        }
        store.engineState = state
        DebugTools.event(event, outcome)
        // Details for the history (SPEC 8.1): built here, where the event is processed anyway.
        val details = EventLog.details(rules, event, ringer, before, state, result.setMode, applied, catchUp, System.currentTimeMillis())
        val entry = LastEvent(System.currentTimeMillis(), outcome, details)
        if (outcome != Outcome.None) {
            store.addHistory(entry)
            Notifier.outcome(context, outcome, changed)
        } else {
            store.addQuiet(entry)
        }
    }

    /** Records a problem (e.g. geofences could not be registered) among the quiet events. */
    @Synchronized
    fun problem(context: Context, trigger: Trigger) {
        Store(context).addQuiet(LastEvent(System.currentTimeMillis(), Outcome.None, EventDetails(trigger)))
    }

    /** Clears the remembered places, e.g. when the automation is switched off. */
    @Synchronized
    fun reset(context: Context) {
        Store(context).engineState = EngineState()
    }
}
