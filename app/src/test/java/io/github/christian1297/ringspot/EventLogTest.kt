package io.github.christian1297.ringspot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventLogTest {
    private val home = Rule("h", "Zuhause", ssids = listOf("Net"), fence = Fence(1.0, 2.0, 150f), modeAtPlace = RingMode.LOUD)
    private val car = Rule("c", "Auto", bluetooth = listOf(BtDevice("00:11:22:33:44:55", "Car kit")), modeAtPlace = RingMode.VIBRATE)
    private val rules = listOf(home, car)
    private val ringer = RingerSituation(RingMode.VIBRATE, false)

    @Test
    fun detailsNameMatchingRulesButNotTheWifi() {
        val event = Event.WifiConnected("Net")
        val r = Engine.process(rules, EngineState(), event, ringer)
        val d = EventLog.details(rules, event, ringer, EngineState(), r.state, r.setMode, true)
        assertEquals(Trigger.WIFI_CONNECTED, d.trigger)
        assertEquals(listOf("Zuhause"), d.names)
        assertEquals("Zuhause", d.winnerAfter)
        assertEquals(RingMode.LOUD, d.setMode)
        val homeCheck = d.rules.first { it.name == "Zuhause" }
        assertTrue(homeCheck.active)
        assertEquals(listOf(Detection.WIFI to true, Detection.FENCE to false), homeCheck.checks)
    }

    @Test
    fun unknownBluetoothDeviceIsShortened() {
        val event = Event.BluetoothConnected("AA:BB:CC:DD:EE:FF")
        val r = Engine.process(rules, EngineState(), event, ringer)
        val d = EventLog.details(rules, event, ringer, EngineState(), r.state, r.setMode, true)
        assertEquals(listOf("…EE:FF"), d.names)
        assertEquals(null, d.winnerAfter)
    }

    @Test
    fun refusedChangeAndProblems() {
        val event = Event.BluetoothConnected("00:11:22:33:44:55")
        val r = Engine.process(rules, EngineState(), event, ringer)
        val d = EventLog.details(rules, event, ringer, EngineState(), r.state, r.setMode, false)
        assertEquals(listOf("Car kit"), d.names)
        assertFalse(d.applied)
        val problem = EventDetails(Trigger.FENCE_FAILED)
        assertTrue(problem.isProblem)
    }

    @Test
    fun switchedOffRulesAreListedAsOff() {
        val off = listOf(home.copy(enabled = false), car)
        val d = EventLog.details(off, Event.Reevaluate, ringer, EngineState(), EngineState(), null, true)
        val h = d.rules.first { it.name == "Zuhause" }
        assertFalse(h.enabled)
        assertFalse(h.active)
    }

    @Test
    fun lateScheduleIsMeasuredFromTheWindowEdge() {
        val night = Rule("n", "Nacht", schedule = Schedule(java.time.DayOfWeek.entries.toSet(), 22 * 60, 6 * 60), modeAtPlace = RingMode.VIBRATE)
        val at = java.time.LocalDateTime.of(2026, 12, 4, 22, 14)
        val event = Event.ScheduleCheck(at)
        val r = Engine.process(listOf(night), EngineState(), event, ringer)
        val d = EventLog.details(listOf(night), event, ringer, EngineState(), r.state, r.setMode, true)
        assertEquals(14, d.lateMinutes)
        assertEquals(java.time.LocalDateTime.of(2026, 12, 4, 22, 0), night.schedule!!.lastChange(at))
    }

    @Test
    fun smallDelaysAreNotShown() {
        val event = Event.FenceEntered(setOf("h"), locatedAt = 1_000_000L)
        val r = Engine.process(rules, EngineState(), event, ringer)
        val d = EventLog.details(rules, event, ringer, EngineState(), r.state, r.setMode, true, nowMillis = 1_000_000L + 2 * 60_000)
        assertEquals(null, d.lateMinutes)
        val late = EventLog.details(rules, event, ringer, EngineState(), r.state, r.setMode, true, nowMillis = 1_000_000L + 9 * 60_000)
        assertEquals(9, late.lateMinutes)
    }

    @Test
    fun catchUpCountsOnlyWhenItChangedSomething() {
        val event = Event.WifiConnected("Net")
        val r = Engine.process(rules, EngineState(), event, ringer)
        assertTrue(EventLog.details(rules, event, ringer, EngineState(), r.state, r.setMode, true, catchUp = true).caughtUp)
        val again = Engine.process(rules, r.state, event, ringer)
        assertFalse(EventLog.details(rules, event, ringer, r.state, again.state, again.setMode, true, catchUp = true).caughtUp)
    }
}
