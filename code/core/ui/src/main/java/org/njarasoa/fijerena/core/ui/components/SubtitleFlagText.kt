package org.njarasoa.fijerena.core.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.njarasoa.fijerena.core.player.model.SubtitleFlag
import org.njarasoa.fijerena.core.ui.R

/** The flags of a subtitle track in words, joined for the Stats panel ("Forced · SDH"); "None" with no flag. */
@Composable
fun subtitleFlagsText(flags: List<SubtitleFlag>): String =
    if (flags.isEmpty()) {
        stringResource(R.string.player_stats_subtitle_flags_none)
    } else {
        flags.map { stringResource(subtitleFlagRes(it)) }.joinToString(" · ")
    }

private fun subtitleFlagRes(flag: SubtitleFlag): Int =
    when (flag) {
        SubtitleFlag.Default -> R.string.subtitle_flag_default
        SubtitleFlag.Forced -> R.string.subtitle_flag_forced
        SubtitleFlag.AutoSelect -> R.string.subtitle_flag_autoselect
        SubtitleFlag.Sdh -> R.string.subtitle_flag_sdh
        SubtitleFlag.Captions -> R.string.subtitle_flag_captions
        SubtitleFlag.Commentary -> R.string.subtitle_flag_commentary
        SubtitleFlag.Main -> R.string.subtitle_flag_main
        SubtitleFlag.Alternate -> R.string.subtitle_flag_alternate
        SubtitleFlag.Supplementary -> R.string.subtitle_flag_supplementary
    }
