package org.njarasoa.fijerena.core.network.xtream

/**
 * A stream address with its login hidden, for the screen (Stats for Nerds): the user name and the
 * password of an Xtream path ("/live/user/pass/id.ts", "/movie/…", "/series/…", "/timeshift/…") and the
 * "username=" and "password=" query values become "•••".
 */
object StreamUrlMask {
    private const val MASK = "•••"
    private val PATH = Regex("""(/(?:live|movie|series|timeshift)/)[^/?#]+/[^/?#]+(?=/)""")
    private val QUERY = Regex("""([?&](?:username|password)=)[^&#]*""", RegexOption.IGNORE_CASE)

    fun of(url: String): String = url.replace(PATH, "$1$MASK/$MASK").replace(QUERY, "$1$MASK")
}
