package io.github.christian1297.ringspot

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Symbol for what happens outside all rules. */
@DrawableRes
fun outsideIcon(a: LeaveAction): Int = when (a) {
    LeaveAction.LOUD -> R.drawable.ic_volume_up
    LeaveAction.VIBRATE -> R.drawable.ic_vibration
    LeaveAction.PREVIOUS -> R.drawable.ic_history
    LeaveAction.NOTHING -> R.drawable.ic_close
}

/** The four choices for "outside all rules" as a 2×2 grid. */
@Composable
fun OutsideOptions(selected: LeaveAction, onSelect: (LeaveAction) -> Unit) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(LeaveAction.NOTHING, LeaveAction.PREVIOUS, LeaveAction.LOUD, LeaveAction.VIBRATE).chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { a ->
                    LeaveOption(
                        text = Texts.leave(context, a),
                        icon = outsideIcon(a),
                        selected = selected == a,
                        colors = modeColors(
                            when (a) {
                                LeaveAction.LOUD -> RingMode.LOUD
                                LeaveAction.VIBRATE -> RingMode.VIBRATE
                                else -> null
                            },
                        ),
                        modifier = Modifier.weight(1f),
                    ) { onSelect(a) }
                }
            }
        }
    }
}

@Composable
private fun LeaveOption(
    text: String,
    @DrawableRes icon: Int,
    selected: Boolean,
    colors: ModeColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = animateColorAsState(
                if (selected) colors.container else MaterialTheme.colorScheme.surfaceContainerLowest, motionSpec(), label = "leave",
            ).value,
            contentColor = animateColorAsState(
                if (selected) colors.onContainer else MaterialTheme.colorScheme.onSurface, motionSpec(), label = "leaveText",
            ).value,
        ),
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            animateColorAsState(if (selected) colors.strong else MaterialTheme.colorScheme.outlineVariant, motionSpec(), label = "leaveBorder").value,
        ),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 2,
            )
        }
    }
}
