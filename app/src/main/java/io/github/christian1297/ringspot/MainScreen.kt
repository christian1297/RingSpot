package io.github.christian1297.ringspot

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(tick: Int, onRefresh: () -> Unit, onEdit: (String?) -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    // Re-read on every change signal (tick).
    val rules = remember(tick) { store.rules }
    val automation = remember(tick) { store.automationEnabled }
    val state = remember(tick) { store.engineState }
    val history = remember(tick) { store.history }
    val quiet = remember(tick) { store.quietEvents }
    // A changed mode of the active rule does not end its "since".
    val last = history.firstOrNull { it.outcome !is Outcome.ModeChanged }
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    val btMissing = remember(tick) { rules.any { it.enabled && it.bluetooth.isNotEmpty() } && !Bluetooth.hasPermission(context) }
    val ringer = remember(tick) { Device.ringer(context) }
    val fine = remember(tick) { Device.hasFineLocation(context) }
    val background = remember(tick) { Device.hasBackgroundLocation(context) }
    val locationOn = remember(tick) { Device.isLocationOn(context) }
    val restricted = remember(tick) { Device.isBackgroundRestricted(context) }
    val hibernatable = remember(tick) { Device.canBeHibernated(context) }
    val fenceUnavailable = remember(tick) {
        store.geofenceUnavailable && rules.any { it.enabled && it.fence != null }
    }
    val outside = remember(tick) { store.outside }
    var outsideSheet by rememberSaveable { mutableStateOf(false) }
    var tooMany by rememberSaveable { mutableStateOf(false) }
    val activeId = if (automation) Engine.winner(rules, state.rules) else null
    val activeIds = if (automation) rules.filter { it.isActive(state.rules[it.id]) }.mapTo(HashSet()) { it.id } else emptySet()
    val activeRule = rules.firstOrNull { it.id == activeId }
    // Changed by hand while a rule applies (also silent or Do Not Disturb): live comparison, nothing
    // is stored. RingSpot switches again only at the next change of the rules (SPEC 3.2).
    val overridden = activeRule != null && (ringer.doNotDisturb || ringer.mode != activeRule.modeAtPlace)
    // RingSpot did not switch to the active rule because of Do Not Disturb: not "changed manually".
    val skipped = activeRule != null && (history.firstOrNull()?.outcome as? Outcome.SkippedDoNotDisturb)?.ruleName == activeRule.name

    // Order = priority (SPEC 3.2). While dragging, the new order is only shown; it is saved on drop.
    val listState = rememberLazyListState()
    var order by remember { mutableStateOf<List<Rule>?>(null) }
    val shown = order ?: rules
    val currentRules by rememberUpdatedState(rules)
    val reorderScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val reorder = remember(listState) {
        ReorderState(
            listState,
            reorderScope,
            edge = with(density) { 64.dp.toPx() },
            maxSpeed = with(density) { 14.dp.toPx() },
            movable = { (order ?: currentRules).mapTo(HashSet<Any>()) { it.id } },
            onMove = { from, to ->
                val l = (order ?: currentRules).toMutableList()
                val i = l.indexOfFirst { it.id == from }
                val j = l.indexOfFirst { it.id == to }
                if (i >= 0 && j >= 0) {
                    l.add(j, l.removeAt(i))
                    order = l
                }
            },
            onDrop = {
                order?.let { newOrder ->
                    val ids = newOrder.map { it.id }
                    val stored = store.rules
                    if (stored.map { it.id } != ids) {
                        store.rules = ids.mapNotNull { id -> stored.firstOrNull { it.id == id } } + stored.filter { it.id !in ids }
                        Arming.armAll(context)
                    }
                }
            },
        )
    }
    // Same result as dragging, for TalkBack users (custom actions "Move up" / "Move down").
    fun moveRule(id: String, by: Int) {
        val l = store.rules.toMutableList()
        val i = l.indexOfFirst { it.id == id }
        val j = i + by
        if (i < 0 || j !in l.indices) return
        l.add(j, l.removeAt(i))
        store.rules = l
        Arming.armAll(context)
    }
    // Drop the local order once the saved one has arrived (avoids a flicker back to the old order).
    LaunchedEffect(rules) { if (reorder.dragging == null) order = null }

    val fineLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        Arming.armAll(context)
        onRefresh()
    }
    val btLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        Arming.armAll(context)
        onRefresh()
    }
    // "Allow all the time" can only be chosen in the system settings. After a refusal that Android
    // will not ask about again (no rationale any more), the request returns at once without showing
    // anything: then the app settings are opened instead. Asked by Android itself, not guessed from timing.
    val activity = LocalActivity.current
    val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val canAskAgain = activity?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == true
        if (!granted && !canAskAgain) {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        }
        Arming.armAll(context)
        onRefresh()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name), fontWeight = FontWeight.SemiBold) },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                // Same limit as the import (SPEC 8.2).
                onClick = { if (rules.size >= Limits.MAX_RULES) tooMany = true else onEdit(null) },
                modifier = Modifier.sharedContainer(ruleKey(null), RoundedCornerShape(16.dp)),
                icon = { Icon(painterResource(R.drawable.ic_add), null) },
                text = { Text(stringResource(R.string.add_place)) },
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "status") {
                StatusCard(
                    automation = automation,
                    ringer = ringer,
                    activeRule = activeRule,
                    overridden = overridden,
                    skipped = skipped,
                    afterwards = afterwards(context, rules, activeId, activeIds, outside),
                    last = last,
                    // The ringer receiver of MainActivity refreshes the screen after the change.
                    onRestore = { activeRule?.let { Device.setRinger(context, it.modeAtPlace) } },
                    onToggle = { on ->
                        store.automationEnabled = on
                        if (on) Arming.armAll(context) else {
                            Arming.disarmAll(context)
                            Processor.reset(context)
                        }
                    },
                )
            }
            if (automation && (history.isNotEmpty() || quiet.isNotEmpty())) item(key = "history") {
                Box(Modifier.animateItem()) { HistoryCard(history, quiet, historyOpen) { historyOpen = !historyOpen } }
            }
            if (btMissing) item(key = "warn_bt") {
                WarningCard(Modifier.animateItem(), stringResource(R.string.warn_bluetooth_title), stringResource(R.string.warn_bluetooth), stringResource(R.string.action_allow)) {
                    btLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                }
            }
            // Location only matters for rules with Wi-Fi or a place (like Bluetooth, SPEC 5).
            val needsLocation = rules.any { it.enabled && (it.usesWifi || it.fence != null) }
            if (needsLocation && !fine) item(key = "warn_fine") {
                WarningCard(Modifier.animateItem(), stringResource(R.string.warn_location_permission_title), stringResource(R.string.warn_location_permission), stringResource(R.string.action_allow)) {
                    fineLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            } else if (needsLocation && !background) item(key = "warn_bg") {
                WarningCard(Modifier.animateItem(), stringResource(R.string.warn_background_title), stringResource(R.string.warn_background), stringResource(R.string.action_open_settings)) {
                    backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }
            }
            if (needsLocation && !locationOn) item(key = "warn_off") {
                WarningCard(Modifier.animateItem(), stringResource(R.string.warn_location_off_title), stringResource(R.string.warn_location_off), stringResource(R.string.action_turn_on)) {
                    context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                }
            } else if (needsLocation && fine && background && fenceUnavailable) item(key = "warn_fence") {
                WarningCard(Modifier.animateItem(), stringResource(R.string.warn_fence_unavailable_title), stringResource(R.string.warn_fence_unavailable), stringResource(R.string.action_retry)) {
                    Arming.armAll(context)
                    onRefresh()
                }
            }
            if (restricted && rules.any { it.enabled }) item(key = "warn_restricted") {
                WarningCard(Modifier.animateItem(), stringResource(R.string.warn_restricted_title), stringResource(R.string.warn_restricted), stringResource(R.string.action_open_settings)) {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                    )
                }
            }
            // App not opened for months: Android would pause it and take its permissions (SPEC 3.5).
            if (hibernatable && rules.any { it.enabled }) item(key = "warn_hibernation") {
                WarningCard(Modifier.animateItem(), stringResource(R.string.warn_hibernation_title), stringResource(R.string.warn_hibernation), stringResource(R.string.action_open_settings)) {
                    context.startActivity(
                        Intent(Intent.ACTION_AUTO_REVOKE_PERMISSIONS, Uri.fromParts("package", context.packageName, null)),
                    )
                }
            }
            if (rules.isEmpty()) item(key = "empty") {
                Box(Modifier.animateItem()) { EmptyState() }
            } else item(key = "header") {
                Row(Modifier.animateItem().padding(start = 4.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.places_header),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (rules.size > 1) Text(
                        stringResource(R.string.order_hint),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(shown, key = { it.id }) { rule ->
                val lifted = reorder.dragging == rule.id
                PlaceCard(
                    modifier = if (lifted) {
                        Modifier.zIndex(1f).graphicsLayer {
                            translationY = reorder.offset
                            scaleX = 1.02f
                            scaleY = 1.02f
                            shadowElevation = 8.dp.toPx()
                            shape = RoundedCornerShape(20.dp)
                        }
                    } else Modifier.animateItem(),
                    handle = if (shown.size > 1) Modifier.reorderHandle(reorder, rule.id) else null,
                    onMove = if (shown.size > 1) { by -> moveRule(rule.id, by) } else null,
                    rule = rule,
                    winner = rule.id == activeId,
                    overridden = rule.id == activeId && overridden,
                    present = rule.enabled && rule.id in activeIds,
                    onClick = { onEdit(rule.id) },
                    onToggle = { on ->
                        store.rules = store.rules.map { if (it.id == rule.id) it.copy(enabled = on) else it }
                        Arming.armAll(context)
                    },
                )
            }
            if (rules.isNotEmpty()) item(key = "outside") {
                OutsideCard(outside, alignWithHandle = rules.size > 1, Modifier.animateItem()) { outsideSheet = true }
            }
        }
    }
    if (tooMany) {
        AlertDialog(
            onDismissRequest = { tooMany = false },
            confirmButton = { TextButton(onClick = { tooMany = false }) { Text(stringResource(R.string.close)) } },
            text = { Text(pluralStringResource(R.plurals.error_too_many_rules, Limits.MAX_RULES, Limits.MAX_RULES)) },
        )
    }
    if (outsideSheet) {
        ModalBottomSheet(
            onDismissRequest = { outsideSheet = false },
            sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        ) {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 56.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.outside_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.outside_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutsideOptions(outside) { a ->
                    store.outside = a
                    outsideSheet = false
                }
            }
        }
    }
}

/**
 * What happens when the active rule ends: the next active rule below it (first match), otherwise
 * the setting "outside all rules".
 */
private fun afterwards(context: android.content.Context, rules: List<Rule>, activeId: String?, activeIds: Set<String>, outside: OutsideAction): String {
    val below = rules.dropWhile { it.id != activeId }.drop(1).firstOrNull { it.enabled && it.id in activeIds }
    return if (below != null) context.getString(R.string.status_afterwards_rule, below.name, Texts.mode(context, below.modeAtPlace))
    else Texts.outside(context, outside)
}

/** Last, fixed entry of the rule chain (like the default policy of a firewall): applies when no rule does. */
@Composable
private fun OutsideCard(outside: OutsideAction, alignWithHandle: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    val line = MaterialTheme.colorScheme.outline
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().drawBehind {
            drawRoundRect(
                color = line,
                cornerRadius = CornerRadius(20.dp.toPx()),
                style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12.dp.toPx(), 6.dp.toPx()))),
            )
        },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Row(Modifier.padding(start = if (alignWithHandle) 36.dp else 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconCircle(outsideIcon(outside), MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, size = 48.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.outside_title), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    Texts.outside(context, outside),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Large card in the color of the current ringer mode: what is on now, why, and what happens next. */
@Composable
private fun StatusCard(
    automation: Boolean,
    ringer: RingerSituation,
    activeRule: Rule?,
    overridden: Boolean,
    skipped: Boolean,
    afterwards: String,
    last: LastEvent?,
    onRestore: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val shownMode = if (ringer.doNotDisturb) null else ringer.mode
    val colors = animateModeColors(modeColors(if (automation) shownMode else null))
    val modeText = when {
        ringer.doNotDisturb -> stringResource(R.string.ringer_dnd)
        ringer.mode == null -> stringResource(R.string.ringer_silent)
        else -> Texts.mode(context, ringer.mode)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = colors.container, contentColor = colors.onContainer),
    ) {
        Column(Modifier.animateContentSize(motionSpec()).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Crossfade(modeIcon(shownMode), label = "modeIcon") { icon -> IconCircle(icon, colors.strong, colors.onStrong, size = 56.dp) }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.status_now),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.alpha(0.8f),
                    )
                    AnimatedContent(modeText, transitionSpec = { fadeIn(motionSpec()) togetherWith fadeOut(motionSpec()) }, label = "modeText") { t ->
                        Text(t, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            // The last event explains why the active place applies; then it is shown as "since …".
            val sinceEvent = last?.takeIf { e ->
                val o = e.outcome
                activeRule != null &&
                    ((o is Outcome.Entered && o.ruleName == activeRule.name) || (o is Outcome.Fallback && o.ruleName == activeRule.name))
            }
            when {
                !automation -> StatusLine(R.drawable.ic_do_not_disturb, stringResource(R.string.status_off))
                activeRule != null -> {
                    val since = sinceEvent?.let { shortTime(context, it.timeMillis) }
                    StatusLine(
                        placeIcon(activeRule.icon),
                        if (since != null) stringResource(R.string.status_place_since, activeRule.name, since)
                        else activeRule.name,
                    )
                    if (overridden) OverrideBox(ringer, activeRule, skipped, colors, onRestore)
                    else StatusLine(R.drawable.ic_exit, stringResource(R.string.status_afterwards, afterwards))
                }
                else -> StatusLine(R.drawable.ic_place, stringResource(R.string.status_none))
            }
            HorizontalDivider(
                Modifier.padding(vertical = 12.dp),
                color = colors.onContainer.copy(alpha = 0.15f),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.automation), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(if (automation) R.string.automation_on_desc else R.string.automation_off_desc),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.alpha(0.8f),
                    )
                }
                Switch(
                    checked = automation,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = colors.strong,
                        checkedThumbColor = colors.onStrong,
                    ),
                )
            }
        }
    }
}

/** Time only for today, otherwise date and time (e.g. "3 Dec, 21:48"). */
internal fun shortTime(context: android.content.Context, millis: Long): String {
    val flags = if (DateUtils.isToday(millis)) DateUtils.FORMAT_SHOW_TIME
    else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR
    return DateUtils.formatDateTime(context, millis, flags)
}

/**
 * The ringer differs from the mode of [rule]: changed by hand, or ([skipped]) RingSpot did not switch
 * because Do Not Disturb was on. Silent and Do Not Disturb have no button:
 * Android lets only apps with Do Not Disturb access leave them (SecurityException), RingSpot has none.
 */
@Composable
private fun OverrideBox(ringer: RingerSituation, rule: Rule, skipped: Boolean, colors: ModeColors, onRestore: () -> Unit) {
    val context = LocalContext.current
    val target = Texts.mode(context, rule.modeAtPlace)
    val canRestore = !ringer.doNotDisturb && ringer.mode != null
    Column(
        Modifier.padding(top = 8.dp).fillMaxWidth()
            .background(colors.onContainer.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = if (canRestore) 6.dp else 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_pan_tool), null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(
                    when {
                        ringer.doNotDisturb -> R.string.override_dnd_title
                        skipped -> R.string.override_skipped_title
                        else -> R.string.override_title
                    },
                ),
                style = MaterialTheme.typography.titleSmall,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(if (skipped && !ringer.doNotDisturb) R.string.override_skipped_text else R.string.override_text, rule.name, target),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.alpha(0.85f),
        )
        if (canRestore) TextButton(
            onClick = onRestore,
            colors = ButtonDefaults.textButtonColors(contentColor = colors.onContainer),
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
        ) {
            Text(stringResource(R.string.override_restore, target), fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun StatusLine(icon: Int, text: String, small: Boolean = false) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, modifier = Modifier.size(if (small) 16.dp else 20.dp).alpha(0.85f))
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyLarge,
            modifier = if (small) Modifier.alpha(0.8f) else Modifier,
        )
    }
}

@Composable
private fun WarningCard(modifier: Modifier, title: String, text: String, action: String, onAction: () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        // Short problem as title, its effect below; button below the text, so the text keeps the
        // full width. Balanced line breaks without hyphenation, so no single word hangs on a line.
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 4.dp)) {
            Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.Top) {
                Icon(painterResource(R.drawable.ic_warning), null, Modifier.padding(top = 1.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall.copy(lineBreak = LineBreak.Heading, hyphens = Hyphens.None),
                    )
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Paragraph, hyphens = Hyphens.None),
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            TextButton(onClick = onAction, modifier = Modifier.align(Alignment.End)) { Text(action) }
        }
    }
}

@Composable
private fun EmptyState() {
    Column(
        Modifier.fillMaxWidth().padding(top = 32.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconCircle(
            R.drawable.ic_place, MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer, size = 72.dp,
        )
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.empty_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/**
 * One place: symbol in the color of its mode, name, how it is detected and what it does.
 * [winner] = its mode applies now (outlined), [present] = the phone is there.
 */
@Composable
private fun PlaceCard(
    rule: Rule, winner: Boolean, overridden: Boolean, present: Boolean, onClick: () -> Unit, onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    handle: Modifier? = null,
    onMove: ((Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val upLabel = stringResource(R.string.move_up)
    val downLabel = stringResource(R.string.move_down)
    val colors = animateModeColors(modeColors(if (rule.enabled) rule.modeAtPlace else null))
    val border by animateColorAsState(if (winner && !overridden) colors.strong else Color.Transparent, motionSpec(), label = "border")
    val dashed by animateColorAsState(if (overridden) colors.strong else Color.Transparent, motionSpec(), label = "dashed")
    val fade by animateFloatAsState(if (rule.enabled) 1f else 0.55f, motionSpec(), label = "enabled")
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().sharedContainer(ruleKey(rule.id), RoundedCornerShape(20.dp))
            // Overridden by hand: dashed instead of solid outline.
            .drawWithContent {
                drawContent()
                if (dashed.alpha > 0f) drawRoundRect(
                    color = dashed,
                    topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                    size = Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()),
                    cornerRadius = CornerRadius(19.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 6.dp.toPx()))),
                )
            }
            .semantics {
                if (onMove != null) customActions = listOf(
                    CustomAccessibilityAction(upLabel) { onMove(-1); true },
                    CustomAccessibilityAction(downLabel) { onMove(1); true },
                )
            },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(2.dp, border),
    ) {
        Row(
            Modifier.padding(start = if (handle != null) 0.dp else 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp).alpha(fade),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (handle != null) Box(handle.size(width = 36.dp, height = 48.dp), contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_drag_indicator), stringResource(R.string.reorder),
                    Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconCircle(placeIcon(rule.icon), colors.container, colors.onContainer, size = 48.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        rule.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (present) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(
                                when {
                                    overridden -> R.string.badge_overridden
                                    winner -> R.string.badge_active
                                    else -> R.string.badge_here
                                },
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                overridden -> colors.onContainer
                                winner -> colors.onStrong
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .background(
                                    when {
                                        overridden -> colors.container
                                        winner -> colors.strong
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    RoundedCornerShape(50),
                                )
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val muted = MaterialTheme.colorScheme.onSurfaceVariant
                    val kinds = listOfNotNull(
                        (R.drawable.ic_wifi to R.string.detect_wifi).takeIf { rule.usesWifi },
                        (R.drawable.ic_my_location to R.string.detect_fence).takeIf { rule.fence != null },
                        (R.drawable.ic_bluetooth to R.string.detect_bluetooth).takeIf { rule.bluetooth.isNotEmpty() },
                        (R.drawable.ic_schedule to R.string.detect_schedule).takeIf { rule.schedule != null },
                    )
                    kinds.forEachIndexed { i, (icon, label) ->
                        // "+" marks a rule where all detections must apply.
                        if (i > 0 && rule.matchAll) Text("+", style = MaterialTheme.typography.labelMedium, color = muted, modifier = Modifier.padding(horizontal = 2.dp))
                        else if (i > 0) Spacer(Modifier.width(4.dp))
                        Icon(painterResource(icon), stringResource(label), Modifier.size(16.dp), muted)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        Texts.mode(context, rule.modeAtPlace),
                        style = MaterialTheme.typography.bodyMedium,
                        color = muted,
                        maxLines = 1,
                    )
                }
                rule.schedule?.let { s ->
                    Text(
                        Texts.schedule(context, s),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Switch(checked = rule.enabled, onCheckedChange = onToggle, modifier = Modifier.semantics { contentDescription = rule.name })
        }
    }
}
