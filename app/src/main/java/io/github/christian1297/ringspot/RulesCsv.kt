package io.github.christian1297.ringspot

import java.time.DayOfWeek
import java.util.Locale
import java.util.UUID

/**
 * Export/import of the rules as neutral CSV (SPEC 8.2): RFC 4180 quoting, semicolon separator
 * (opens in German spreadsheet programs directly), one line per rule. Lists (Wi-Fi names,
 * Bluetooth devices) are line breaks inside one quoted cell. Pure Kotlin, unit tested.
 */
object RulesCsv {
    // Byte order mark, so spreadsheet programs open the file as UTF-8.
    private val BOM = Char(0xFEFF).toString()

    val HEADER = listOf("name", "aktiv", "symbol", "modus", "wlans", "breite", "laenge", "radius_m",
        "bluetooth", "tage", "von", "bis", "alle")

    data class ImportResult(val rules: List<Rule>, val skipped: Int)

    /** Limits against broken or foreign files; the same as in the editor ([Limits]). */
    const val MAX_RULES = Limits.MAX_RULES
    const val MAX_FILE_BYTES = 1_000_000
    private const val MAX_NAME = Limits.MAX_NAME
    private const val MAX_SSID = Limits.MAX_SSID

    fun write(rules: List<Rule>): String {
        val sb = StringBuilder(BOM)
        sb.append(HEADER.joinToString(";")).append("\r\n")
        rules.forEach { r ->
            val f = r.fence
            val s = r.schedule
            val cells = listOf(
                safe(r.name),
                if (r.enabled) "ja" else "nein",
                r.icon.name,
                r.modeAtPlace.name,
                safe(r.ssids.joinToString("\n")),
                f?.let { String.format(Locale.ROOT, "%.6f", it.latitude) } ?: "",
                f?.let { String.format(Locale.ROOT, "%.6f", it.longitude) } ?: "",
                f?.radiusMeters?.toInt()?.toString() ?: "",
                safe(r.bluetooth.joinToString("\n") { "${it.address} ${it.name}" }),
                s?.days?.sorted()?.joinToString(",") { it.name.take(3) } ?: "",
                s?.let { hhmm(it.startMinute) } ?: "",
                s?.let { hhmm(it.endMinute) } ?: "",
                if (r.matchAll) "ja" else "nein",
            )
            sb.append(cells.joinToString(";") { quote(it) }).append("\r\n")
        }
        return sb.toString()
    }

    /** Lines that cannot be read are skipped and counted. Unknown columns are ignored. */
    fun read(text: String): ImportResult {
        val rows = parse(text.removePrefix(BOM)).filter { row -> row.any { it.isNotBlank() } }
        if (rows.isEmpty()) return ImportResult(emptyList(), 0)
        val header = rows.first().map { it.trim().lowercase() }
        val col = HEADER.associateWith { header.indexOf(it) }
        if (col.getValue("name") < 0) return ImportResult(emptyList(), rows.size)
        var skipped = 0
        val rules = rows.drop(1).mapNotNull { row ->
            runCatching { toRule { key -> col.getValue(key).takeIf { it >= 0 }?.let { row.getOrNull(it) }?.trim().orEmpty() } }
                .getOrNull().also { if (it == null) skipped++ }
        }
        return ImportResult(rules.take(MAX_RULES), skipped + (rules.size - MAX_RULES).coerceAtLeast(0))
    }

    private fun toRule(cell: (String) -> String): Rule? {
        val name = unsafe(cell("name")).take(MAX_NAME).ifBlank { return null }
        val lat = cell("breite")
        val lon = cell("laenge")
        val fence = if (lat.isNotEmpty() || lon.isNotEmpty()) {
            val la = lat.toDouble()
            val lo = lon.toDouble()
            require(la in -90.0..90.0 && lo in -180.0..180.0)
            Fence(la, lo, (cell("radius_m").toFloatOrNull() ?: 150f).coerceIn(100f, 1000f))
        } else null
        val days = cell("tage")
        val schedule = if (days.isNotEmpty()) {
            val set = days.split(',').map { d -> DayOfWeek.entries.first { it.name.startsWith(d.trim().uppercase()) && d.trim().length >= 2 } }.toSet()
            val s = minutes(cell("von"))
            val e = minutes(cell("bis"))
            require(s != e)
            Schedule(set, s, e)
        } else null
        val rule = Rule(
            id = UUID.randomUUID().toString(),
            name = name,
            enabled = cell("aktiv").lowercase() !in setOf("nein", "no", "false", "0"),
            ssids = lines(unsafe(cell("wlans"))).map { Engine.normalizeSsid(it).take(MAX_SSID) }.filter { it.isNotEmpty() },
            fence = fence,
            modeAtPlace = RingMode.valueOf(cell("modus").uppercase()),
            icon = runCatching { PlaceIcon.valueOf(cell("symbol").uppercase()) }.getOrDefault(PlaceIcon.PLACE),
            bluetooth = lines(unsafe(cell("bluetooth"))).map { l ->
                val address = l.substringBefore(' ').trim()
                require(Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}").matches(address))
                BtDevice(address.uppercase(), l.substringAfter(' ', "").trim().take(MAX_NAME).ifEmpty { address })
            },
            schedule = schedule,
            // Empty or missing column: one detection is enough.
            matchAll = cell("alle").lowercase() in setOf("ja", "yes", "true", "1"),
        )
        return rule.takeIf { it.hasDetection }
    }

    /**
     * Gives imported rules names that are not [taken] yet and not used twice among themselves:
     * "Home" becomes "Home (2)", "Home (3)" … (see [ruleNameKey]). Stays within the name limit.
     */
    fun withUniqueNames(taken: Collection<String>, rules: List<Rule>): List<Rule> {
        val used = taken.mapTo(HashSet()) { ruleNameKey(it) }
        return rules.map { r ->
            var name = r.name.trim()
            var n = 2
            while (ruleNameKey(name) in used) {
                val suffix = " ($n)"
                name = r.name.trim().take(MAX_NAME - suffix.length).trimEnd() + suffix
                n++
            }
            used += ruleNameKey(name)
            r.copy(name = name)
        }
    }

    private fun lines(s: String) = s.split('\n', '\r').map { it.trim() }.filter { it.isNotEmpty() }

    private fun hhmm(m: Int) = String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60)

    private fun minutes(s: String): Int {
        val (h, m) = s.split(':').map { it.trim().toInt() }
        require(h in 0..23 && m in 0..59)
        return h * 60 + m
    }

    /**
     * Spreadsheet programs run a cell that starts with = + - @ as a formula (CSV injection). Such text
     * cells get a leading apostrophe, which the spreadsheet hides and [unsafe] removes on import.
     */
    private fun safe(s: String): String = if (s.firstOrNull() in FORMULA_START) "'$s" else s

    private fun unsafe(s: String): String =
        if (s.length > 1 && s[0] == '\'' && s[1] in FORMULA_START) s.substring(1) else s

    private val FORMULA_START = setOf('=', '+', '-', '@', '\t', '\r')

    private fun quote(s: String): String =
        if (s.any { it == ';' || it == '"' || it == '\n' || it == '\r' || it == ',' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    /** RFC 4180 with ';' as separator; quoted cells may contain separators, quotes and line breaks. */
    internal fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { cell.append('"'); i++ } else quoted = false
                } else cell.append(c)
            } else when (c) {
                '"' -> quoted = true
                ';' -> { row += cell.toString(); cell.clear() }
                // Line ends: \r\n (Windows), \n, and a lone \r (old Mac files).
                '\r', '\n' -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row += cell.toString(); cell.clear(); rows += row; row = mutableListOf()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString(); rows += row }
        return rows
    }
}
