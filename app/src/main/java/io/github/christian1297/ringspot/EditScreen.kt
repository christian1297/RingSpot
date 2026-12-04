package io.github.christian1297.ringspot

import android.Manifest
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.Priority
import androidx.compose.runtime.DisposableEffect
import com.google.android.gms.tasks.CancellationTokenSource
import java.time.DayOfWeek
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

/** Which bottom sheet / dialog of the editor is open. */
private enum class Sheet { NONE, ADD, WIFI_INPUT, FENCE, ICON, BLUETOOTH, SCHEDULE }

/**
 * Rule editor written as a sentence: "When" (detection) → "Then" (mode) → "Afterwards".
 * Detection methods are added through a bottom sheet instead of showing all fields at once.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(ruleId: String?, onDone: () -> Unit) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    val original = remember(ruleId) { store.rules.firstOrNull { it.id == ruleId } }
    // One id per editor visit: a second tap on "Save" (the page still takes taps while it fades
    // out) updates the same rule instead of adding a copy.
    val newId = rememberSaveable { UUID.randomUUID().toString() }

    // Saveable, so unsaved changes survive rotation and the app being sent to the background.
    var name by rememberSaveable { mutableStateOf(original?.name ?: "") }
    var icon by rememberSaveable { mutableStateOf(original?.icon ?: PlaceIcon.PLACE) }
    val ssids = rememberSaveable(saver = StringListSaver) { mutableStateListOf<String>().apply { addAll(original?.ssids.orEmpty()) } }
    var fence by rememberSaveable(stateSaver = FenceSaver) { mutableStateOf(original?.fence) }
    val devices = rememberSaveable(saver = DeviceListSaver) { mutableStateListOf<BtDevice>().apply { addAll(original?.bluetooth.orEmpty()) } }
    var schedule by rememberSaveable(stateSaver = ScheduleSaver) { mutableStateOf(original?.schedule) }
    var mode by rememberSaveable { mutableStateOf(original?.modeAtPlace ?: RingMode.VIBRATE) }
    var matchAll by rememberSaveable { mutableStateOf(original?.matchAll ?: false) }
    var message by remember { mutableStateOf<String?>(null) }
    var locating by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf(Sheet.NONE) }
    // Text of the name error (empty, taken), or null.
    var nameError by remember { mutableStateOf<Int?>(null) }

    val iconNames = stringArrayResource(R.array.icon_names)
    val msgWifi = stringResource(R.string.wifi_not_readable)
    val msgLocation = stringResource(R.string.fence_location_failed)
    val msgPlace = stringResource(R.string.error_place)
    val msgTooMany = pluralStringResource(R.plurals.error_too_many_rules, Limits.MAX_RULES, Limits.MAX_RULES)

    val msgBluetooth = stringResource(R.string.bt_permission)
    val btLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            sheet = Sheet.BLUETOOTH
            Arming.armAll(context)
        } else {
            sheet = Sheet.NONE
            message = msgBluetooth
        }
    }

    // Reading the Wi-Fi name and the current location need precise location. Asked here, when the
    // user picks such an option; the warning cards only appear once a rule uses Wi-Fi or a place.
    val msgLocationPermission = stringResource(R.string.location_permission_needed)
    var afterLocation by remember { mutableStateOf<(() -> Unit)?>(null) }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val action = afterLocation
        afterLocation = null
        if (Device.hasFineLocation(context)) {
            Arming.armAll(context)
            action?.invoke()
        } else {
            message = msgLocationPermission
        }
    }

    fun withLocation(action: () -> Unit) {
        if (Device.hasFineLocation(context)) action()
        else {
            afterLocation = action
            locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    // The running location query: it ends after LOCATE_TIMEOUT_MS at the latest and is cancelled when
    // the editor closes, so it never keeps the GPS busy in the background.
    var locateCancel by remember { mutableStateOf<CancellationTokenSource?>(null) }
    DisposableEffect(Unit) { onDispose { locateCancel?.cancel() } }

    fun locate(onFound: (Double, Double) -> Unit) {
        locating = true
        val cancel = CancellationTokenSource()
        locateCancel = cancel
        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setDurationMillis(LOCATE_TIMEOUT_MS)
            .build()
        try {
            LocationServices.getFusedLocationProviderClient(context)
                .getCurrentLocation(request, cancel.token)
                .addOnCompleteListener { task ->
                    // Editor closed in the meantime: nothing left to show.
                    if (cancel.token.isCancellationRequested) return@addOnCompleteListener
                    locateCancel = null
                    locating = false
                    // task.result throws when the task failed (no fix, Play services missing).
                    val loc = if (task.isSuccessful) task.result else null
                    if (loc == null) message = msgLocation else onFound(loc.latitude, loc.longitude)
                }
        } catch (_: SecurityException) {
            locating = false
            message = msgLocation
        }
    }

    fun save() {
        when {
            name.isBlank() -> nameError = R.string.error_name
            // Unique names (see ruleNameKey): status and history name rules only by their name.
            store.rules.any { it.id != (original?.id ?: newId) && ruleNameKey(it.name) == ruleNameKey(name) } -> nameError = R.string.error_name_taken
            ssids.isEmpty() && fence == null && devices.isEmpty() && schedule == null -> message = msgPlace
            // Same limit as the import; the list also checks it before a new rule is opened.
            original == null && store.rules.let { r -> r.none { it.id == newId } && r.size >= Limits.MAX_RULES } -> message = msgTooMany
            else -> {
                val rule = Rule(
                    id = original?.id ?: newId,
                    name = name.trim(),
                    enabled = original?.enabled ?: true,
                    ssids = ssids.toList(),
                    fence = fence,
                    modeAtPlace = mode,
                    icon = icon,
                    bluetooth = devices.toList(),
                    schedule = schedule,
                    matchAll = matchAll && listOf(ssids.isNotEmpty(), fence != null, devices.isNotEmpty(), schedule != null).count { it } >= 2,
                )
                val rules = store.rules
                store.rules = if (original == null && rules.none { it.id == rule.id }) rules + rule else rules.map { if (it.id == rule.id) rule else it }
                Arming.armAll(context)
                onDone()
            }
        }
    }

    Scaffold(
        modifier = Modifier.sharedContainer(ruleKey(ruleId), RoundedCornerShape(20.dp), page = true),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (original == null) R.string.new_place else R.string.edit_place)) },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back)) }
                },
                actions = {
                    if (original != null) {
                        IconButton(onClick = { menu = true }) {
                            Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.more))
                        }
                        // Kept away from the screen edge and rounded like the other surfaces.
                        DropdownMenu(
                            expanded = menu,
                            onDismissRequest = { menu = false },
                            offset = DpOffset((-12).dp, 4.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.delete)) },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null) },
                                onClick = { menu = false; confirmDelete = true },
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            Button(
                onClick = { save() },
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp).height(52.dp),
            ) {
                Icon(painterResource(R.drawable.ic_check), null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.save))
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Head: symbol + name
            Row(verticalAlignment = Alignment.CenterVertically) {
                val c = modeColors(mode)
                IconCircle(
                    placeIcon(icon), c.container, c.onContainer, size = 64.dp,
                    modifier = Modifier.clip(CircleShape)
                        .clickable(onClickLabel = stringResource(R.string.choose_icon), role = Role.Button) { sheet = Sheet.ICON }
                        .semantics { contentDescription = iconNames[icon.ordinal] },
                )
                Spacer(Modifier.width(16.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(Limits.MAX_NAME); nameError = null },
                    singleLine = true,
                    isError = nameError != null,
                    supportingText = nameError?.let { res -> { Text(stringResource(res)) } },
                    label = { Text(stringResource(R.string.name)) },
                    placeholder = { Text(stringResource(R.string.name_placeholder)) },
                    modifier = Modifier.weight(1f),
                )
            }

            // When I'm here
            StepCard(R.drawable.ic_place, stringResource(R.string.step_when)) {
                // Several Wi-Fi names or devices count as one detection; the choice links the kinds.
                val kinds = listOf(ssids.isNotEmpty(), fence != null, devices.isNotEmpty(), schedule != null).count { it }
                val joinWord = stringResource(if (matchAll) R.string.join_and else R.string.join_or)
                if (kinds >= 2) MatchChoice(matchAll) { matchAll = it }
                ssids.forEach { ssid ->
                    DetectionRow(R.drawable.ic_wifi, ssid, stringResource(R.string.detect_wifi), onClick = null) {
                        ssids.remove(ssid)
                    }
                }
                fence?.let { f ->
                    if (kinds >= 2 && ssids.isNotEmpty()) Joiner(joinWord)
                    DetectionRow(
                        R.drawable.ic_my_location,
                        stringResource(R.string.fence_row, f.radiusMeters.roundToInt()),
                        formatCoordinates(f.latitude, f.longitude),
                        onClick = { sheet = Sheet.FENCE },
                    ) { fence = null }
                }
                if (kinds >= 2 && devices.isNotEmpty() && (ssids.isNotEmpty() || fence != null)) Joiner(joinWord)
                devices.forEach { d ->
                    DetectionRow(R.drawable.ic_bluetooth, d.name, stringResource(R.string.bt_row_sub), onClick = null) {
                        devices.remove(d)
                    }
                }
                schedule?.let { s ->
                    if (kinds >= 2) Joiner(joinWord)
                    DetectionRow(
                        R.drawable.ic_schedule,
                        Texts.days(context, s.days),
                        Texts.scheduleTimes(context, s),
                        onClick = { sheet = Sheet.SCHEDULE },
                    ) { schedule = null }
                }
                if (ssids.isEmpty() && fence == null && devices.isEmpty() && schedule == null) {
                    Text(
                        stringResource(R.string.detect_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
                TextButton(onClick = { sheet = Sheet.ADD }) {
                    Icon(painterResource(R.drawable.ic_add), null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.detect_add))
                }
                // A place as backup for the Wi-Fi only makes sense when one detection is enough.
                if (ssids.isNotEmpty() && fence == null && !(kinds >= 2 && matchAll)) Hint(stringResource(R.string.hint_add_fence))
            }

            // Then
            StepCard(R.drawable.ic_notifications, stringResource(R.string.step_then)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(RingMode.LOUD, RingMode.VIBRATE).forEachIndexed { i, m ->
                        val c = modeColors(m)
                        SegmentedButton(
                            selected = mode == m,
                            onClick = { mode = m },
                            shape = SegmentedButtonDefaults.itemShape(i, 2),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = c.container,
                                activeContentColor = c.onContainer,
                            ),
                            icon = { Icon(painterResource(modeIcon(m)), null, Modifier.size(18.dp)) },
                        ) { Text(Texts.mode(context, m)) }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }

    // ---- Sheets and dialogs ----
    val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    when (sheet) {
        Sheet.NONE -> Unit
        Sheet.ADD -> ModalBottomSheet(onDismissRequest = { sheet = Sheet.NONE }, sheetState = sheetState) {
            SheetTitle(stringResource(R.string.detect_add_title))
            SheetOption(R.drawable.ic_wifi, stringResource(R.string.add_current_wifi), stringResource(R.string.add_current_wifi_desc)) {
                sheet = Sheet.NONE
                withLocation {
                    val current = Device.currentSsid(context)
                    if (current == null) message = msgWifi else if (ssids.none { Engine.sameSsid(it, current) }) ssids.add(current)
                }
            }
            SheetOption(
                R.drawable.ic_my_location,
                stringResource(if (locating) R.string.fence_locating else R.string.add_current_location),
                stringResource(R.string.add_current_location_desc),
            ) {
                if (!locating) withLocation {
                    locate { lat, lon ->
                        fence = Fence(lat, lon, fence?.radiusMeters ?: DEFAULT_RADIUS)
                        sheet = Sheet.FENCE
                    }
                }
            }
            SheetOption(R.drawable.ic_bluetooth, stringResource(R.string.add_bluetooth), stringResource(R.string.add_bluetooth_desc)) {
                if (Bluetooth.hasPermission(context)) sheet = Sheet.BLUETOOTH
                else btLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            }
            SheetOption(R.drawable.ic_schedule, stringResource(R.string.add_schedule), stringResource(R.string.add_schedule_desc)) {
                sheet = Sheet.SCHEDULE
            }
            SheetOption(R.drawable.ic_keyboard, stringResource(R.string.add_wifi_manual), stringResource(R.string.add_wifi_manual_desc)) {
                sheet = Sheet.WIFI_INPUT
            }
            SheetOption(R.drawable.ic_place, stringResource(R.string.add_coordinates), stringResource(R.string.add_coordinates_desc)) {
                sheet = Sheet.FENCE
            }
            Spacer(Modifier.height(24.dp))
        }
        Sheet.WIFI_INPUT -> {
            var text by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { sheet = Sheet.NONE },
                title = { Text(stringResource(R.string.add_wifi_manual)) },
                text = {
                    Column {
                        OutlinedTextField(
                            value = text, onValueChange = { text = it.take(Limits.MAX_SSID) }, singleLine = true,
                            label = { Text(stringResource(R.string.wifi_name)) }, modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        Hint(stringResource(R.string.wifi_hint))
                    }
                },
                confirmButton = {
                    TextButton(enabled = Engine.normalizeSsid(text).isNotEmpty(), onClick = {
                        val s = Engine.normalizeSsid(text)
                        if (ssids.none { Engine.sameSsid(it, s) }) ssids.add(s)
                        sheet = Sheet.NONE
                    }) { Text(stringResource(R.string.add)) }
                },
                dismissButton = { TextButton(onClick = { sheet = Sheet.NONE }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        Sheet.FENCE -> ModalBottomSheet(onDismissRequest = { sheet = Sheet.NONE }, sheetState = sheetState) {
            FenceSheet(
                initial = fence,
                locating = locating,
                onLocate = { set -> withLocation { locate { lat, lon -> set(formatCoordinates(lat, lon)) } } },
                onDone = { f ->
                    fence = f
                    sheet = Sheet.NONE
                },
            )
        }
        Sheet.BLUETOOTH -> ModalBottomSheet(onDismissRequest = { sheet = Sheet.NONE }, sheetState = sheetState) {
            SheetTitle(stringResource(R.string.bt_choose))
            val bonded = remember { Bluetooth.bondedDevices(context) }
            var query by remember { mutableStateOf("") }
            if (bonded.isEmpty()) {
                Text(
                    stringResource(R.string.bt_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
            } else {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.bt_search)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                    trailingIcon = if (query.isEmpty()) null else ({
                        IconButton(onClick = { query = "" }) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.clear)) }
                    }),
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
                )
            }
            val q = query.trim()
            val shown = if (q.isEmpty()) bonded
            else bonded.filter { it.name.contains(q, ignoreCase = true) || it.address.contains(q, ignoreCase = true) }
            if (bonded.isNotEmpty() && shown.isEmpty()) {
                Text(
                    stringResource(R.string.bt_no_match),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
            }
            LazyColumn(Modifier.imePadding()) {
                items(shown, key = { it.address }) { d ->
                    val chosen = devices.any { it.address == d.address }
                    Box(Modifier.animateItem()) {
                        SheetOption(if (chosen) R.drawable.ic_check else R.drawable.ic_bluetooth, d.name, d.address) {
                            if (!chosen) devices.add(d)
                            sheet = Sheet.NONE
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
        Sheet.SCHEDULE -> ModalBottomSheet(onDismissRequest = { sheet = Sheet.NONE }, sheetState = sheetState) {
            ScheduleSheet(initial = schedule) { s ->
                schedule = s
                sheet = Sheet.NONE
            }
        }
        Sheet.ICON -> AlertDialog(
            onDismissRequest = { sheet = Sheet.NONE },
            title = { Text(stringResource(R.string.choose_icon)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PlaceIcon.entries.chunked(5).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { p ->
                                val c = modeColors(if (p == icon) mode else null)
                                IconCircle(
                                    placeIcon(p),
                                    if (p == icon) c.strong else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    if (p == icon) c.onStrong else MaterialTheme.colorScheme.onSurfaceVariant,
                                    size = 44.dp,
                                    modifier = Modifier.clip(CircleShape)
                                        .selectable(selected = p == icon, role = Role.RadioButton) { icon = p; sheet = Sheet.NONE }
                                        .semantics { contentDescription = iconNames[p.ordinal] },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { sheet = Sheet.NONE }) { Text(stringResource(R.string.close)) } },
        )
    }

    message?.let { text ->
        AlertDialog(
            onDismissRequest = { message = null },
            confirmButton = { TextButton(onClick = { message = null }) { Text(stringResource(R.string.close)) } },
            text = { Text(text) },
        )
    }
    if (confirmDelete && original != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(stringResource(R.string.delete_confirm, original.name)) },
            confirmButton = {
                TextButton(onClick = {
                    store.rules = store.rules.filterNot { it.id == original.id }
                    Arming.armAll(context)
                    onDone()
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private const val DEFAULT_RADIUS = 150f

/** Longest wait for the current location in the editor; then "Location not available". */
private const val LOCATE_TIMEOUT_MS = 30_000L

/** Geofence details: coordinates (take current or type), radius. */
@Composable
private fun FenceSheet(
    initial: Fence?,
    locating: Boolean,
    onLocate: (set: (String) -> Unit) -> Unit,
    onDone: (Fence) -> Unit,
) {
    var coordinates by rememberSaveable { mutableStateOf(initial?.let { formatCoordinates(it.latitude, it.longitude) } ?: "") }
    var radius by rememberSaveable { mutableFloatStateOf(initial?.radiusMeters ?: DEFAULT_RADIUS) }
    val parsed = parseCoordinates(coordinates)
    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp).imePadding()) {
        Text(stringResource(R.string.section_fence), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Hint(stringResource(R.string.fence_hint))
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = coordinates, onValueChange = { coordinates = it }, singleLine = true,
            isError = coordinates.isNotBlank() && parsed == null,
            supportingText = if (coordinates.isNotBlank() && parsed == null) ({ Text(stringResource(R.string.error_coordinates)) }) else null,
            label = { Text(stringResource(R.string.fence_coordinates)) }, modifier = Modifier.fillMaxWidth(),
        )
        TextButton(enabled = !locating, onClick = { onLocate { coordinates = it } }) {
            Icon(painterResource(R.drawable.ic_my_location), null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(if (locating) R.string.fence_locating else R.string.fence_take_current))
        }
        Spacer(Modifier.height(8.dp))
        RadiusSlider(radius) { radius = it }
        Spacer(Modifier.height(4.dp))
        Hint(stringResource(R.string.fence_radius_hint))
        Spacer(Modifier.height(16.dp))
        Button(
            enabled = parsed != null,
            onClick = { parsed?.let { onDone(Fence(it.first, it.second, radius)) } },
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) { Text(stringResource(R.string.apply)) }
    }
}

/** Time window: weekdays + from/until. Times are shown with "approx." (SPEC 2.5). */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ScheduleSheet(initial: Schedule?, onDone: (Schedule) -> Unit) {
    val context = LocalContext.current
    var days by rememberSaveable(stateSaver = DaysSaver) { mutableStateOf(initial?.days ?: DayOfWeek.entries.take(5).toSet()) }
    var start by rememberSaveable { mutableIntStateOf(initial?.startMinute ?: (22 * 60)) }
    var end by rememberSaveable { mutableIntStateOf(initial?.endMinute ?: (6 * 60 + 30)) }
    var picking by rememberSaveable { mutableStateOf<Int?>(null) } // 0 = start, 1 = end
    val valid = days.isNotEmpty() && start != end

    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
        Text(stringResource(R.string.add_schedule), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DayOfWeek.entries.forEach { d ->
                FilterChip(
                    selected = d in days,
                    onClick = { days = if (d in days) days - d else days + d },
                    label = { Text(Texts.dayShort(d)) },
                )
            }
        }
        if (days.isEmpty()) Text(stringResource(R.string.error_days), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TimeButton(stringResource(R.string.schedule_from), start, Modifier.weight(1f)) { picking = 0 }
            TimeButton(stringResource(R.string.schedule_to), end, Modifier.weight(1f)) { picking = 1 }
        }
        Spacer(Modifier.height(8.dp))
        when {
            start == end -> Text(stringResource(R.string.error_same_time), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            end < start -> Hint(stringResource(R.string.schedule_next_day))
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_schedule), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Hint(stringResource(R.string.schedule_hint))
        }
        Spacer(Modifier.height(16.dp))
        Button(
            enabled = valid,
            onClick = { onDone(Schedule(days, start, end)) },
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) { Text(stringResource(R.string.apply)) }
    }

    picking?.let { which ->
        val current = if (which == 0) start else end
        val state = rememberTimePickerState(current / 60, current % 60, DateFormat.is24HourFormat(context))
        AlertDialog(
            onDismissRequest = { picking = null },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    val m = state.hour * 60 + state.minute
                    if (which == 0) start = m else end = m
                    picking = null
                }) { Text(stringResource(R.string.apply)) }
            },
            dismissButton = { TextButton(onClick = { picking = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun TimeButton(label: String, minute: Int, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.height(64.dp), shape = RoundedCornerShape(16.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text("≈ " + Texts.time(minute), style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun StepCard(@DrawableRes icon: Int, title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.animateContentSize(motionSpec()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel(icon, title)
            content()
        }
    }
}

/** "And" (all must apply) or "Or" (one is enough), shown once a rule has two kinds of detection. */
@Composable
private fun MatchChoice(matchAll: Boolean, onChange: (Boolean) -> Unit) {
    Text(
        stringResource(R.string.match_label),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf(true, false).forEachIndexed { i, all ->
            SegmentedButton(
                selected = matchAll == all,
                onClick = { onChange(all) },
                shape = SegmentedButtonDefaults.itemShape(i, 2),
            ) { Text(stringResource(if (all) R.string.match_and else R.string.match_or), maxLines = 1) }
        }
    }
}

/** Small "and" / "or" between two kinds of detection. */
@Composable
private fun Joiner(word: String) {
    Text(
        word,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 12.dp),
    )
}

@Composable
private fun DetectionRow(@DrawableRes icon: Int, title: String, subtitle: String, onClick: (() -> Unit)?, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconCircle(icon, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (onClick != null) Icon(painterResource(R.drawable.ic_chevron_right), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton(onClick = onRemove) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.remove)) }
    }
}

@Composable
private fun SheetTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp))

@Composable
private fun SheetOption(@DrawableRes icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconCircle(icon, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, size = 40.dp)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

private fun formatCoordinates(lat: Double, lon: Double) = String.format(Locale.ROOT, "%.6f, %.6f", lat, lon)

/** Accepts "lat, lon" as copied from map apps (also with a semicolon or spaces). */
internal fun parseCoordinates(text: String): Pair<Double, Double>? {
    val parts = text.trim().split(Regex("[,;\\s]+")).filter { it.isNotEmpty() }
    if (parts.size != 2) return null
    val lat = parts[0].toDoubleOrNull() ?: return null
    val lon = parts[1].toDoubleOrNull() ?: return null
    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
    return lat to lon
}

// Savers for the editor state (Bundle friendly: only strings, numbers and lists of them).
// An empty list stands for "removed", so a deleted place or schedule does not come back.
private val StringListSaver = listSaver<SnapshotStateList<String>, String>(
    save = { it.toList() },
    restore = { mutableStateListOf<String>().apply { addAll(it) } },
)

private val DeviceListSaver = listSaver<SnapshotStateList<BtDevice>, String>(
    save = { list -> list.flatMap { listOf(it.address, it.name) } },
    restore = { flat -> mutableStateListOf<BtDevice>().apply { flat.chunked(2).forEach { add(BtDevice(it[0], it[1])) } } },
)

private val FenceSaver = Saver<Fence?, List<Double>>(
    save = { f -> f?.let { listOf(it.latitude, it.longitude, it.radiusMeters.toDouble()) }.orEmpty() },
    restore = { if (it.isEmpty()) null else Fence(it[0], it[1], it[2].toFloat()) },
)

private val ScheduleSaver = Saver<Schedule?, List<Int>>(
    save = { s -> s?.let { listOf(it.startMinute, it.endMinute) + it.days.map { d -> d.value } }.orEmpty() },
    restore = { if (it.isEmpty()) null else Schedule(it.drop(2).map { v -> DayOfWeek.of(v) }.toSet(), it[0], it[1]) },
)

/** Keeps the chosen weekdays of the schedule sheet across rotation and process death. */
private val DaysSaver = listSaver<Set<DayOfWeek>, Int>(save = { it.map { d -> d.value } }, restore = { it.map(DayOfWeek::of).toSet() })
