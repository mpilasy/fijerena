package org.njarasoa.fijerena

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.sports.GameReminderAlerts
import org.njarasoa.fijerena.core.player.service.StreamingPlaybackService
import org.njarasoa.fijerena.core.ui.components.ProvideGlassFrost
import org.njarasoa.fijerena.core.ui.history.ProvideSourceBadges
import org.njarasoa.fijerena.core.ui.theme.LocalPosterBackdrop
import org.njarasoa.fijerena.core.ui.trailer.TrailerHost
import org.njarasoa.fijerena.core.ui.utils.LocaleManager
import org.njarasoa.fijerena.navigation.TvNavHost
import org.njarasoa.fijerena.ui.theme.FirstVideoPlayerTheme
import org.njarasoa.fijerena.ui.theme.LocalUiScale
import org.njarasoa.fijerena.ui.theme.autoUiScale

class MainActivity : ComponentActivity() {
    /** Read once: a SharedPreferences read per key event would cost too much. */
    private val logKeyEvents by lazy { AppSettings(applicationContext).isNerdMode }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Must run before super.onCreate(): it paints the marble over the cold-start window instead of
        // black until Compose's first frame.
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // A profile switch or a profile's own language changed the app language: restart the screen in it.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // A change while stopped was not heard: catch it up first.
                if (LocaleManager.isStale(resources.configuration.locales[0])) {
                    recreate()
                    return@repeatOnLifecycle
                }
                LocaleManager.changes.collect { recreate() }
            }
        }

        // Hold the splash until Compose has drawn, then hand off to AppLoadingScreen, which shows the same
        // marble on the same black while the nav host finishes init.
        var contentReady = false
        splash.setKeepOnScreenCondition { !contentReady }
        splash.setOnExitAnimationListener { provider ->
            provider.view
                .animate()
                .alpha(0f)
                .scaleX(SPLASH_EXIT_SCALE)
                .scaleY(SPLASH_EXIT_SCALE)
                .setDuration(SPLASH_EXIT_MS)
                .withEndAction { provider.remove() }
                .start()
        }

        // A tapped game reminder asks to tune its channel; a recreated activity's intent was handled.
        if (savedInstanceState == null) GameReminderAlerts.handleLaunchIntent(intent)

        val appSettings = AppSettings(applicationContext)
        // The active profile's colour theme, Look and Feel, poster background and accent colour: follows a profile
        // switch, a change in Settings and one from another device. Before a profile is picked, the last one used.
        val look = appSettings.observeLook()
        val initialLook = appSettings.look(appSettings.activeProfileId)
        var uiScale by mutableStateOf(appSettings.uiScaleChoice ?: autoUiScale(this))

        setContent {
            val (themeId, uiStyleId, posterBackdrop, accentId) = look.collectAsStateWithLifecycle(initialValue = initialLook).value
            val currentDensity = LocalDensity.current
            // Scale the base density by the user's choice, so every dp and sp scales. Not fontScale: that would
            // scale text twice.
            val scaledDensity =
                Density(
                    density = currentDensity.density * uiScale,
                    fontScale = currentDensity.fontScale,
                )

            // First composition is close enough to first draw here: the nav host renders
            // AppLoadingScreen immediately, so the splash never lifts onto an empty window.
            LaunchedEffect(Unit) { contentReady = true }

            CompositionLocalProvider(
                LocalUiScale provides uiScale,
                LocalDensity provides scaledDensity,
                LocalPosterBackdrop provides posterBackdrop,
            ) {
                FirstVideoPlayerTheme(themeId = themeId, styleId = uiStyleId, accentId = accentId) {
                    ProvideGlassFrost(isTv = true) {
                        ProvideSourceBadges {
                            TrailerHost {
                                TvNavHost(
                                    onUiScaleChanged = { choice ->
                                        // This device's setting: an Admin's only, like the language
                                        // (the profile rules plan, PR-10).
                                        if (appSettings.isAdmin) {
                                            appSettings.uiScaleChoice = choice
                                            uiScale = choice ?: autoUiScale(this@MainActivity)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // TV has no background playback (PiP is mobile-only), so leaving to the launcher stops the stream,
    // the decoder and the wake lock. isChangingConfigurations guards a config change (theoretical: TV is
    // fixed-orientation). stopAndRelease, not stop, tears down the native player/decoder buffers (see
    // its KDoc: leaving them caused freezes while browsing).
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            StreamingPlaybackService.getInstance()?.stopAndRelease()
        }
    }

    // A game reminder tapped while the app runs: the nav host tunes its channel.
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        GameReminderAlerts.handleLaunchIntent(intent)
    }

    private companion object {
        const val SPLASH_EXIT_SCALE = 1.15f
        const val SPLASH_EXIT_MS = 350L

        // A D-pad key and the direction focus enters the screen in when it comes back after a loss.
        val FOCUS_DIRECTIONS =
            mapOf(
                android.view.KeyEvent.KEYCODE_DPAD_UP to android.view.View.FOCUS_UP,
                android.view.KeyEvent.KEYCODE_DPAD_DOWN to android.view.View.FOCUS_DOWN,
                android.view.KeyEvent.KEYCODE_DPAD_LEFT to android.view.View.FOCUS_LEFT,
                android.view.KeyEvent.KEYCODE_DPAD_RIGHT to android.view.View.FOCUS_RIGHT,
                android.view.KeyEvent.KEYCODE_DPAD_CENTER to android.view.View.FOCUS_DOWN,
            )
    }

    /**
     * Key events are logged only for a Nerd ([logKeyEvents]): logging every D-pad press (and a held
     * key's repeats) adds latency on this path. The timestamps showed that the "cursor dead then
     * replays" stall was a rendering backlog, not lost input.
     */
    // RestrictedApi is a false positive here: lint resolves the override to androidx.core's
    // @RestrictTo ComponentActivity.dispatchKeyEvent, but this overrides Activity's public one.
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (logKeyEvents) {
            android.util.Log.i("MainActivity", "dispatchKeyEvent: action=${event.action}, code=${event.keyCode}")
        }
        // Focus lost: the focused control left the screen (removed, or scrolled out of a list) and
        // nothing in the window holds focus, so every D-pad press went nowhere until Back. The
        // press gives focus back to the screen instead, in its own direction (Up takes the bottom
        // control on screen, as moving up into it would), and is noted in Diagnostics.
        if (event.action == android.view.KeyEvent.ACTION_DOWN && currentFocus == null) {
            val direction = FOCUS_DIRECTIONS[event.keyCode]
            val content = findViewById<android.view.ViewGroup>(android.R.id.content)?.getChildAt(0)
            if (direction != null && content != null) {
                val restored = (listOf(direction) + FOCUS_DIRECTIONS.values).distinct().any { content.requestFocus(it) }
                if (restored) {
                    org.njarasoa.fijerena.ui.KeyInputLog
                        .record(event, handled = true)
                    org.njarasoa.fijerena.ui.DeadKeyDetector
                        .focusRestored(event)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event).also { handled ->
            org.njarasoa.fijerena.ui.KeyInputLog
                .record(event, handled)
            org.njarasoa.fijerena.ui.DeadKeyDetector
                .onKey(event, handled)
        }
    }
}
