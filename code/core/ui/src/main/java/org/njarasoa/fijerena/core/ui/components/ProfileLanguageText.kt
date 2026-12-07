package org.njarasoa.fijerena.core.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.ui.R

/** A profile's language choices, label and code: Same as This Device (blank), then each app language. */
@Composable
fun profileLanguageChoices(): List<Pair<String, String>> =
    listOf(
        stringResource(R.string.profile_language_follow_device) to "",
        stringResource(R.string.settings_language_en) to "en",
        stringResource(R.string.settings_language_mg) to "mg",
        stringResource(R.string.settings_language_fr) to "fr",
    )

/** The label of a profile's language [code] (blank: follows the device). */
@Composable
fun profileLanguageLabel(code: String): String = profileLanguageChoices().firstOrNull { it.second == code }?.first ?: code
