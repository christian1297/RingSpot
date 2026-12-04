package io.github.christian1297.ringspot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EngineTest {
    private val fence = Fence(1.0, 2.0, 150f)
    private val work = Rule("w", "Work", ssids = listOf("WorkNet"), fence = fence,
        modeAtPlace = RingMode.VIBRATE)
    private val home = Rule("h", "Home", ssids = listOf("HomeNet"),
        modeAtPlace = RingMode.LOUD)
    private val rules = listOf(work, home)

    private val loud = RingerSituation(RingMode.LOUD, doNotDisturb = false)
    private val vibrate = RingerSituation(RingMode.VIBRATE, doNotDisturb = false)

    /** [outside] = what happens outside all rules (default: nothing). */
    private fun run(
        state: EngineState, event: Event, ringer: RingerSituation, r: List<Rule> = rules,
        outside: OutsideAction = OutsideAction.NOTHING,
    ) = Engine.process(r, state, event, ringer, outside)

    @Test
    fun enteringByWifiSetsModeOfPlace() {
        val res = run(EngineState(), Event.WifiConnected("\"WorkNet\""), loud)
        assertEquals(RingMode.VIBRATE, res.setMode)
        assertEquals(Outcome.Entered("Work", RingMode.VIBRATE), res.outcome)
        assertEquals(RingMode.LOUD, res.state.modeBefore)
    }

    @Test
    fun repeatedEventDoesNothing() {
        val s1 = run(EngineState(), Event.WifiConnected("WorkNet"), loud).state
        val res = run(s1, Event.WifiConnected("WorkNet"), vibrate)
        assertNull(res.setMode)
        assertEquals(Outcome.None, res.outcome)
    }

    @Test
    fun wifiLostWhileInsideFenceIsNotLeaving() {
        var s = run(EngineState(), Event.WifiConnected("WorkNet"), loud).state
        s = run(s, Event.FenceEntered(setOf("w")), vibrate).state
        val res = run(s, Event.WifiLost, vibrate)
        assertEquals(Outcome.None, res.outcome)
    }

    @Test
    fun leavingAfterWifiAndFenceAppliesOutsideAction() {
        var s = run(EngineState(), Event.WifiConnected("WorkNet"), loud).state
        s = run(s, Event.FenceEntered(setOf("w")), vibrate).state
        s = run(s, Event.WifiLost, vibrate).state
        val res = run(s, Event.FenceExited(setOf("w")), vibrate, outside = OutsideAction.LOUD)
        assertEquals(RingMode.LOUD, res.setMode)
        assertEquals(Outcome.Left("Work", RingMode.LOUD), res.outcome)
    }

    @Test
    fun outsideActionAppliesEvenAfterManualChange() {
        val r = listOf(work)
        val s = run(EngineState(), Event.WifiConnected("WorkNet"), vibrate, r).state
        // User switched to loud by hand while at work; the configured action still applies.
        val res = run(s, Event.WifiLost, loud, r, OutsideAction.VIBRATE)
        assertEquals(RingMode.VIBRATE, res.setMode)
        assertEquals(Outcome.Left("Work", RingMode.VIBRATE), res.outcome)
    }

    @Test
    fun outsideActionNothingIsTheDefaultAndKeepsMode() {
        val r = listOf(Rule("x", "X", ssids = listOf("XNet")))
        val s = run(EngineState(), Event.WifiConnected("XNet"), loud, r).state
        val res = run(s, Event.WifiLost, vibrate, r)
        assertNull(res.setMode)
        assertEquals(Outcome.LeftUnchanged("X"), res.outcome)
    }

    @Test
    fun doNotDisturbBlocksEntering() {
        val res = run(EngineState(), Event.WifiConnected("WorkNet"), RingerSituation(RingMode.LOUD, doNotDisturb = true))
        assertNull(res.setMode)
        assertEquals(Outcome.SkippedDoNotDisturb("Work"), res.outcome)
    }

    @Test
    fun silentBlocksEntering() {
        val res = run(EngineState(), Event.WifiConnected("WorkNet"), RingerSituation(null, doNotDisturb = false))
        assertNull(res.setMode)
    }

    @Test
    fun outsideActionPreviousRestoresModeBeforeEntering() {
        val r = listOf(work)
        val s = run(EngineState(), Event.WifiConnected("WorkNet"), vibrate, r).state
        // Mode at place equals previous mode here; switch the rule to loud to see the restore.
        val r2 = listOf(work.copy(modeAtPlace = RingMode.LOUD))
        val s2 = run(EngineState(), Event.WifiConnected("WorkNet"), vibrate, r2).state
        val res = run(s2, Event.WifiLost, loud, r2, OutsideAction.PREVIOUS)
        assertEquals(RingMode.VIBRATE, res.setMode)
        assertEquals(RingMode.VIBRATE, s.modeBefore)
    }

    @Test
    fun outsideActionNothingKeepsMode() {
        val s = run(EngineState(), Event.WifiConnected("HomeNet"), vibrate).state
        val res = run(s, Event.WifiLost, loud)
        assertNull(res.setMode)
        assertEquals(Outcome.LeftUnchanged("Home"), res.outcome)
    }

    @Test
    fun higherRuleTakesOverAndFallbackOnLeaving() {
        // Home is above work. Inside the work fence, then the home Wi-Fi connects (overlapping places).
        val r = listOf(home, work)
        var s = run(EngineState(), Event.FenceEntered(setOf("w")), loud, r).state
        val enterHome = run(s, Event.WifiConnected("HomeNet"), vibrate, r)
        assertEquals(Outcome.Entered("Home", RingMode.LOUD), enterHome.outcome)
        s = enterHome.state
        // Home Wi-Fi lost, still inside the work fence: work mode applies again.
        val res = run(s, Event.WifiLost, loud, r)
        assertEquals(Outcome.Fallback("Home", "Work", RingMode.VIBRATE), res.outcome)
        assertEquals(RingMode.VIBRATE, res.setMode)
    }

    @Test
    fun switchingDirectlyToAnotherWifiEntersNewPlace() {
        val s = run(EngineState(), Event.WifiConnected("WorkNet"), loud).state
        val res = run(s, Event.WifiConnected("HomeNet"), vibrate)
        assertEquals(Outcome.Entered("Home", RingMode.LOUD), res.outcome)
        // modeBefore stays the one from before the first place.
        assertEquals(RingMode.LOUD, res.state.modeBefore)
    }

    @Test
    fun disabledRulesAreIgnored() {
        val r = listOf(work.copy(enabled = false))
        val res = run(EngineState(), Event.WifiConnected("WorkNet"), loud, r)
        assertNull(res.setMode)
        assertEquals(Outcome.None, res.outcome)
    }

    @Test
    fun fenceEventForRuleWithoutFenceIsIgnored() {
        val res = run(EngineState(), Event.FenceEntered(setOf("h")), loud)
        assertEquals(Outcome.None, res.outcome)
    }

    // ---- Bluetooth ----

    private val car = Rule("c", "Car", bluetooth = listOf(BtDevice("AA", "Car kit")),
        modeAtPlace = RingMode.LOUD)

    @Test
    fun bluetoothConnectAndDisconnect() {
        val r = listOf(car)
        val s = run(EngineState(), Event.BluetoothConnected("AA"), vibrate, r)
        assertEquals(Outcome.Entered("Car", RingMode.LOUD), s.outcome)
        val res = run(s.state, Event.BluetoothDisconnected("AA"), loud, r, OutsideAction.PREVIOUS)
        assertEquals(Outcome.Left("Car", RingMode.VIBRATE), res.outcome)
    }

    @Test
    fun devicesAreForgottenWhileNoRuleUsesBluetooth() {
        // Car rule switched off in the car, switched on again at home: the car kit must not count.
        val s = run(EngineState(), Event.BluetoothConnected("AA"), vibrate, listOf(car)).state
        val off = run(s, Event.Reevaluate, loud, listOf(car.copy(enabled = false))).state
        assertEquals(emptySet<String>(), off.btConnected)
        val on = run(off, Event.Reevaluate, loud, listOf(car))
        assertEquals(Outcome.None, on.outcome)
        assertNull(on.state.winner)
        // The start query finds nothing: without the fix the remembered car kit would make the rule active.
        val sync = run(on.state, Event.BluetoothSync(emptySet()), loud, listOf(car))
        assertEquals(Outcome.None, sync.outcome)
        assertNull(sync.state.winner)
    }

    @Test
    fun devicesAreKeptWhileAnotherRuleUsesBluetooth() {
        val watch = Rule("x", "Watch", bluetooth = listOf(BtDevice("BB", "Watch")), modeAtPlace = RingMode.VIBRATE)
        val s = run(EngineState(), Event.BluetoothConnected("AA"), vibrate, listOf(car, watch)).state
        val res = run(s, Event.Reevaluate, loud, listOf(car.copy(enabled = false), watch))
        assertEquals(setOf("AA"), res.state.btConnected)
    }

    @Test
    fun foreignBluetoothDeviceIsIgnored() {
        val res = run(EngineState(), Event.BluetoothConnected("BB"), vibrate, listOf(car))
        assertEquals(Outcome.None, res.outcome)
        assertEquals(setOf("BB"), res.state.btConnected)
    }

    @Test
    fun bluetoothOffEndsRule() {
        val r = listOf(car)
        val s = run(EngineState(), Event.BluetoothSync(setOf("AA")), vibrate, r).state
        val res = run(s, Event.BluetoothOff, loud, r, OutsideAction.PREVIOUS)
        assertEquals(Outcome.Left("Car", RingMode.VIBRATE), res.outcome)
    }

    @Test
    fun lostBluetoothPermissionEndsRule() {
        val r = listOf(car)
        val s = run(EngineState(), Event.BluetoothSync(setOf("AA")), vibrate, r).state
        val res = run(s, Event.BluetoothNoPermission, loud, r, OutsideAction.PREVIOUS)
        assertEquals(Outcome.Left("Car", RingMode.VIBRATE), res.outcome)
        assertEquals(emptySet<String>(), res.state.btConnected)
    }

    @Test
    fun syncOnlyAddsDevices() {
        // A watch connected without an audio profile: a query that does not see it must not end the rule.
        val r = listOf(car)
        val s = run(EngineState(), Event.BluetoothConnected("AA"), vibrate, r).state
        val res = run(s, Event.BluetoothSync(emptySet()), loud, r, OutsideAction.PREVIOUS)
        assertEquals(Outcome.None, res.outcome)
        assertEquals(setOf("AA"), res.state.btConnected)
    }

    // ---- Schedule ----

    private val mon = java.time.LocalDate.of(2026, 12, 7) // a Monday
    private fun at(dayOffset: Long, h: Int, m: Int) = mon.plusDays(dayOffset).atTime(h, m)
    private val night = Schedule(setOf(java.time.DayOfWeek.MONDAY), 22 * 60, 6 * 60 + 30)

    @Test
    fun overnightScheduleBelongsToStartDay() {
        assertEquals(false, night.isActive(at(0, 21, 59)))
        assertEquals(true, night.isActive(at(0, 22, 0)))
        assertEquals(true, night.isActive(at(1, 6, 29)))
        assertEquals(false, night.isActive(at(1, 6, 30)))
        // Sunday night is not selected.
        assertEquals(false, night.isActive(at(0, 3, 0)))
    }

    @Test
    fun nextChangeFindsNextBoundary() {
        assertEquals(at(0, 22, 0), night.nextChange(at(0, 12, 0)))
        assertEquals(at(1, 6, 30), night.nextChange(at(0, 23, 0)))
        assertEquals(at(7, 22, 0), night.nextChange(at(1, 7, 0)))
    }

    @Test
    fun scheduleCheckEntersAndLeaves() {
        val r = listOf(Rule("n", "Night", schedule = night, modeAtPlace = RingMode.VIBRATE))
        val s = run(EngineState(), Event.ScheduleCheck(at(0, 22, 5)), loud, r)
        assertEquals(Outcome.Entered("Night", RingMode.VIBRATE), s.outcome)
        val res = run(s.state, Event.ScheduleCheck(at(1, 6, 40)), vibrate, r, OutsideAction.LOUD)
        assertEquals(Outcome.Left("Night", RingMode.LOUD), res.outcome)
    }

    @Test
    fun scheduleStartingAtWorkWinsAndWorkAppliesAfterwards() {
        val nightRule = Rule("n", "Night", schedule = night, modeAtPlace = RingMode.LOUD)
        val r = listOf(nightRule, work)
        var s = run(EngineState(), Event.WifiConnected("WorkNet"), loud, r).state
        s = run(s, Event.ScheduleCheck(at(0, 22, 1)), vibrate, r).state
        val res = run(s, Event.ScheduleCheck(at(1, 6, 31)), loud, r)
        assertEquals(Outcome.Fallback("Night", "Work", RingMode.VIBRATE), res.outcome)
    }

    @Test
    fun lowerRuleIsCoveredUntilTheHigherOneEnds() {
        // Work is above home: home detected later does not win (first match, like a firewall).
        var s = run(EngineState(), Event.FenceEntered(setOf("w")), loud).state
        val covered = run(s, Event.WifiConnected("HomeNet"), vibrate)
        assertEquals(Outcome.None, covered.outcome)
        assertNull(covered.setMode)
        s = covered.state
        assertEquals("w", s.winner)
        // Leaving work while home still applies: home takes over.
        val res = run(s, Event.FenceExited(setOf("w")), vibrate)
        assertEquals(Outcome.Fallback("Work", "Home", RingMode.LOUD), res.outcome)
        assertEquals("h", res.state.winner)
    }

    @Test
    fun reorderingTakesEffectAtNextEvent() {
        val nightRule = Rule("n", "Night", schedule = night, modeAtPlace = RingMode.VIBRATE)
        var s = run(EngineState(), Event.WifiConnected("HomeNet"), loud, listOf(home, nightRule)).state
        s = run(s, Event.ScheduleCheck(at(0, 23, 0)), loud, listOf(home, nightRule)).state
        assertEquals("h", s.winner)
        // Night moved to the top; saving the order triggers a check.
        val res = run(s, Event.ScheduleCheck(at(0, 23, 1)), loud, listOf(nightRule, home))
        assertEquals(Outcome.Entered("Night", RingMode.VIBRATE), res.outcome)
        assertEquals(RingMode.VIBRATE, res.setMode)
    }

    @Test
    fun disablingTheWinnerHandsOverToTheNextActiveRule() {
        val r = listOf(work, home)
        var s = run(EngineState(), Event.FenceEntered(setOf("w")), loud, r).state
        s = run(s, Event.WifiConnected("HomeNet"), vibrate, r).state
        val res = run(s, Event.Reevaluate, vibrate, listOf(work.copy(enabled = false), home))
        assertEquals(Outcome.Fallback("Work", "Home", RingMode.LOUD), res.outcome)
        assertEquals("h", res.state.winner)
    }

    @Test
    fun disablingTheOnlyActiveRuleAppliesOutside() {
        val s = run(EngineState(), Event.FenceEntered(setOf("w")), loud).state
        val res = run(s, Event.Reevaluate, vibrate, listOf(work.copy(enabled = false), home), OutsideAction.PREVIOUS)
        assertEquals(Outcome.Left("Work", RingMode.LOUD), res.outcome)
        assertNull(res.state.winner)
    }

    @Test
    fun deletingTheWinnerKeepsItsNameInTheHistory() {
        val s = run(EngineState(), Event.FenceEntered(setOf("w")), loud).state
        val res = run(s, Event.Reevaluate, vibrate, listOf(home), OutsideAction.LOUD)
        assertEquals(Outcome.Left("Work", RingMode.LOUD), res.outcome)
    }

    @Test
    fun removedDetectionNoLongerKeepsTheRuleActive() {
        // Inside the fence, then the fence is removed from the rule: no exit will ever come.
        val s = run(EngineState(), Event.FenceEntered(setOf("w")), loud).state
        val withoutFence = listOf(work.copy(fence = null), home)
        val res = run(s, Event.Reevaluate, vibrate, withoutFence, OutsideAction.LOUD)
        assertEquals(Outcome.Left("Work", RingMode.LOUD), res.outcome)
        assertEquals(false, res.state.rules.getValue("w").inFence)
    }

    @Test
    fun reevaluateWithoutChangesDoesNothing() {
        val s = run(EngineState(), Event.WifiConnected("HomeNet"), vibrate).state
        val res = run(s, Event.Reevaluate, loud)
        assertEquals(Outcome.None, res.outcome)
    }

    // ---- "All apply" (SPEC 2.6) ----
    private val office = Rule("o", "Office", ssids = listOf("WorkNet"), schedule = Schedule(setOf(java.time.DayOfWeek.MONDAY), 8 * 60, 17 * 60),
        modeAtPlace = RingMode.VIBRATE, matchAll = true)

    @Test
    fun allApplyNeedsEveryDetection() {
        val r = listOf(office)
        val wifi = run(EngineState(), Event.WifiConnected("WorkNet"), loud, r)
        assertEquals(Outcome.None, wifi.outcome)
        val both = run(wifi.state, Event.ScheduleCheck(at(0, 9, 0)), loud, r)
        assertEquals(Outcome.Entered("Office", RingMode.VIBRATE), both.outcome)
    }

    @Test
    fun allApplyEndsWhenOneDetectionEnds() {
        val r = listOf(office)
        val s = run(run(EngineState(), Event.WifiConnected("WorkNet"), loud, r).state, Event.ScheduleCheck(at(0, 9, 0)), loud, r).state
        val res = run(s, Event.ScheduleCheck(at(0, 17, 0)), vibrate, r, outside = OutsideAction.LOUD)
        assertEquals(Outcome.Left("Office", RingMode.LOUD), res.outcome)
    }

    @Test
    fun switchingToAllApplyEndsARuleThatNoLongerMatches() {
        val any = listOf(office.copy(matchAll = false))
        val s = run(EngineState(), Event.WifiConnected("WorkNet"), loud, any).state
        assertEquals("o", s.winner)
        val res = run(s, Event.Reevaluate, vibrate, listOf(office), outside = OutsideAction.LOUD)
        assertEquals(Outcome.Left("Office", RingMode.LOUD), res.outcome)
    }

    @Test
    fun changingTheModeOfTheActiveRuleSetsItAtOnce() {
        val s = run(EngineState(), Event.WifiConnected("WorkNet"), loud).state
        assertEquals(RingMode.VIBRATE, s.winnerMode)
        val edited = listOf(work.copy(modeAtPlace = RingMode.LOUD), home)
        val res = run(s, Event.Reevaluate, vibrate, edited)
        assertEquals(Outcome.ModeChanged("Work", RingMode.LOUD), res.outcome)
        assertEquals(RingMode.LOUD, res.setMode)
        assertEquals(RingMode.LOUD, res.state.winnerMode)
        // Saved again without a change: nothing happens.
        assertEquals(Outcome.None, run(res.state, Event.Reevaluate, loud, edited).outcome)
    }

    @Test
    fun otherChangesOfTheActiveRuleDoNotSwitch() {
        val s = run(EngineState(), Event.WifiConnected("WorkNet"), loud).state
        // Changed by hand to loud, then only the name is edited: the user's choice stays.
        val res = run(s, Event.Reevaluate, loud, listOf(work.copy(name = "Office"), home))
        assertEquals(Outcome.None, res.outcome)
        assertNull(res.setMode)
    }

    @Test
    fun changedModeIsNotSetDuringDoNotDisturb() {
        val s = run(EngineState(), Event.WifiConnected("WorkNet"), loud).state
        val res = run(s, Event.Reevaluate, RingerSituation(RingMode.VIBRATE, doNotDisturb = true), listOf(work.copy(modeAtPlace = RingMode.LOUD), home))
        assertEquals(Outcome.SkippedDoNotDisturb("Work"), res.outcome)
        assertNull(res.setMode)
    }

    @Test
    fun stateOfAnOlderVersionDoesNotSwitch() {
        // Saved before winnerMode existed: unknown, so editing does not count as a change.
        val s = run(EngineState(), Event.WifiConnected("WorkNet"), loud).state.copy(winnerMode = null)
        val res = run(s, Event.Reevaluate, vibrate, listOf(work.copy(modeAtPlace = RingMode.LOUD), home))
        assertEquals(Outcome.None, res.outcome)
        assertEquals(RingMode.LOUD, res.state.winnerMode)
    }
}
