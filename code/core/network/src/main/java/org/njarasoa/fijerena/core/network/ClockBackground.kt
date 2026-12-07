package org.njarasoa.fijerena.core.network

/**
 * Background style of the TV clock (`TvClockPlate` on every screen and the player's top-of-hour
 * clock). Stored per device in [AppSettings] under `clock_background`; [LIGHT] is the default.
 */
enum class ClockBackground(
    val key: String,
) {
    /** No plate behind the text: a 3-layer halo keeps it readable over bright artwork and video. */
    NONE("none"),

    /** 30 % translucent tint (`PanelFill.Veil`) with a 3-layer halo (default). */
    LIGHT("light"),

    /** 50 % translucent tint (`PanelFill.Dim`) with a 3-layer halo. */
    MEDIUM("medium"),

    /** Frosted glass plate (`GlassPanel`, plain glass over video). */
    GLASS("glass"),
    ;

    companion object {
        val DEFAULT: ClockBackground = LIGHT

        fun fromKey(key: String?): ClockBackground = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}
