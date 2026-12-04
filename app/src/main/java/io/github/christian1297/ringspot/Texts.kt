package io.github.christian1297.ringspot

import android.content.Context
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** Turns model values into localized texts (shared by UI and notifications). */
object Texts {
    fun mode(context: Context, mode: RingMode): String = context.getString(
        when (mode) {
            RingMode.LOUD -> R.string.mode_loud
            RingMode.VIBRATE -> R.string.mode_vibrate
        },
    )

    fun outside(context: Context, action: OutsideAction): String = context.getString(
        when (action) {
            OutsideAction.LOUD -> R.string.outside_loud
            OutsideAction.VIBRATE -> R.string.outside_vibrate
            OutsideAction.PREVIOUS -> R.string.outside_previous
            OutsideAction.NOTHING -> R.string.outside_nothing
        },
    )

    /** "Mo–Fr · ca. 22:00–06:30": the "approx." marks that switching is not to the minute (SPEC 2.5). */
    fun schedule(context: Context, s: Schedule): String =
        context.getString(R.string.schedule_text, days(context, s.days), time(s.startMinute), time(s.endMinute))

    fun scheduleTimes(context: Context, s: Schedule): String =
        context.getString(R.string.schedule_row, time(s.startMinute), time(s.endMinute))

    fun time(minuteOfDay: Int): String =
        LocalTime.of(minuteOfDay / 60, minuteOfDay % 60).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

    fun dayShort(day: DayOfWeek): String =
        day.getDisplayName(TextStyle.SHORT, Locale.getDefault()).removeSuffix(".")

    /** "Daily", "Weekends", "Mon–Fri", "Mon, Wed, Fri" … */
    fun days(context: Context, days: Set<DayOfWeek>): String {
        if (days.size == 7) return context.getString(R.string.schedule_every_day)
        if (days == setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)) return context.getString(R.string.schedule_weekend)
        val runs = mutableListOf<MutableList<DayOfWeek>>()
        DayOfWeek.entries.filter { it in days }.forEach { d ->
            val last = runs.lastOrNull()
            if (last != null && last.last().value + 1 == d.value) last += d else runs += mutableListOf(d)
        }
        return runs.joinToString(", ") { run ->
            if (run.size >= 3) "${dayShort(run.first())}–${dayShort(run.last())}" else run.joinToString(", ") { dayShort(it) }
        }
    }

    fun outcome(context: Context, o: Outcome): String? = when (o) {
        Outcome.None -> null
        is Outcome.Entered -> context.getString(R.string.event_entered, o.ruleName, mode(context, o.mode))
        is Outcome.Left -> context.getString(R.string.event_left, o.ruleName, mode(context, o.mode))
        is Outcome.Fallback -> context.getString(R.string.event_fallback, o.leftRuleName, o.ruleName, mode(context, o.mode))
        is Outcome.LeftUnchanged -> context.getString(R.string.event_left_unchanged, o.ruleName)
        is Outcome.SkippedDoNotDisturb -> context.getString(R.string.event_skipped_dnd, o.ruleName)
        is Outcome.ModeChanged -> context.getString(R.string.event_mode_changed, o.ruleName, mode(context, o.mode))
    }

    /** Rule names in [outcome]'s text, so the history can set them in bold. */
    fun ruleNames(o: Outcome): List<String> = when (o) {
        Outcome.None -> emptyList()
        is Outcome.Entered -> listOf(o.ruleName)
        is Outcome.Left -> listOf(o.ruleName)
        is Outcome.Fallback -> listOf(o.leftRuleName, o.ruleName)
        is Outcome.LeftUnchanged -> listOf(o.ruleName)
        is Outcome.SkippedDoNotDisturb -> listOf(o.ruleName)
        is Outcome.ModeChanged -> listOf(o.ruleName)
    }
}
