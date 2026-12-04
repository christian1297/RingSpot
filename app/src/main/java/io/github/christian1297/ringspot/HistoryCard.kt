package io.github.christian1297.ringspot

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import java.time.Instant
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * History (SPEC 8.1): closed it only says "History" and how many switches there were today, so it does
 * not repeat the status card. Open, the list starts with the newest entry. The list is at most
 * 40 % of the screen high and scrolls inside; above and below it the page scrolls, so it can be
 * skipped without collapsing it. Tapping an entry shows its details; the menu next to the
 * chevron adds the events that changed nothing and problems.
 */
@Composable
fun HistoryCard(history: List<LastEvent>, quiet: List<LastEvent>, open: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current
    val maxHeight = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height * 0.4f).toDp() }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var menu by rememberSaveable { mutableStateOf(false) }
    // Key of the open entry: time plus content, so two entries of the same millisecond stay apart.
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val entries = if (showAll) (history + quiet).sortedByDescending { it.timeMillis } else history
    val canOpen = entries.isNotEmpty()
    val today = remember(history) {
        val zone = ZoneId.systemDefault()
        val date = java.time.LocalDate.now(zone)
        history.count { Instant.ofEpochMilli(it.timeMillis).atZone(zone).toLocalDate() == date }
    }
    // toString: stable across restarts (enum hash codes are not).
    fun key(e: LastEvent) = "${e.timeMillis}:${e.toString().hashCode()}"
    fun tap(e: LastEvent) { expanded = if (expanded == key(e)) null else key(e) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(enabled = canOpen) { onToggle() }
                .heightIn(min = 60.dp).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_history), null, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.history_title), style = MaterialTheme.typography.bodyMedium)
                Text(
                    when {
                        history.isEmpty() -> stringResource(R.string.history_none_switched)
                        today == 0 -> stringResource(R.string.history_today_none)
                        else -> pluralStringResource(R.plurals.history_today, today, today)
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.history_menu))
                }
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    offset = DpOffset((-12).dp, 4.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.history_show_all)) },
                        trailingIcon = { if (showAll) Icon(painterResource(R.drawable.ic_check), null) },
                        onClick = { showAll = !showAll; menu = false },
                    )
                }
            }
            if (canOpen) IconButton(onClick = onToggle) {
                val turn by animateFloatAsState(if (open) 180f else 0f, motionSpec(), label = "chevron")
                Icon(
                    painterResource(R.drawable.ic_expand_more),
                    stringResource(if (open) R.string.history_collapse else R.string.history_expand),
                    Modifier.rotate(turn),
                )
            }
        }
        AnimatedVisibility(
            open && canOpen,
            enter = expandVertically(motionSpec()) + fadeIn(motionSpec()),
            exit = shrinkVertically(motionSpec()) + fadeOut(motionSpec()),
        ) {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val listState = rememberLazyListState()
                val scope = rememberCoroutineScope()
                val maxStretch = with(LocalDensity.current) { 40.dp.toPx() }
                val keepInside = remember(listState, scope, maxStretch) { EdgeBounce(listState, scope, maxStretch) }
                Box(Modifier.clipToBounds()) {
                    LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = maxHeight).nestedScroll(keepInside)
                            .graphicsLayer { translationY = keepInside.offset.value },
                        state = listState,
                    ) {
                    // No keys: two events may share the same millisecond (crashed with duplicate keys).
                    items(entries) { e ->
                        Column(Modifier.fillMaxWidth().clickable { tap(e) }.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)) {
                            Row {
                                Box(Modifier.width(28.dp).padding(top = 2.dp)) { EntryIcon(e) }
                                EntryText(context, e, Modifier.weight(1f))
                            }
                            AnimatedVisibility(expanded == key(e), enter = expandVertically(motionSpec()) + fadeIn(motionSpec()), exit = shrinkVertically(motionSpec()) + fadeOut(motionSpec())) {
                                DetailsBox(context, e, Modifier.padding(start = 28.dp, top = 6.dp))
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}

/**
 * Keeps scrolling inside the history list: at its ends the page does not scroll on. Instead
 * the list gives way a little and springs back, so the end does not feel abrupt. A list too
 * short to scroll passes everything on, so the page can still be scrolled there.
 */
private class EdgeBounce(
    private val list: LazyListState, private val scope: CoroutineScope, private val max: Float,
) : NestedScrollConnection {
    val offset = Animatable(0f)
    private var pulled = 0f
    private val scrolls get() = list.canScrollForward || list.canScrollBackward

    private fun pullTo(value: Float) {
        pulled = value
        scope.launch { offset.snapTo(value) }
    }

    private fun release(velocity: Float = 0f) {
        pulled = 0f
        scope.launch { offset.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow), velocity) }
    }

    // Moving back towards the list first undoes the pull.
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (pulled == 0f || sign(available.y) == sign(pulled)) return Offset.Zero
        val next = if (pulled > 0) (pulled + available.y).coerceAtLeast(0f) else (pulled + available.y).coerceAtMost(0f)
        val used = next - pulled
        pullTo(next)
        return Offset(0f, used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (!scrolls) return Offset.Zero
        if (source == NestedScrollSource.UserInput && available.y != 0f) {
            // The further it is pulled, the harder it gets.
            val resistance = (1f - abs(pulled) / max).coerceAtLeast(0f)
            pullTo((pulled + available.y * 0.5f * resistance).coerceIn(-max, max))
        }
        return available
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (pulled != 0f) release()
        return Velocity.Zero
    }

    // A fling that hits the end bounces briefly.
    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (!scrolls) return Velocity.Zero
        if (available.y != 0f) release((available.y * 0.15f).coerceIn(-max * 20, max * 20))
        return available
    }
}

/**
 * Problems get a warning, late or caught up switches a clock, quiet entries an info symbol;
 * normal switches none.
 */
@Composable
private fun EntryIcon(e: LastEvent) {
    val d = e.details ?: return
    val c = MaterialTheme.colorScheme
    val (icon, tint) = when {
        d.isProblem -> R.drawable.ic_warning to c.error
        d.caughtUp || d.lateMinutes != null -> R.drawable.ic_schedule to c.tertiary
        e.outcome == Outcome.None -> R.drawable.ic_info to c.onSurfaceVariant
        else -> return
    }
    Icon(painterResource(icon), null, Modifier.size(16.dp), tint)
}

@Composable
private fun EntryText(context: Context, e: LastEvent, modifier: Modifier) {
    val quiet = e.outcome == Outcome.None
    Column(modifier) {
        val d = e.details
        val text = if (quiet) d?.let { quietSummary(context, it) }.orEmpty() else Texts.outcome(context, e.outcome).orEmpty()
        val names = if (quiet) {
            // Only rule names, not Bluetooth devices.
            val ruleNames = if (d?.trigger in setOf(Trigger.WIFI_CONNECTED, Trigger.FENCE_ENTERED, Trigger.FENCE_EXITED)) d!!.names else emptyList()
            ruleNames + listOfNotNull(d?.winnerAfter)
        } else Texts.ruleNames(e.outcome)
        Text(
            boldNames(text, names),
            style = MaterialTheme.typography.bodyMedium,
            color = if (quiet) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
        )
        Text(shortTime(context, e.timeMillis), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Why it switched, or why not: three small headings (trigger, ringer mode, rules afterwards).
 * Rules carry the same badges as the rule list ("active", "lower priority"); switched off rules are grey
 * with a power symbol. Each detection is a small plaque: symbol plus check or cross.
 */
@Composable
private fun DetailsBox(context: Context, e: LastEvent, modifier: Modifier) {
    val d = e.details
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        if (d == null || d.isProblem) {
            Text(
                stringResource(
                    when {
                        d == null -> R.string.details_none
                        d.trigger == Trigger.FENCE_UNAVAILABLE -> R.string.details_fence_unavailable
                        else -> R.string.details_fence_failed
                    },
                ),
                style = MaterialTheme.typography.bodySmall, color = if (d == null) muted else Color.Unspecified,
            )
            return@Column
        }
        Heading(stringResource(R.string.details_h_trigger), top = 0.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(triggerIcon(d.trigger)), null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(triggerText(context, d), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(seconds(e.timeMillis), style = MaterialTheme.typography.bodySmall, color = muted)
        }
        // Missed or late (e.g. Android let the app sleep): said in words, not only by the clock symbol.
        val late = d.lateMinutes?.let { stringResource(R.string.details_late, it) }
        val caught = if (d.caughtUp) stringResource(R.string.details_caught_up) else null
        if (late != null || caught != null) Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Top) {
            Icon(painterResource(R.drawable.ic_schedule), null, Modifier.padding(top = 1.dp).size(16.dp), MaterialTheme.colorScheme.tertiary)
            Spacer(Modifier.width(10.dp))
            Text(listOfNotNull(late, caught).joinToString(" "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
        }
        Heading(stringResource(R.string.details_h_mode))
        val before = ringerText(context, d.modeBefore, d.dndBefore)
        val after = if (d.setMode != null && d.applied) Texts.mode(context, d.setMode) else before
        val note = when {
            d.setMode != null && !d.applied -> stringResource(R.string.details_refused, Texts.mode(context, d.setMode))
            e.outcome is Outcome.SkippedDoNotDisturb -> stringResource(R.string.details_skipped)
            before == after -> stringResource(R.string.details_nothing)
            else -> null
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(before, style = MaterialTheme.typography.titleMedium)
            Icon(painterResource(R.drawable.ic_arrow_forward), null, Modifier.padding(horizontal = 6.dp).size(16.dp), muted)
            Text(after, style = MaterialTheme.typography.titleMedium)
            if (note != null) Text(" · $note", style = MaterialTheme.typography.bodySmall, color = muted)
        }
        if (d.rules.isNotEmpty()) {
            Heading(stringResource(R.string.details_h_rules))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                d.rules.forEach { r -> RuleLine(context, r, applies = r.name == d.winnerAfter) }
            }
        }
    }
}

@Composable
private fun Heading(text: String, top: Dp = 12.dp) {
    Text(
        text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = top, bottom = 4.dp),
    )
}

@Composable
private fun RuleLine(context: Context, r: RuleCheck, applies: Boolean) {
    val c = MaterialTheme.colorScheme
    val fg = when {
        applies -> c.onPrimaryContainer
        r.enabled -> c.onSurface
        else -> c.onSurfaceVariant
    }
    Row(
        Modifier.fillMaxWidth()
            .background(if (applies) c.primaryContainer else Color.Transparent, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            r.name, style = MaterialTheme.typography.bodyMedium, color = fg, maxLines = 1,
            fontWeight = if (applies) FontWeight.SemiBold else null, modifier = Modifier.weight(1f, fill = true),
        )
        if (!r.enabled) {
            Icon(painterResource(R.drawable.ic_power), null, Modifier.size(16.dp), fg)
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.details_off), style = MaterialTheme.typography.labelSmall, color = fg)
            return@Row
        }
        r.checks.forEachIndexed { i, (kind, on) ->
            if (i > 0) {
                if (r.matchAll) Text("+", style = MaterialTheme.typography.labelMedium, color = fg, modifier = Modifier.padding(horizontal = 3.dp))
                else Spacer(Modifier.width(4.dp))
            }
            Plaque(context, kind, on, applies)
        }
        if (applies || r.active) {
            Spacer(Modifier.width(6.dp))
            Text(
                stringResource(if (applies) R.string.badge_active else R.string.badge_here),
                style = MaterialTheme.typography.labelSmall,
                color = if (applies) c.onPrimary else fg,
                modifier = Modifier
                    .then(if (applies) Modifier.background(c.primary, RoundedCornerShape(50)) else Modifier.border(1.dp, c.outline, RoundedCornerShape(50)))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

/** One detection: its symbol plus a check (applies, tinted) or a cross (does not apply, outlined). */
@Composable
private fun Plaque(context: Context, kind: Detection, on: Boolean, onWinner: Boolean) {
    val c = MaterialTheme.colorScheme
    val fg = if (onWinner) c.onPrimaryContainer else c.onSurface
    val label = context.getString(if (on) R.string.details_check_yes else R.string.details_check_no, detectionName(context, kind))
    Row(
        Modifier
            .then(
                if (on) Modifier.background(if (onWinner) c.primary.copy(alpha = 0.18f) else c.surfaceVariant, RoundedCornerShape(8.dp))
                else Modifier.border(1.dp, c.outlineVariant, RoundedCornerShape(8.dp)),
            )
            .alpha(if (on) 1f else 0.6f)
            .padding(horizontal = 5.dp, vertical = 2.dp)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(detectionIcon(kind)), null, Modifier.size(15.dp), fg)
        Icon(painterResource(if (on) R.drawable.ic_check else R.drawable.ic_close), null, Modifier.size(13.dp), fg)
    }
}

private fun ringerText(context: Context, mode: RingMode?, dnd: Boolean) = when {
    dnd -> context.getString(R.string.ringer_dnd)
    mode == null -> context.getString(R.string.ringer_silent)
    else -> Texts.mode(context, mode)
}

private fun detectionIcon(d: Detection) = when (d) {
    Detection.WIFI -> R.drawable.ic_wifi
    Detection.FENCE -> R.drawable.ic_my_location
    Detection.BLUETOOTH -> R.drawable.ic_bluetooth
    Detection.SCHEDULE -> R.drawable.ic_schedule
}

private fun triggerIcon(t: Trigger) = when (t) {
    Trigger.WIFI_CONNECTED, Trigger.WIFI_LOST -> R.drawable.ic_wifi
    Trigger.FENCE_ENTERED, Trigger.FENCE_EXITED -> R.drawable.ic_my_location
    Trigger.BT_CONNECTED, Trigger.BT_DISCONNECTED, Trigger.BT_SYNC, Trigger.BT_OFF, Trigger.BT_NO_PERMISSION -> R.drawable.ic_bluetooth
    Trigger.SCHEDULE -> R.drawable.ic_schedule
    Trigger.REEVALUATE -> R.drawable.ic_history
    Trigger.FENCE_UNAVAILABLE, Trigger.FENCE_FAILED -> R.drawable.ic_warning
}

private fun seconds(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalTime().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM))

private fun detectionName(context: Context, d: Detection) = context.getString(
    when (d) {
        Detection.WIFI -> R.string.detect_wifi
        Detection.FENCE -> R.string.detect_fence
        Detection.BLUETOOTH -> R.string.detect_bluetooth
        Detection.SCHEDULE -> R.string.detect_schedule
    },
)

/** "Place entered: Home", "Wi-Fi connected (no rule)" … */
private fun triggerText(context: Context, d: EventDetails): String {
    val base = context.getString(
        when (d.trigger) {
            Trigger.WIFI_CONNECTED -> R.string.trigger_wifi_connected
            Trigger.WIFI_LOST -> R.string.trigger_wifi_lost
            Trigger.FENCE_ENTERED -> R.string.trigger_fence_entered
            Trigger.FENCE_EXITED -> R.string.trigger_fence_exited
            Trigger.BT_CONNECTED -> R.string.trigger_bt_connected
            Trigger.BT_DISCONNECTED -> R.string.trigger_bt_disconnected
            Trigger.BT_SYNC -> R.string.trigger_bt_sync
            Trigger.BT_OFF -> R.string.trigger_bt_off
            Trigger.BT_NO_PERMISSION -> R.string.trigger_bt_no_permission
            Trigger.REEVALUATE -> R.string.trigger_reevaluate
            Trigger.SCHEDULE -> R.string.trigger_schedule
            Trigger.FENCE_UNAVAILABLE -> R.string.trigger_fence_unavailable
            Trigger.FENCE_FAILED -> R.string.trigger_fence_failed
        },
    )
    return when {
        d.names.isNotEmpty() -> context.getString(R.string.trigger_with_names, base, d.names.joinToString(", "))
        d.trigger == Trigger.WIFI_CONNECTED -> context.getString(R.string.trigger_wifi_unknown, base)
        else -> base
    }
}

/** One line for an event that changed nothing: "Wi-Fi lost · Home stays active". */
private fun quietSummary(context: Context, d: EventDetails): String = when {
    d.isProblem -> triggerText(context, d)
    d.winnerAfter != null -> context.getString(R.string.quiet_keeps, triggerText(context, d), d.winnerAfter)
    else -> context.getString(R.string.quiet_nothing, triggerText(context, d))
}

/**
 * [text] with [names] in bold, so rule names stand out from the rest. Only whole words: a rule
 * named "Bü" does not make the "Bü" in "Büro" bold.
 */
internal fun boldRanges(text: String, names: List<String>): List<IntRange> {
    fun isWordChar(c: Char) = c.isLetterOrDigit()
    val ranges = mutableListOf<IntRange>()
    names.filter { it.isNotBlank() }.distinct().forEach { name ->
        var i = text.indexOf(name)
        while (i >= 0) {
            val end = i + name.length
            val startsWord = i == 0 || !isWordChar(text[i - 1]) || !isWordChar(name.first())
            val endsWord = end == text.length || !isWordChar(text[end]) || !isWordChar(name.last())
            if (startsWord && endsWord) ranges += i until end
            i = text.indexOf(name, end)
        }
    }
    return ranges
}

private fun boldNames(text: String, names: List<String>): AnnotatedString = buildAnnotatedString {
    append(text)
    boldRanges(text, names).forEach { addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), it.first, it.last + 1) }
}
