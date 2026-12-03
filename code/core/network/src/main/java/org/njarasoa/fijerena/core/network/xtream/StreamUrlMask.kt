package org.njarasoa.fijerena.core.network.xtream

/**
 * A stream address with its password hidden, for the screen (Stats for Nerds): the password
 * segment of an Xtream path ("/live/user/pass/id.ts", "/movie/…", "/series/…", "/timeshift/…")
 * and a "password=" query value become "••••". The user name stays.
 */
object StreamUrlMask {
    private const val MASK = "••••"
    private val PATH = Regex("""(/(?:live|movie|series|timeshift)/[^/?#]+/)[^/?#]+(?=/)""")
    private val QUERY = Regex("""([?&]password=)[^&#]*""", RegexOption.IGNORE_CASE)

    fun of(url: String): String = url.replace(PATH, "$1$MASK").replace(QUERY, "$1$MASK")
}
