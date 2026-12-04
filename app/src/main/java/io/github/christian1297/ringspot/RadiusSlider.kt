package io.github.christian1297.ringspot

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Radius choices in metres. Finer steps where they matter (small areas), coarser above:
 * Android's geofence accuracy is in the order of 100 m anyway.
 */
val RADIUS_STEPS = listOf(100, 150, 200, 300, 500, 750, 1000)

/** The slider track starts and ends this far inside its width (half the thumb width). */
private val SLIDER_INSET = 10.dp

/**
 * Radius slider: follows the finger continuously, snaps to the nearest step on release.
 * The step under the thumb is highlighted in the labels below while dragging.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadiusSlider(radius: Float, onChange: (Float) -> Unit) {
    val scope = rememberCoroutineScope()
    val last = (RADIUS_STEPS.size - 1).toFloat()
    val slider = remember { SliderState(nearestStep(radius).toFloat(), 0, 0f..last) }
    var snapping by remember { mutableStateOf<Job?>(null) }
    val current = slider.value.roundToInt().coerceIn(0, RADIUS_STEPS.lastIndex)
    // While the thumb sits on the step of the stored value, show the stored value (it may be off-scale).
    val shown = if (current == nearestStep(radius)) radius.roundToInt() else RADIUS_STEPS[current]

    Column {
        Text(stringResource(R.string.fence_radius, shown), style = MaterialTheme.typography.titleSmall)
        Slider(
            state = slider,
            onValueChange = {
                snapping?.cancel()
                slider.value = it
            },
            onValueChangeFinished = {
                val target = slider.value.roundToInt().coerceIn(0, RADIUS_STEPS.lastIndex)
                snapping = scope.launch {
                    animate(slider.value, target.toFloat(), animationSpec = spring(stiffness = Spring.StiffnessMedium)) { v, _ ->
                        slider.value = v
                    }
                }
                if (target != nearestStep(radius)) onChange(RADIUS_STEPS[target].toFloat())
            },
        )
        StepLabels(RADIUS_STEPS.map { it.toString() }, selected = current)
    }
}

private fun nearestStep(radius: Float): Int =
    RADIUS_STEPS.indices.minBy { abs(RADIUS_STEPS[it] - radius) }

/** Labels below the slider, each centered under its snap position; the current one highlighted. */
@Composable
private fun StepLabels(labels: List<String>, selected: Int) {
    Layout(
        content = {
            labels.forEachIndexed { i, label ->
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (i == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val inset = SLIDER_INSET.roundToPx()
        val width = constraints.maxWidth
        val placeables = measurables.map { it.measure(Constraints()) }
        val height = placeables.maxOfOrNull { it.height } ?: 0
        layout(width, height) {
            placeables.forEachIndexed { i, p ->
                val center = inset + (width - 2 * inset) * i / (placeables.size - 1).coerceAtLeast(1)
                p.place((center - p.width / 2).coerceIn(0, (width - p.width).coerceAtLeast(0)), 0)
            }
        }
    }
}
