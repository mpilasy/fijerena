package org.njarasoa.fijerena.core.player.source

/**
 * Another login for a refused stream. A source can hold several logins on one panel (shared
 * logins); when the provider refuses a stream as [AccountBusy], the player asks this for the same
 * stream on another free login before waiting. A refusal with 403 or 405 asks it too
 * ([LoginRefusal]). `core:network` implements it (it holds the logins)
 * and sets [installed]; this module can't depend on that one. See
 * the shared logins plan → Phase 3.
 */
interface AlternateLogin {
    /**
     * The answer to a refusal: [url] is the same stream on another login, or null when there is
     * none. [othersFull] is true only when the panel answered that the other logins are full; false
     * when their status checks failed or no other login was asked.
     */
    data class Answer(
        val url: String?,
        val othersFull: Boolean,
    )

    /**
     * The same stream as [refusedUri] on another login of its source: a free one, else one whose
     * status the panel didn't give. No URL when there is none (no extra logins, all busy, not an
     * Xtream URL). Marks [refusedUri]'s login busy on this device, so it isn't offered again for a
     * while.
     */
    suspend fun next(refusedUri: String): Answer

    /** How many logins [uri]'s source has: 1 when it has no extra ones or isn't known. */
    fun loginCount(uri: String): Int

    companion object {
        @Volatile
        var installed: AlternateLogin? = null
    }
}
