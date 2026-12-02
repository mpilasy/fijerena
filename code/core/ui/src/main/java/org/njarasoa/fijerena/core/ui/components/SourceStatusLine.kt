package org.njarasoa.fijerena.core.ui.components

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.home.formatSyncCount
import org.njarasoa.fijerena.core.ui.utils.appLocale
import org.njarasoa.fijerena.core.ui.viewmodels.SourceStatus
import java.util.Locale

/**
 * The Sources list's line under a source's name: "Xtream IPTV · Expires Apr 11, 2027 · Max
 * connections 1", then "Trial account" and "Not used by this profile" when they apply.
 */
@Composable
fun sourceStatusLine(status: SourceStatus): String =
    listOfNotNull(
        status.type,
        status.expiry?.let { stringResource(R.string.settings_provider_expires_label) + " " + it },
        status.maxConnections?.let { stringResource(R.string.settings_provider_max_connections_label) + " " + it },
        stringResource(R.string.settings_provider_trial_account_label).takeIf { status.isTrial },
        stringResource(R.string.provider_not_in_profile).takeIf { !status.inProfile },
    ).joinToString(" · ")

/** The Sources list's second line, see [sourceCountsLine]. */
@Composable
fun sourceCountsLine(status: SourceStatus): String? = sourceCountsLine(LocalResources.current, status)

/**
 * The source's catalogue size: "3,006 channels · 3,008 films · 447 shows". A kind with 0 is left
 * out; null when all are 0.
 */
fun sourceCountsLine(
    resources: Resources,
    status: SourceStatus,
    locale: Locale = resources.appLocale(),
): String? =
    listOf(
        R.plurals.browse_channel_count to status.channels,
        R.plurals.browse_film_count to status.films,
        R.plurals.browse_show_count to status.shows,
    ).filter { it.second > 0 }
        .map { (id, count) -> resources.getQuantityString(id, count, formatSyncCount(count, locale)) }
        .ifEmpty { null }
        ?.joinToString(" · ")
