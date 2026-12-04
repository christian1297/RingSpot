package io.github.christian1297.ringspot

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek

class RulesCsvTest {
    private val rules = listOf(
        Rule("1", "Büro; \"neu\"", ssids = listOf("Net;1", "Net,2"), fence = Fence(1.5, -2.25, 200f),
            modeAtPlace = RingMode.VIBRATE, icon = PlaceIcon.WORK),
        Rule("2", "Auto", enabled = false, bluetooth = listOf(BtDevice("00:11:22:33:44:55", "Car kit")),
            modeAtPlace = RingMode.LOUD, icon = PlaceIcon.CAR),
        Rule("3", "Nacht", schedule = Schedule(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), 22 * 60, 6 * 60 + 30),
            icon = PlaceIcon.SLEEP, matchAll = true),
    )

    @Test
    fun roundTripKeepsEverythingButIds() {
        val back = RulesCsv.read(RulesCsv.write(rules))
        assertEquals(0, back.skipped)
        assertEquals(rules.map { it.copy(id = "") }, back.rules.map { it.copy(id = "") })
    }

    @Test
    fun invalidLinesAreSkipped() {
        val csv = "name;modus;wlans;breite;laenge\r\nOk;LOUD;Net;;\r\nNoDetection;LOUD;;;\r\nBadMode;LOUDER;Net;;\r\nBadLat;LOUD;;99;1\r\n"
        val res = RulesCsv.read(csv)
        assertEquals(listOf("Ok"), res.rules.map { it.name })
        assertEquals(3, res.skipped)
    }

    @Test
    fun headerOnlyNeedsKnownColumnsInAnyOrder() {
        val res = RulesCsv.read("modus;name;tage;von;bis\nVIBRATE;Abend;MON,TUE;18:00;20:00\n")
        val s = res.rules.single().schedule!!
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY), s.days)
        assertEquals(18 * 60, s.startMinute)
    }

    @Test
    fun formulasAreDefusedOnExportAndRestoredOnImport() {
        val evil = listOf(Rule("1", "=HYPERLINK(\"x\")", ssids = listOf("+Net"), modeAtPlace = RingMode.LOUD))
        val csv = RulesCsv.write(evil)
        assertEquals(false, csv.lines().drop(1).any { line -> line.split(';').any { it.trimStart('"').startsWith("=") || it.trimStart('"').startsWith("+") } })
        val back = RulesCsv.read(csv).rules.single()
        assertEquals("=HYPERLINK(\"x\")", back.name)
        assertEquals(listOf("+Net"), back.ssids)
    }

    @Test
    fun oldMacLineEndsAreRead() {
        val res = RulesCsv.read("name;modus;wlans\rA;LOUD;Net1\rB;VIBRATE;Net2\r")
        assertEquals(listOf("A", "B"), res.rules.map { it.name })
    }

    @Test
    fun tooManyRulesAreCutAndCounted() {
        val csv = "name;modus;wlans\n" + (1..RulesCsv.MAX_RULES + 5).joinToString("\n") { "R$it;LOUD;Net" }
        val res = RulesCsv.read(csv)
        assertEquals(RulesCsv.MAX_RULES, res.rules.size)
        assertEquals(5, res.skipped)
    }

    @Test
    fun importedNamesAreMadeUnique() {
        val imported = listOf(Rule("a", "Home"), Rule("b", " home "), Rule("c", "Work"), Rule("d", "Home (2)"))
        val names = RulesCsv.withUniqueNames(listOf("HOME", "Office"), imported).map { it.name }
        assertEquals(listOf("Home (2)", "home (3)", "Work", "Home (2) (2)"), names)
    }

    @Test
    fun uniqueNameStaysWithinTheLimit() {
        val long = "x".repeat(Limits.MAX_NAME)
        val name = RulesCsv.withUniqueNames(listOf(long), listOf(Rule("a", long))).single().name
        assertEquals(Limits.MAX_NAME, name.length)
        assertEquals(true, name.endsWith(" (2)"))
    }
}
