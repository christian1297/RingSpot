package io.github.christian1297.ringspot

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(tick: Int, onBack: () -> Unit, onHowItWorks: () -> Unit) {
    val context = LocalContext.current
    val exportName = stringResource(R.string.export_filename, java.time.LocalDate.now().toString())
    val resources = LocalResources.current
    val store = remember { Store(context) }
    val settings = remember(tick) { store.notify }
    val permitted = remember(tick) { Device.hasNotificationPermission(context) }
    var denied by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<RulesCsv.ImportResult?>(null) }
    val msgFailed = stringResource(R.string.import_failed)
    val msgNone = stringResource(R.string.import_none)

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val rules = store.rules
        info = runCatching {
            context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(RulesCsv.write(rules).toByteArray(Charsets.UTF_8)) }
            resources.getQuantityString(R.plurals.export_done, rules.size, rules.size)
        }.getOrElse { msgFailed }
    }
    val msgTooBig = stringResource(R.string.import_too_big)
    val scope = rememberCoroutineScope()
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            // Read and parse off the main thread, and never more than the limit (foreign files).
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)!!.use { input ->
                        val bytes = input.readNBytes(RulesCsv.MAX_FILE_BYTES + 1)
                        if (bytes.size > RulesCsv.MAX_FILE_BYTES) null
                        else RulesCsv.read(bytes.toString(Charsets.UTF_8))
                    }
                }
            }
            val read = result.getOrNull()
            when {
                result.isFailure -> info = msgFailed
                read == null -> info = msgTooBig
                read.rules.isEmpty() -> info = msgNone +
                    (if (read.skipped > 0) "\n" + resources.getQuantityString(R.plurals.import_skipped, read.skipped, read.skipped) else "")
                else -> pendingImport = read
            }
        }
    }
    var confirmReplace by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) {
            Notifier.ensureChannels(context)
            store.notify = store.notify.copy(enabled = true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.section_notifications), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary)
            val on = settings.enabled && permitted
            // Main switch on top, the three kinds below it inside the same card: they only count when it is on.
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(vertical = 12.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconCircle(R.drawable.ic_notifications,
                            if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                            if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            size = 40.dp)
                        Spacer(Modifier.width(16.dp))
                        Text(stringResource(R.string.notify_enabled), style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f))
                        Switch(checked = on, onCheckedChange = { want ->
                            if (!want) store.notify = settings.copy(enabled = false)
                            else if (permitted) store.notify = settings.copy(enabled = true)
                            else launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        })
                    }
                    if (denied) Text(stringResource(R.string.notify_denied), color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 72.dp, end = 16.dp, top = 4.dp))
                    HorizontalDivider(Modifier.padding(start = 72.dp, end = 16.dp, top = 12.dp, bottom = 8.dp))
                    val alpha by animateFloatAsState(if (on) 1f else 0.38f, motionSpec(), label = "sub")
                    Column(
                        Modifier.padding(start = 72.dp, end = 16.dp).graphicsLayer { this.alpha = alpha },
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(stringResource(R.string.notify_details), style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary)
                        SwitchRow(stringResource(R.string.notify_switched), stringResource(R.string.notify_switched_desc), settings.switched, on) {
                            store.notify = settings.copy(switched = it)
                        }
                        SwitchRow(stringResource(R.string.notify_not_switched), stringResource(R.string.notify_not_switched_desc), settings.notSwitched, on) {
                            store.notify = settings.copy(notSwitched = it)
                        }
                        SwitchRow(stringResource(R.string.notify_problems), stringResource(R.string.notify_problems_desc), settings.problems, on) {
                            store.notify = settings.copy(problems = it)
                        }
                    }
                }
            }

            HorizontalDivider()
            Text(stringResource(R.string.section_backup), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary)
            ActionRow(R.drawable.ic_upload, stringResource(R.string.export_rules), stringResource(R.string.export_desc)) {
                exportLauncher.launch(exportName)
            }
            ActionRow(R.drawable.ic_download, stringResource(R.string.import_rules), stringResource(R.string.import_desc)) {
                importLauncher.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream"))
            }

            HorizontalDivider()
            Text(stringResource(R.string.section_about), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.about_text), style = MaterialTheme.typography.bodyMedium)
            val version = remember {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
            }
            Text(stringResource(R.string.version, version), style = MaterialTheme.typography.bodySmall)
            ActionRow(R.drawable.ic_info, stringResource(R.string.how_title), stringResource(R.string.how_link_desc), onHowItWorks)
            TextButton(onClick = { showLicenses = true }) { Text(stringResource(R.string.licenses)) }
        }
    }

    pendingImport?.let { res ->
        fun apply(replace: Boolean) {
            val existing = if (replace) emptyList() else store.rules
            // Never more than the limit in total; what does not fit counts as skipped.
            // Names must be unique (see ruleNameKey): a name that is already used gets " (2)" etc.
            val added = RulesCsv.withUniqueNames(
                existing.map { it.name },
                res.rules.take((RulesCsv.MAX_RULES - existing.size).coerceAtLeast(0)),
            )
            val skipped = res.skipped + res.rules.size - added.size
            store.rules = existing + added
            Arming.armAll(context)
            pendingImport = null
            confirmReplace = false
            info = resources.getQuantityString(R.plurals.import_done, added.size, added.size) +
                (if (skipped > 0) "\n" + resources.getQuantityString(R.plurals.import_skipped, skipped, skipped) else "")
        }
        if (!confirmReplace) {
            AlertDialog(
                onDismissRequest = { pendingImport = null },
                title = { Text(stringResource(R.string.import_rules)) },
                text = { Text(pluralStringResource(R.plurals.import_question, res.rules.size, res.rules.size)) },
                confirmButton = { TextButton(onClick = { apply(replace = false) }) { Text(stringResource(R.string.import_add)) } },
                dismissButton = { TextButton(onClick = { confirmReplace = true }) { Text(stringResource(R.string.import_replace)) } },
            )
        } else {
            // Replacing deletes all current rules: ask once more.
            AlertDialog(
                onDismissRequest = { confirmReplace = false },
                title = { Text(stringResource(R.string.import_replace_title)) },
                text = { Text(stringResource(R.string.import_replace_text)) },
                confirmButton = {
                    TextButton(onClick = { apply(replace = true) }) {
                        Text(stringResource(R.string.import_replace), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }
    info?.let { text ->
        AlertDialog(
            onDismissRequest = { info = null },
            confirmButton = { TextButton(onClick = { info = null }) { Text(stringResource(R.string.close)) } },
            text = { Text(text) },
        )
    }

    if (showLicenses) {
        val text = remember {
            resources.openRawResource(R.raw.apache_2_0).bufferedReader().use { it.readText() }
        }
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            confirmButton = { TextButton(onClick = { showLicenses = false }) { Text(stringResource(R.string.close)) } },
            title = { Text(stringResource(R.string.licenses)) },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.licenses_intro), style = MaterialTheme.typography.bodySmall)
                    Text(text, style = MaterialTheme.typography.bodySmall)
                }
            },
        )
    }
}

@Composable
private fun SwitchRow(title: String, description: String?, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (description != null) Text(description, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun ActionRow(icon: Int, title: String, description: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconCircle(icon, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, size = 40.dp)
        androidx.compose.foundation.layout.Spacer(Modifier.padding(start = 16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
