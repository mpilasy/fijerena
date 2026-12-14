@file:OptIn(ExperimentalTvMaterial3Api::class)

package org.njarasoa.fijerena.feature.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaSpinner
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.ProfileAvatar
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.theme.CinemaAccentLight
import org.njarasoa.fijerena.core.ui.theme.CinemaTextPrimary
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme
import org.njarasoa.fijerena.core.ui.utils.LocaleManager
import org.njarasoa.fijerena.core.ui.viewmodels.ProfileUi
import org.njarasoa.fijerena.core.ui.viewmodels.ProfilesViewModel
import org.njarasoa.fijerena.core.ui.viewmodels.SettingsViewModelFactory
import org.njarasoa.fijerena.ui.components.TvLeaveChildPinDialog
import org.njarasoa.fijerena.ui.components.cards.TvCard
import org.njarasoa.fijerena.ui.components.cards.TvCardLooks
import org.njarasoa.fijerena.ui.components.input.requestFocusWithRetry
import org.njarasoa.fijerena.ui.theme.Spacing
import org.njarasoa.fijerena.ui.theme.TvDimensions

/**
 * "Who's watching?": pick the profile this TV uses (the live sync plan, User profiles).
 * [onProfileChosen] runs once the switch has happened; the caller rebuilds the back stack from home.
 */
@Composable
fun ProfilePickerScreen(onProfileChosen: () -> Unit) {
    val context = LocalContext.current
    val viewModel: ProfilesViewModel = viewModel(factory = SettingsViewModelFactory(context))
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val switchingTo by viewModel.switchingTo.collectAsStateWithLifecycle()
    // Keep Back from popping the picker while a profile switch is running.
    BackHandler(enabled = switchingTo != null) {}
    // No Add profile here: no profile is in use yet, and profiles are added in Settings.
    val activeFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()

    // Land on this device's current profile once the list has loaded, so OK keeps it. Scrolled to first
    // only when off screen: a lazy row composes only what is on screen, and focus cannot reach a card
    // that is not. A row that fits stays (scrolling it pushed the first profiles off the left edge).
    LaunchedEffect(profiles.isNotEmpty()) {
        val activeIndex = profiles.indexOfFirst { it.isActive }
        if (activeIndex >= 0) {
            val shown = snapshotFlow { listState.layoutInfo.visibleItemsInfo }.first { it.isNotEmpty() }
            if (shown.none { it.index == activeIndex }) listState.scrollToItem(activeIndex)
            activeFocusRequester.requestFocusWithRetry()
        }
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { event -> event.key == Key.Back && switchingTo != null }
                // Only top and bottom margins: the row runs the full width, its own padding keeping the cards in the
                // safe area, so a scrolled row is not cut off mid-screen.
                .padding(vertical = Spacing.tvSafeMarginVertical)
                // The baseline profile journeys find the picker by its tag.
                .semantics { testTagsAsResourceId = true },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.testTag("profile_picker")) {
            CinemaText(
                rotatingPickerTitle(),
                role = TextRole.Display,
                tone = TextTone.Primary,
            )
            Spacer(modifier = Modifier.height(Spacing.xxl))
            switchingTo?.let { name ->
                // A switch can take a while (it applies the profile's category filters again): say so.
                CinemaSpinner()
                Spacer(modifier = Modifier.height(Spacing.md))
                CinemaText(
                    stringResource(R.string.profile_switching, name),
                    role = TextRole.Title,
                    tone = TextTone.Primary,
                )
                return@Column
            }
            // Lazy and scrollable: many profiles would otherwise run off the screen, with focus on cards nobody
            // can see.
            LazyRow(
                state = listState,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xl),
                contentPadding = PaddingValues(horizontal = Spacing.tvSafeMarginHorizontal + Spacing.lg, vertical = Spacing.md),
            ) {
                items(profiles, key = { it.id }) { profile ->
                    PickerCard(
                        label = profile.name,
                        onClick = {
                            viewModel.switchTo(profile.id, onProfileChosen)
                        },
                        modifier = if (profile.isActive) Modifier.focusRequester(activeFocusRequester) else Modifier,
                    ) {
                        ProfileAvatar(
                            name = profile.name,
                            colorIndex = profile.colorIndex,
                            size = TvDimensions.profilePickerAvatarSize,
                            initialRole = TextRole.Display,
                            initialScale = PICKER_INITIAL_SCALE,
                        )
                    }
                }
            }
        }
    }

    // Leaving a child profile asks an Admin's PIN (the child lock); Cancel keeps the child.
    TvLeaveChildPinDialog(viewModel, onProfileChosen)
}

/** A focusable avatar with its name underneath; the whole card is the D-pad target. */
@Composable
private fun PickerCard(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    avatar: @Composable () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        TvCard(
            onClick = onClick,
            // The name is under the card, outside it: give it to the card too, so a screen reader
            // (and the focus walks) read "atr", not only the initial.
            modifier = modifier.semantics { contentDescription = label },
            look = TvCardLooks.avatar(),
        ) { avatar() }
        Spacer(modifier = Modifier.height(Spacing.md))
        CinemaText(
            label,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            role = TextRole.Title,
            tone = TextTone.Primary,
        )
    }
}

/** The picker's big avatars carry a letter twice the Display role's size. */
private const val PICKER_INITIAL_SCALE = 2f

/** The app languages the picker's title goes through, one a second. */
private val PICKER_TITLE_LANGUAGES = listOf("en", "fr", "mg")

private const val PICKER_TITLE_MS = 1000L

/**
 * The picker's title ("Who's Watching?") in each app language in turn, a new one every second, from
 * the language in use: the profile is chosen before anyone's own language applies, so the picker
 * speaks to everyone. Each text comes from a copy of the configuration with that language, which
 * leaves the app's own language and the default locale as they are.
 */
@Composable
private fun rotatingPickerTitle(): String {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val titles =
        remember(context, configuration) {
            PICKER_TITLE_LANGUAGES.map { code ->
                val config = android.content.res.Configuration(configuration)
                config.setLocale(LocaleManager.localeFor(code))
                context.createConfigurationContext(config).getString(R.string.profile_picker_title)
            }
        }
    var index by remember { mutableIntStateOf(PICKER_TITLE_LANGUAGES.indexOf(LocaleManager.currentLanguage).coerceAtLeast(0)) }
    LaunchedEffect(titles) {
        while (true) {
            delay(PICKER_TITLE_MS)
            index = (index + 1) % titles.size
        }
    }
    return titles[index]
}
