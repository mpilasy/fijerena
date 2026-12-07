package org.njarasoa.fijerena.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import org.njarasoa.fijerena.core.player.model.EpgProgram
import org.njarasoa.fijerena.core.player.model.elapsedFraction
import org.njarasoa.fijerena.core.player.model.formatDuration
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.core.ui.utils.formatDurationText

/**
 * The time [program] has left at [nowEpochSec], as "4m" or "1h 5m". The minutes are rounded up, so
 * the last minute shows "1m": the rows tick once each minute, so seconds would be wrong at once.
 * Null when the programme has ended (or has no end time).
 */
fun programmeTimeLeft(
    program: EpgProgram,
    nowEpochSec: Long,
): String? = programmeMinutesLeft(program, nowEpochSec)?.let { formatDuration((it * SECONDS_PER_MINUTE).toString()) }

/** The whole minutes [program] has left at [nowEpochSec], rounded up; null when it has ended (or has no end time). */
internal fun programmeMinutesLeft(
    program: EpgProgram,
    nowEpochSec: Long,
): Long? {
    val secondsLeft = program.endTime - nowEpochSec
    if (secondsLeft <= 0L) return null
    return (secondsLeft + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE
}

/** "4m left" for [program] at [nowEpochSec], in the app language. Null when it has ended. */
@Composable
fun liveTimeLeft(
    program: EpgProgram,
    nowEpochSec: Long,
): String? =
    programmeMinutesLeft(program, nowEpochSec)?.let { minutes ->
        stringResource(R.string.tv_home_time_left_format, formatDurationText((minutes * SECONDS_PER_MINUTE).toString()))
    }

/**
 * The bar of the programme on air with its time left at its right: "[━━━━────] 29m left". The bar
 * takes the width the text leaves, so the text is never cut. With no time left (ended, no end time),
 * the bar only. [barModifier] sets the bar's height.
 */
@Composable
fun LiveProgrammeBar(
    program: EpgProgram,
    nowEpochSec: Long,
    modifier: Modifier = Modifier,
    barModifier: Modifier = Modifier,
    role: TextRole = TextRole.BodySmall,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CinemaSpacing.xs),
    ) {
        CinemaProgressBar(
            progress = { program.elapsedFraction(nowEpochSec) },
            modifier = Modifier.weight(1f).then(barModifier),
        )
        liveTimeLeft(program, nowEpochSec)?.let { left ->
            // Measured before the bar at its whole width, so the ellipsis shows only when the row is
            // narrower than the text itself.
            CinemaText(
                text = left,
                role = role,
                tone = TextTone.Secondary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private const val SECONDS_PER_MINUTE = 60L
