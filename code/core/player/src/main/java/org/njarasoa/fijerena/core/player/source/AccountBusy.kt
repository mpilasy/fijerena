package org.njarasoa.fijerena.core.player.source

/**
 * HTTP statuses IPTV providers send when the account already has its maximum number of streams
 * open ("connection limit"). Retrying at once never helps: the slot frees only when the other
 * stream ends — and some providers (panel-a: 460) keep a stopped stream counted for about five
 * minutes when the next one comes from a different internet address (a phone on mobile data, a
 * device routed through a VPN), so switching devices is refused for that long.
 */
object AccountBusy {
    private val CODES = setOf(456, 458, 460, 511)

    fun isAccountBusy(httpStatus: Int?): Boolean = httpStatus in CODES

    /** How often a refused stream is tried again while the account is busy. */
    const val RETRY_INTERVAL_MS = 20_000L

    /** Longer than the ~5 minutes a provider can keep a stopped stream counted. */
    const val MAX_WAIT_MS = 6 * 60_000L

    /** Which text the refusal message uses. */
    enum class Message {
        /** A source with one login: the account streams on another device. */
        ACCOUNT,

        /** The panel answered that the other logins are full: all logins stream elsewhere. */
        ALL_LOGINS,

        /**
         * The panel gave no status for the other logins, or no other login was asked: the
         * provider refused the stream, which it can do after the internet address changes.
         */
        REFUSED,
    }

    /** The message for a refusal on a source with [logins] logins; [othersFull] from [AlternateLogin.Answer]. */
    fun message(
        logins: Int,
        othersFull: Boolean,
    ): Message =
        when {
            logins <= 1 -> Message.ACCOUNT
            othersFull -> Message.ALL_LOGINS
            else -> Message.REFUSED
        }
}

/**
 * The waiting period for one playback refused as [AccountBusy]. [next] is called on each refusal
 * and says whether to try again or give up. A refusal long after the last one (playback started
 * in between, then was refused again) starts a new waiting period.
 */
class AccountBusyWait {
    private var sinceMs = NONE
    private var lastMs = NONE

    sealed class Decision {
        data object RetryLater : Decision()

        data object GiveUp : Decision()
    }

    fun next(nowMs: Long): Decision {
        if (sinceMs == NONE || nowMs - lastMs > AccountBusy.RETRY_INTERVAL_MS * 3) sinceMs = nowMs
        lastMs = nowMs
        if (nowMs - sinceMs < AccountBusy.MAX_WAIT_MS) return Decision.RetryLater
        reset()
        return Decision.GiveUp
    }

    fun reset() {
        sinceMs = NONE
        lastMs = NONE
    }

    private companion object {
        const val NONE = Long.MIN_VALUE
    }
}

/**
 * What to do with [AlternateLogin.next]'s answer to a refusal once it arrives (it can take a few
 * seconds): play the other login's URL, wait on the refused one ([AccountBusyWait]), or drop the
 * answer because the playback it was asked for is gone (a new stream, Stop, the service released).
 */
object LoginSwitch {
    sealed class Decision {
        data class Switch(
            val url: String,
        ) : Decision()

        data object Wait : Decision()

        data object Drop : Decision()
    }

    fun decide(
        nextUrl: String?,
        askedSession: String,
        currentSession: String,
        refusedUrl: String,
        currentUrl: String,
        released: Boolean,
    ): Decision =
        when {
            released || askedSession != currentSession || refusedUrl != currentUrl -> Decision.Drop
            nextUrl == null -> Decision.Wait
            else -> Decision.Switch(nextUrl)
        }
}

/**
 * One playback's logins that the provider refused with [CODES] (403, 405: not an [AccountBusy]
 * code, but some providers refuse one login of a source this way and serve another). A source
 * with more than one login asks [AlternateLogin.next] once for each refused login. Each login is
 * tried at most once in a playback, so logins that all refuse cannot loop. A stream refused before
 * its first frame with no other login to try stops: trying the same login again does not help.
 * A stream that played, then was refused, gets the usual error handling. No [AccountBusyWait].
 */
class LoginRefusal {
    private val refused = HashSet<String>()

    /** What the player does after a refusal. */
    enum class Step {
        /** Ask [AlternateLogin.next] for another login. */
        ASK,

        /** Stop with the refused message, and no automatic retry. */
        STOP,

        /** Not a refusal for this class: the usual error handling. */
        USUAL,
    }

    /**
     * The step after [login] was refused with [httpStatus], on a source with [logins] logins.
     * [served]: the refused attempt showed its first frame. Records [login] as refused for this
     * playback.
     */
    fun next(
        httpStatus: Int,
        logins: Int,
        login: String?,
        served: Boolean,
    ): Step {
        if (httpStatus !in CODES) return Step.USUAL
        val fresh = logins > 1 && login != null && refused.add(login)
        return when {
            fresh && refused.size < logins -> Step.ASK
            served -> Step.USUAL
            else -> Step.STOP
        }
    }

    /** [url] (the other login's stream, of [login]) when this playback didn't refuse that login; else null. */
    fun accept(
        url: String?,
        login: String?,
    ): String? = url?.takeIf { login != null && login !in refused }

    /** True when this playback has a refusal from each of the source's [logins] logins (more than one). */
    fun refusedEvery(logins: Int): Boolean = logins > 1 && refused.size >= logins

    fun reset() {
        refused.clear()
    }

    companion object {
        val CODES = setOf(403, 405)
    }
}
