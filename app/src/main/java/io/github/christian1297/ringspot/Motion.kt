package io.github.christian1297.ringspot

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale

/*
 * Motion following Material 3:
 * - rule card / "new rule" button → editor: container transform (the card grows into the page),
 * - main → settings: shared axis X (slight horizontal shift with fade),
 * - back (button, gesture) plays the same motion in reverse; the predictive back gesture drives it
 *   with the finger (see MainActivity).
 * Only short UI animations while the app is open: no effect on the battery in the background.
 */

/** Material 3 "emphasized" easing curves. */
private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

/** Default spec for small changes inside a screen (colors, sizes). */
fun <T> motionSpec(): FiniteAnimationSpec<T> = tween(300, easing = Emphasized)

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalNavScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Key that links a rule card (or the "new rule" button) with the editor page. */
fun ruleKey(ruleId: String?) = "rule-" + (ruleId ?: "new")

/**
 * Marks a container that morphs into the editor page and back (container transform).
 * The small container ([page] = false, a card or button) stays opaque underneath and simply grows;
 * the page fades in on top of it. So the moving container never shows through.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedContainer(key: String, shape: Shape, page: Boolean = false): Modifier {
    val shared = LocalSharedScope.current ?: return this
    val nav = LocalNavScope.current ?: return this
    return with(shared) {
        this@sharedContainer.sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = nav,
            enter = if (page) fadeIn(tween(150, delayMillis = 30)) else fadeIn(tween(100)),
            exit = if (page) fadeOut(tween(150, delayMillis = 30)) else fadeOut(tween(100, delayMillis = 150)),
            resizeMode = if (page) SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillWidth, Alignment.TopCenter)
            else SharedTransitionScope.ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(shape),
            zIndexInOverlay = if (page) 1f else 0f,
        )
    }
}

/** Editor visits carry a unique suffix: "new#<n>" or "edit:<rule id>#<n>" (see MainActivity). */
fun editorScreen(ruleId: String?): String = (if (ruleId == null) "new" else "edit:$ruleId") + "#" + System.nanoTime()

fun isEditor(screen: String) = screen.startsWith("new#") || screen.startsWith("edit:")

/** The rule an editor screen edits, null for a new rule. */
fun editorRuleId(screen: String): String? =
    screen.takeIf { it.startsWith("edit:") }?.removePrefix("edit:")?.substringBeforeLast('#')

/** Where back leads from [screen]. */
fun parentScreen(screen: String): String = if (screen == "how") "settings" else "main"

private fun depth(screen: String): Int = when (screen) {
    "main" -> 0
    "how" -> 2
    else -> 1
}

private val AXIS_SCREENS = setOf("settings", "how")

/** Screen change: shared axis X for settings and pages below it, a plain fade around the container transform of the editor. */
fun AnimatedContentTransitionScope<String>.screenTransition(): ContentTransform {
    val forward = depth(targetState) > depth(initialState)
    return if (initialState in AXIS_SCREENS || targetState in AXIS_SCREENS) {
        val dir = if (forward) 1 else -1
        (slideInHorizontally(tween(400, easing = EmphasizedDecelerate)) { dir * it / 10 } +
            fadeIn(tween(250, delayMillis = 50))) togetherWith
            (slideOutHorizontally(tween(400, easing = EmphasizedAccelerate)) { -dir * it / 10 } +
                fadeOut(tween(200)))
    } else {
        fadeIn(tween(300, delayMillis = 50)) togetherWith fadeOut(tween(250))
    }
}

/** Mode colors that blend over when the mode changes instead of jumping. */
@Composable
fun animateModeColors(target: ModeColors) = ModeColors(
    container = animateColorAsState(target.container, motionSpec(), label = "container").value,
    onContainer = animateColorAsState(target.onContainer, motionSpec(), label = "onContainer").value,
    strong = animateColorAsState(target.strong, motionSpec(), label = "strong").value,
    onStrong = animateColorAsState(target.onStrong, motionSpec(), label = "onStrong").value,
)
