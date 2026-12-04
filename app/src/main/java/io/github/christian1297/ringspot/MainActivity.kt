package io.github.christian1297.ringspot

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    /** Incremented whenever stored data, permissions or the ringer may have changed; screens re-read. */
    private val refresh = mutableIntStateOf(0)
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh.intValue++ }

    /** Only while the app is visible: keeps the status card in step with the ringer and Do Not Disturb. */
    private val ringerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refresh.intValue++
        }
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Takes over the per-rule leave actions of older versions before any rule is saved again.
        Store(this).outside
        setContent {
            RingSpotTheme {
                // "main", "settings", "how" (below settings), "new" or "edit:<rule id>"
                var screen by rememberSaveable { mutableStateOf("main") }
                // Seekable, so the predictive back gesture can play the way back with the finger.
                val nav = remember { SeekableTransitionState(screen) }
                val scope = rememberCoroutineScope()
                // Keeps scroll position and expanded sections of a page while another one is shown.
                val saved = rememberSaveableStateHolder()
                LaunchedEffect(screen) {
                    nav.animateTo(screen)
                    if (screen == "main") saved.removeState("editor")
                }
                PredictiveBackHandler(enabled = screen != "main") { progress ->
                    val parent = parentScreen(screen)
                    try {
                        progress.collect { e -> nav.seekTo(e.progress, targetState = parent) }
                        screen = parent
                    } catch (e: CancellationException) {
                        // Gesture cancelled: glide back to the page that stays open.
                        scope.launch { nav.animateTo(nav.currentState) }
                        throw e
                    }
                }
                SharedTransitionLayout(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    rememberTransition(nav, label = "screen").AnimatedContent(
                        transitionSpec = { screenTransition() },
                    ) { s ->
                        CompositionLocalProvider(LocalSharedScope provides this@SharedTransitionLayout, LocalNavScope provides this) {
                            // Editor pages start fresh each time; only the list and settings keep their state.
                            saved.SaveableStateProvider(if (s.startsWith("edit:") || s == "new") "editor" else s) {
                                when {
                                    s == "main" -> MainScreen(
                                        tick = refresh.intValue, // read here, so only the visible page recomposes
                                        onRefresh = { refresh.intValue++ },
                                        onEdit = { id -> screen = if (id == null) "new" else "edit:$id" },
                                        onSettings = { screen = "settings" },
                                    )
                                    s == "settings" -> SettingsScreen(
                                        tick = refresh.intValue, // read here, so only the visible page recomposes
                                        onBack = { screen = "main" },
                                        onHowItWorks = { screen = "how" },
                                    )
                                    s == "how" -> HowItWorksScreen(onBack = { screen = "settings" })
                                    else -> EditScreen(
                                        ruleId = s.removePrefix("edit:").takeIf { s != "new" },
                                        onDone = { screen = "main" },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Store(this).registerListener(listener)
        val filter = IntentFilter().apply {
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        }
        registerReceiver(ringerReceiver, filter, RECEIVER_NOT_EXPORTED)
        // Safety net (SPEC 2.3/3.5), at most once per process and after permission changes.
        Arming.armOnAppStart(this)
        Arming.recheckWifi(this)
        refresh.intValue++
    }

    override fun onStop() {
        unregisterReceiver(ringerReceiver)
        Store(this).unregisterListener(listener)
        super.onStop()
    }
}
