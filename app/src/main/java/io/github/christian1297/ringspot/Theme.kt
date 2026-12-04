package io.github.christian1297.ringspot

import androidx.annotation.DrawableRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Colors of one ringer mode: soft container, text on it, strong accent. */
@Immutable
data class ModeColors(val container: Color, val onContainer: Color, val strong: Color, val onStrong: Color)

/**
 * Two clearly different accents of the wallpaper palette: primary for loud (the usual state),
 * tertiary for vibration so it stands out; neutral for no mode.
 */
@Composable
fun modeColors(mode: RingMode?): ModeColors {
    val c = MaterialTheme.colorScheme
    return when (mode) {
        RingMode.LOUD -> ModeColors(c.primaryContainer, c.onPrimaryContainer, c.primary, c.onPrimary)
        RingMode.VIBRATE -> ModeColors(c.tertiaryContainer, c.onTertiaryContainer, c.tertiary, c.onTertiary)
        null -> ModeColors(c.surfaceContainerHighest, c.onSurface, c.outline, c.surface)
    }
}

@DrawableRes
fun modeIcon(mode: RingMode?): Int = when (mode) {
    RingMode.LOUD -> R.drawable.ic_volume_up
    RingMode.VIBRATE -> R.drawable.ic_vibration
    null -> R.drawable.ic_do_not_disturb
}

@DrawableRes
fun placeIcon(icon: PlaceIcon): Int = when (icon) {
    PlaceIcon.PLACE -> R.drawable.ic_place
    PlaceIcon.HOME -> R.drawable.ic_home
    PlaceIcon.WORK -> R.drawable.ic_work
    PlaceIcon.SCHOOL -> R.drawable.ic_school
    PlaceIcon.SPORT -> R.drawable.ic_sport
    PlaceIcon.SHOP -> R.drawable.ic_shop
    PlaceIcon.FOOD -> R.drawable.ic_food
    PlaceIcon.PEOPLE -> R.drawable.ic_people
    PlaceIcon.HEALTH -> R.drawable.ic_health
    PlaceIcon.SLEEP -> R.drawable.ic_sleep
    PlaceIcon.CAR -> R.drawable.ic_car
    PlaceIcon.HEADPHONES -> R.drawable.ic_headphones
}

/**
 * Uses the phone's current color theme (Material You, from the wallpaper). Always available from
 * Android 12 on, and RingSpot needs Android 16, so there is no own fallback palette.
 */
@Composable
fun RingSpotTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    MaterialTheme(colorScheme = scheme, content = content)
}
