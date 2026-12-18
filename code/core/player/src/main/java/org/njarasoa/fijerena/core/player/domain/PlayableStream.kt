package org.njarasoa.fijerena.core.player.domain

import org.njarasoa.fijerena.core.player.model.ServerSubtitle
import org.njarasoa.fijerena.core.player.model.SidecarSubtitle

data class PlayableStream(
    val uri: String,
    val headers: Map<String, String> = emptyMap(),
    val isLive: Boolean = false,
    val title: String = "",
    val mimeType: String? = null,
    /** The item's subtitle tracks as its server lists them (Jellyfin); empty for every other source. */
    val subtitleOptions: List<ServerSubtitle> = emptyList(),
    /** The place in [subtitleOptions] the stream was asked for, -1 for none. */
    val chosenSubtitle: Int = -1,
    /** Sidecar subtitle files beside a Local or SMB video file; attached as Media3 subtitle tracks. */
    val sidecarSubtitles: List<SidecarSubtitle> = emptyList(),
)
