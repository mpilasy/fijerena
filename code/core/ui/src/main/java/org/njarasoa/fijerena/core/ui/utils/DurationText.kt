package org.njarasoa.fijerena.core.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.player.model.parseDurationToSeconds
import org.njarasoa.fijerena.core.ui.R

/**
 * A duration (raw seconds or h:mm:ss / m:ss) as "2h 15m", "37m" or "45s" in the app language: each
 * language's strings give the unit letters ("2o15m" in Malagasy). The input comes back as it is
 * when it cannot be read.
 */
@Composable
fun formatDurationText(duration: String): String {
    val seconds = parseDurationToSeconds(duration) ?: return duration
    val hours = seconds / SECONDS_PER_HOUR
    val minutes = (seconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
    return when {
        hours > 0 -> stringResource(R.string.duration_hours_minutes_format, hours, minutes)
        minutes > 0 -> stringResource(R.string.duration_minutes_format, minutes)
        else -> stringResource(R.string.duration_seconds_format, seconds)
    }
}

private const val SECONDS_PER_HOUR = 3600L
private const val SECONDS_PER_MINUTE = 60L
