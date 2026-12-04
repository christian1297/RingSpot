package io.github.christian1297.ringspot

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

private class HowSection(@DrawableRes val icon: Int, @StringRes val title: Int, @StringRes val text: Int)

private val SECTIONS = listOf(
    HowSection(R.drawable.ic_wifi, R.string.how_wifi_title, R.string.how_wifi),
    HowSection(R.drawable.ic_my_location, R.string.how_fence_title, R.string.how_fence),
    HowSection(R.drawable.ic_bluetooth, R.string.how_bt_title, R.string.how_bt),
    HowSection(R.drawable.ic_schedule, R.string.how_schedule_title, R.string.how_schedule),
    HowSection(R.drawable.ic_drag_indicator, R.string.how_order_title, R.string.how_order),
    HowSection(R.drawable.ic_battery, R.string.how_battery_title, R.string.how_battery),
    HowSection(R.drawable.ic_warning, R.string.how_limits_title, R.string.how_limits),
    HowSection(R.drawable.ic_lock, R.string.how_privacy_title, R.string.how_privacy),
)

/** Plain-language explanation of how detection works, why it costs no battery and where its limits are. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HowItWorksScreen(onBack: () -> Unit) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.how_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back)) }
                },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.how_intro), style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
            SECTIONS.forEach { s ->
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconCircle(s.icon, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, size = 36.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(s.title), style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.padding(top = 12.dp))
                        Text(stringResource(s.text), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
