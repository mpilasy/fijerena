package org.njarasoa.fijerena.core.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.player.model.EpgProgram
import org.njarasoa.fijerena.core.player.model.formatDuration
import org.njarasoa.fijerena.core.ui.R

/**
 * The time [program] has left at [nowEpochSec], as "4m" or "1h 5m". The minutes are rounded up, so
 * the last minute shows "1m": the rows tick once each minute, so seconds would be wrong at once.
 * Null when the programme has ended (or has no end time).
 */
fun programmeTimeLeft(
    program: EpgProgram,
    nowEpochSec: Long,
): String? {
    val secondsLeft = program.endTime - nowEpochSec
    if (secondsLeft <= 0L) return null
    val minutesLeft = (secondsLeft + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE
    return formatDuration((minutesLeft * SECONDS_PER_MINUTE).toString())
}

/**
 * The Now line of a live channel row: "Now: The Core · 4m left". Only "Now: The Core" when the
 * programme has ended, until the list loads the next one.
 */
@Composable
fun liveNowLine(
    program: EpgProgram,
    nowEpochSec: Long,
): String {
    val now = stringResource(R.string.epg_now_prefix, program.title)
    val left = programmeTimeLeft(program, nowEpochSec) ?: return now
    return "$now · " + stringResource(R.string.tv_home_time_left_format, left)
}

private const val SECONDS_PER_MINUTE = 60L
