package org.njarasoa.fijerena.core.ui.settings

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/*
 * Where a Settings search result lands (the browse polish plan, Phase 5 follow-up): on the row
 * that has the result's title. The Settings rows (TV `SettingsRow` and `TvSwitchRow`, phone
 * `SettingsListRow` and `CinemaSwitchRow`) register here by their title while they are composed.
 * After the result's page shows, the search asks for the row by the same title: TV moves focus to
 * it, the phone scrolls it into view and opens its dialog when it has one.
 */

/** The Settings rows on screen, by their title (the text the row shows, in the app language). */
@Stable
class SettingsRowTargets {
    private val focusRequesters = HashMap<String, FocusRequester>()
    private val rows = mutableStateMapOf<String, SettingsRowTarget>()

    /**
     * The focus requester of the row titled [title] (TV). It attaches while that row is composed,
     * so a request made before the row shows must retry (`requestFocusWithRetry`).
     */
    fun focusRequesterOf(title: String): FocusRequester = focusRequesters.getOrPut(title) { FocusRequester() }

    /**
     * The row titled [title] after it is composed and laid out, or null when it does not show
     * within [timeoutMs] (a row that is hidden now, a title that is not a row).
     */
    suspend fun awaitRow(
        title: String,
        timeoutMs: Long = ROW_WAIT_MS,
    ): SettingsRowTarget? =
        withTimeoutOrNull(timeoutMs) {
            snapshotFlow { rows[title] }.filterNotNull().first().also {
                // One frame more, so the row has its place on the screen before it is scrolled to.
                withFrameNanos { }
            }
        }

    internal fun register(
        title: String,
        target: SettingsRowTarget,
    ) {
        rows[title] = target
    }

    internal fun unregister(
        title: String,
        target: SettingsRowTarget,
    ) {
        if (rows[title] === target) rows.remove(title)
    }

    private companion object {
        /** A page shows its rows in a frame or two; this is long enough for a slow device. */
        const val ROW_WAIT_MS = 1_000L
    }
}

/** A Settings row on screen: [bringIntoView] scrolls it into view, [open] does what a tap or OK on it does. */
class SettingsRowTarget internal constructor(
    val bringIntoView: BringIntoViewRequester,
    val open: () -> Unit,
)

/** The rows of the Settings page on screen; null outside Settings and on the search results. */
val LocalSettingsRowTargets = staticCompositionLocalOf<SettingsRowTargets?> { null }

/**
 * Makes this Settings row, titled [title], a target in [LocalSettingsRowTargets]. Put it on the
 * row's focusable element. [onOpen] is what a tap or OK on the row does: the phone opens the row's
 * dialog through it. Outside Settings it adds nothing.
 */
fun Modifier.settingsRowTarget(
    title: String,
    onOpen: (() -> Unit)? = null,
): Modifier =
    composed {
        val targets = LocalSettingsRowTargets.current
        val bringIntoView = remember { BringIntoViewRequester() }
        val currentOpen by rememberUpdatedState(onOpen)
        DisposableEffect(targets, title) {
            val target = SettingsRowTarget(bringIntoView) { currentOpen?.invoke() }
            targets?.register(title, target)
            onDispose { targets?.unregister(title, target) }
        }
        if (targets == null) {
            Modifier
        } else {
            Modifier.bringIntoViewRequester(bringIntoView).focusRequester(targets.focusRequesterOf(title))
        }
    }
