package io.github.christian1297.ringspot

import androidx.annotation.DrawableRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * Fallback palette, used only if the system colors are not available: green as app color
 * (like the launcher icon), fixed colors per ringer mode (purple = vibration, coral = loud).
 */
private val Light = lightColorScheme(
    primary = Color(0xFF0F6E56), onPrimary = Color.White,
    primaryContainer = Color(0xFFE1F5EE), onPrimaryContainer = Color(0xFF04342C),
    secondary = Color(0xFF5F5E5A), onSecondary = Color.White,
    secondaryContainer = Color(0xFFF1EFE8), onSecondaryContainer = Color(0xFF2C2C2A),
    background = Color(0xFFFAFAF7), onBackground = Color(0xFF1B1C1A),
    surface = Color(0xFFFAFAF7), onSurface = Color(0xFF1B1C1A),
    surfaceVariant = Color(0xFFE7E6E0), onSurfaceVariant = Color(0xFF5F5E5A),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5F4EF),
    surfaceContainer = Color(0xFFF1EFE8), surfaceContainerHigh = Color(0xFFEAE8E1),
    surfaceContainerHighest = Color(0xFFE3E1DA),
    outline = Color(0xFF888780), outlineVariant = Color(0xFFD3D1C7),
    error = Color(0xFFA32D2D), errorContainer = Color(0xFFFCEBEB), onErrorContainer = Color(0xFF501313),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF5DCAA5), onPrimary = Color(0xFF04342C),
    primaryContainer = Color(0xFF085041), onPrimaryContainer = Color(0xFFE1F5EE),
    secondary = Color(0xFFB4B2A9), onSecondary = Color(0xFF2C2C2A),
    secondaryContainer = Color(0xFF444441), onSecondaryContainer = Color(0xFFF1EFE8),
    background = Color(0xFF131412), onBackground = Color(0xFFE6E4DD),
    surface = Color(0xFF131412), onSurface = Color(0xFFE6E4DD),
    surfaceVariant = Color(0xFF444441), onSurfaceVariant = Color(0xFFB4B2A9),
    surfaceContainerLowest = Color(0xFF0E0F0D), surfaceContainerLow = Color(0xFF1B1C1A),
    surfaceContainer = Color(0xFF1F201E), surfaceContainerHigh = Color(0xFF2A2B28),
    surfaceContainerHighest = Color(0xFF353633),
    outline = Color(0xFF888780), outlineVariant = Color(0xFF444441),
    error = Color(0xFFF09595), errorContainer = Color(0xFF791F1F), onErrorContainer = Color(0xFFFCEBEB),
)

/** Colors of one ringer mode: soft container, text on it, strong accent. */
@Immutable
data class ModeColors(val container: Color, val onContainer: Color, val strong: Color, val onStrong: Color)

/** True when the system (Material You) palette is used; then the mode colors come from it as well. */
private val LocalDynamic = staticCompositionLocalOf { false }

@Composable
fun modeColors(mode: RingMode?): ModeColors {
    if (LocalDynamic.current) {
        // Two clearly different accents of the wallpaper palette: primary for loud (the usual state,
        // as the main state in PairSpot), tertiary for vibration so it stands out.
        val c = MaterialTheme.colorScheme
        return when (mode) {
            RingMode.LOUD -> ModeColors(c.primaryContainer, c.onPrimaryContainer, c.primary, c.onPrimary)
            RingMode.VIBRATE -> ModeColors(c.tertiaryContainer, c.onTertiaryContainer, c.tertiary, c.onTertiary)
            null -> ModeColors(c.surfaceContainerHighest, c.onSurface, c.outline, c.surface)
        }
    }
    val dark = isSystemInDarkTheme()
    return when (mode) {
        RingMode.VIBRATE -> if (dark) ModeColors(Color(0xFF3C3489), Color(0xFFEEEDFE), Color(0xFFAFA9EC), Color(0xFF26215C))
        else ModeColors(Color(0xFFEEEDFE), Color(0xFF3C3489), Color(0xFF534AB7), Color.White)
        RingMode.LOUD -> if (dark) ModeColors(Color(0xFF712B13), Color(0xFFFAECE7), Color(0xFFF0997B), Color(0xFF4A1B0C))
        else ModeColors(Color(0xFFFAECE7), Color(0xFF712B13), Color(0xFFD85A30), Color.White)
        null -> if (dark) ModeColors(Color(0xFF2C2C2A), Color(0xFFF1EFE8), Color(0xFFB4B2A9), Color(0xFF2C2C2A))
        else ModeColors(Color(0xFFF1EFE8), Color(0xFF2C2C2A), Color(0xFF5F5E5A), Color.White)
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
 * Uses the phone's current color theme (Material You, from the wallpaper). The own green /
 * purple / coral palette is only the fallback if the system palette cannot be read.
 */
@Composable
fun RingSpotTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val dynamic = runCatching { if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context) }.getOrNull()
    CompositionLocalProvider(LocalDynamic provides (dynamic != null)) {
        MaterialTheme(colorScheme = dynamic ?: if (dark) Dark else Light, content = content)
    }
}
