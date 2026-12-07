package org.njarasoa.fijerena.core.player.model

import kotlinx.serialization.Serializable

/**
 * One subtitle track of an item as its server lists it (Jellyfin). The picker shows these when the
 * stream the player gets holds no subtitle track, because the server burned one in or sent none.
 */
@Serializable
data class ServerSubtitle(
    val label: String,
    val language: String? = null,
    val codec: String? = null,
)
