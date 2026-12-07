package org.njarasoa.fijerena.feature.settings.components

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.network.ClockBackground
import org.njarasoa.fijerena.core.ui.R

/** Settings → Admin → This Device → Clock Background: backing plate of the TV clock. */
@Composable
fun ClockBackgroundSettingsRow(
    background: ClockBackground,
    onOpenPicker: () -> Unit,
    rowFocusRequester: FocusRequester? = null,
) {
    SettingsRow(
        title = stringResource(R.string.settings_clock_background_title),
        description = stringResource(R.string.settings_clock_background_desc),
        value = stringResource(clockBackgroundLabelRes(background)),
        onClick = onOpenPicker,
        focusRequester = rowFocusRequester,
    )
}

/** The Clock Background choices (None, Light, Medium, Glass). */
@Composable
fun ClockBackgroundPickerPane(
    background: ClockBackground,
    onPick: (ClockBackground) -> Unit,
    onBack: () -> Unit,
) {
    SettingsPickerPane(
        title = stringResource(R.string.settings_clock_background_title),
        options = ClockBackground.entries.map { PickerOption(stringResource(clockBackgroundLabelRes(it)), it) },
        selectedValue = background,
        onPick = onPick,
        onBack = onBack,
    )
}

@StringRes
private fun clockBackgroundLabelRes(background: ClockBackground): Int =
    when (background) {
        ClockBackground.NONE -> R.string.settings_clock_background_none
        ClockBackground.LIGHT -> R.string.settings_clock_background_light
        ClockBackground.MEDIUM -> R.string.settings_clock_background_medium
        ClockBackground.GLASS -> R.string.settings_clock_background_glass
    }
