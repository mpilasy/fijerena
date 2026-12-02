package org.njarasoa.fijerena.core.network.xtream

import android.content.Context
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.provider.SourceLogins
import org.njarasoa.fijerena.core.player.api.XtreamApiService
import org.njarasoa.fijerena.core.player.api.XtreamStreamUrl
import org.njarasoa.fijerena.core.player.diagnostics.AppScopes
import org.njarasoa.fijerena.core.player.service.StreamingPlaybackService
import org.njarasoa.fijerena.core.player.source.AlternateLogin
import java.util.concurrent.ConcurrentHashMap

/**
 * Which of an Xtream source's logins a playback uses (shared logins, Phase 2), and another one
 * when the panel refuses it (Phase 3, as the player's [AlternateLogin]). A source with only its
 * main login costs nothing: no panel request, the URL as built. With extra logins, every login's
 * `player_api.php` is asked in parallel (3 s each) and the first free one is taken, preferring the
 * one this device is playing on now (a channel change replaces its own stream) and then the one it
 * used last. Nothing free: a login the panel didn't answer for and not refused lately ([guess]),
 * because some providers hide the status after the internet address changes. Else the main login.
 * Process-wide state, like the player's. See the shared logins plan.
 */
object XtreamLoginPicker : AlternateLogin {
    private const val CHECK_TIMEOUT_MS = 3_000L

    /** How long a refused login is skipped on this device: longer than panel-a's ~5 min lock (460). */
    const val BUSY_MS = 6 * 60_000L

    /** Picks remembered by URL, for [loginCount], [describe] and [next]; only the latest few. */
    private const val PICKS_KEPT = 16

    /**
     * How long a panel's answer about a login is reused by a new playback (Back, then play again).
     * Short: at home panel-a hands a busy login to the newest device instead of refusing it, so a
     * stale "free" could take another TV's stream.
     */
    private const val STATUS_TTL_MS = 5_000L

    /** Open services kept for the checks, so each reuses its connection; the latest few. */
    private const val SERVICES_KEPT = 8

    /** What the panel said about one login; [status] null when it didn't answer in time. */
    data class Candidate(
        val login: ProviderRepository.Login,
        val status: XtreamLoginCheck.Status?,
    )

    /**
     * What to do after a refusal: the [login] to try (null: wait), and [othersFull], true only
     * when the panel answered that every other login asked is active and full.
     */
    data class Refusal(
        val login: ProviderRepository.Login?,
        val othersFull: Boolean,
    )

    private data class Pick(
        val providerId: Long,
        val index: Int,
        val count: Int,
    )

    @Volatile
    private var appContext: Context? = null
    private val lastUsed = ConcurrentHashMap<Long, String>()
    private val busyUntil = ConcurrentHashMap<Pair<Long, String>, Long>()
    private val picks = java.util.Collections.synchronizedMap(LinkedHashMap<String, Pick>())
    private val statusCache = ConcurrentHashMap<Pair<Long, String>, Pair<Long, XtreamLoginCheck.Status>>()

    // Access-ordered: the service used least recently is the one evicted.
    private val services =
        java.util.Collections.synchronizedMap(LinkedHashMap<Triple<String, String, String>, XtreamApiService>(16, 0.75f, true))

    // Closes evicted services once any check still using them has ended.
    private val closeScope = AppScopes.create("XtreamLoginPicker.close", Dispatchers.IO)

    /** Called once at app start: from then on the player can switch logins on a refusal. */
    fun install(context: Context) {
        appContext = context.applicationContext
        AlternateLogin.installed = this
    }

    /**
     * The first free login among [candidates]: the one this device plays on now ([mine]; free when
     * the panel counts no more than its own stream), then [lastUsed], then list order (main first);
     * a login refused on this device lately ([busy]) only after every other. A login is free when
     * the panel says it is active and has a connection left; unknown counts count as free. Null
     * when none is.
     */
    fun choose(
        candidates: List<Candidate>,
        mine: String?,
        lastUsed: String?,
        busy: Set<String> = emptySet(),
    ): ProviderRepository.Login? {
        val ordered =
            candidates.sortedWith(
                compareBy(
                    { it.login.username in busy },
                    {
                        if (it.login.username == mine) {
                            0
                        } else if (it.login.username == lastUsed) {
                            1
                        } else {
                            2
                        }
                    },
                ),
            )
        return ordered
            .firstOrNull { candidate ->
                val status = candidate.status
                val active = status?.activeCons
                val max = status?.maxConnections
                val allowance = if (candidate.login.username == mine) 1 else 0
                status != null && status.active && (active == null || max == null || active < max + allowance)
            }?.login
    }

    /**
     * The first login among [candidates] that the panel didn't answer for (no answer in time, an
     * error such as a 404 page) and that wasn't refused lately ([busy]): [lastUsed] first, then list
     * order. A guess beats a wait. Null when there is none.
     */
    fun guess(
        candidates: List<Candidate>,
        lastUsed: String?,
        busy: Set<String> = emptySet(),
    ): ProviderRepository.Login? =
        candidates
            .filter { it.status == null && it.login.username !in busy }
            .sortedBy { it.login.username != lastUsed }
            .firstOrNull()
            ?.login

    /**
     * The login to try after the panel refused [refused]: never [refused] and never one refused
     * lately ([busy]); a free one first ([choose]), else one the panel didn't answer for ([guess]).
     * A login the panel answered as not active or full is never taken.
     */
    fun afterRefusal(
        candidates: List<Candidate>,
        refused: String,
        busy: Set<String> = emptySet(),
    ): Refusal {
        val others = candidates.filter { it.login.username != refused && it.login.username !in busy }
        val login = choose(others, null, null) ?: guess(others, null)
        val othersFull = login == null && others.isNotEmpty() && others.all { it.status?.active == true }
        return Refusal(login, othersFull)
    }

    /** [url] (built with the main login of source [providerId]) on the login this playback should use. */
    suspend fun forPlayback(
        providerId: Long,
        url: String,
    ): String {
        val repository = appContext?.let { ProviderRepository(it) }
        val entity = repository?.getProviderById(providerId)?.takeIf { it.type == "XTREAM" }
        val logins = entity?.let { withContext(Dispatchers.IO) { repository.getSourceLogins(it) } }
        val chosen =
            if (entity == null || logins == null || logins.extras.isEmpty()) {
                null
            } else {
                // A channel change or replay while this device plays on one of the source's
                // logins keeps it, unasked: it is this device's own stream, so nothing to check.
                val busy = busyUsernames(entity.id)
                playingLogin(entity.id, logins)
                    ?: statuses(entity, logins, skipBusy = false, useCache = true).let { candidates ->
                        choose(candidates, null, lastUsed[entity.id], busy) ?: guess(candidates, lastUsed[entity.id], busy)
                    }
            }
        val login = chosen ?: logins?.main
        val result = if (entity != null && login != null) swap(entity, logins, url, login) else url
        return result
    }

    override suspend fun next(refusedUri: String): AlternateLogin.Answer {
        val context = appContext
        val pick = picks[refusedUri]
        val refused = XtreamStreamUrl.username(refusedUri)
        var result = AlternateLogin.Answer(null, othersFull = false)
        if (context != null && pick != null && refused != null && pick.count > 1) {
            busyUntil[pick.providerId to refused] = System.currentTimeMillis() + BUSY_MS
            val repository = ProviderRepository(context)
            val entity = repository.getProviderById(pick.providerId)
            val logins = entity?.let { withContext(Dispatchers.IO) { repository.getSourceLogins(it) } }
            if (entity != null && logins != null) {
                val refusal = afterRefusal(statuses(entity, logins), refused, busyUsernames(entity.id))
                val url = refusal.login?.let { swap(entity, logins, refusedUri, it) }
                result = AlternateLogin.Answer(url, refusal.othersFull)
            }
        }
        return result
    }

    override fun loginCount(uri: String): Int = picks[uri]?.count ?: 1

    /** "Login 2 of 3" for a Nerd: [uri]'s login's place among its source's, or null. */
    fun describe(uri: String): Pair<Int, Int>? = picks[uri]?.takeIf { it.count > 1 }?.let { it.index + 1 to it.count }

    /** The logins of source [providerId] refused on this device within [BUSY_MS]. */
    private fun busyUsernames(providerId: Long): Set<String> {
        val now = System.currentTimeMillis()
        return busyUntil.filter { (key, until) -> key.first == providerId && until > now }.keys.mapTo(HashSet()) { it.second }
    }

    /**
     * The login of the stream this device plays now, when that stream is one this picker gave
     * source [providerId] and the login still has a password and isn't marked busy.
     */
    @androidx.annotation.OptIn(UnstableApi::class)
    private fun playingLogin(
        providerId: Long,
        logins: SourceLogins,
    ): ProviderRepository.Login? {
        val url =
            StreamingPlaybackService.nowPlaying.value?.let {
                StreamingPlaybackService
                    .getInstance()
                    ?.currentMetadata
                    ?.value
                    ?.streamUrl
            }
        val username = url?.takeIf { picks[it]?.providerId == providerId }?.let(XtreamStreamUrl::username)
        return username
            ?.takeIf { it !in busyUsernames(providerId) }
            ?.let { name -> logins.all.firstOrNull { it.username == name && it.password.isNotEmpty() } }
    }

    /**
     * Every login with a password, with what the panel says, in parallel. A refusal looking for
     * another login skips the ones marked busy and always asks afresh; a new playback ([skipBusy]
     * false) asks them all, since a login refused earlier may be free again ([choose] puts them
     * last), and may reuse an answer younger than [STATUS_TTL_MS] ([useCache]).
     */
    private suspend fun statuses(
        entity: ProviderEntity,
        logins: SourceLogins,
        skipBusy: Boolean = true,
        useCache: Boolean = false,
    ): List<Candidate> {
        val busy = if (skipBusy) busyUsernames(entity.id) else emptySet()
        val usable = logins.all.filter { it.password.isNotEmpty() && it.username !in busy }
        val now = System.currentTimeMillis()
        return coroutineScope {
            usable
                .map { login ->
                    async {
                        val key = entity.id to login.username
                        val cached = statusCache[key]?.takeIf { useCache && now - it.first < STATUS_TTL_MS }?.second
                        val status =
                            cached ?: withTimeoutOrNull(CHECK_TIMEOUT_MS) {
                                XtreamLoginCheck.status(service(entity.url, login)).getOrNull()
                            }
                        status?.let { statusCache[key] = System.currentTimeMillis() to it }
                        Candidate(login, status)
                    }
                }.awaitAll()
        }
    }

    /** An open service for [login] at [url], kept so the next check reuses its connection. */
    private fun service(
        url: String,
        login: ProviderRepository.Login,
    ): XtreamApiService =
        synchronized(services) {
            services.getOrPut(Triple(url, login.username, login.password)) { XtreamApiService(url, login.username, login.password) }.also {
                while (services.size > SERVICES_KEPT) services.remove(services.keys.first())?.let(::closeLater)
            }
        }

    /**
     * Closes [service] after [CHECK_TIMEOUT_MS]. A check in parallel may still use it: a source
     * with more logins than [SERVICES_KEPT] evicts a service whose call is in flight, and closing
     * it at once made that check fail as "no answer". Every check ends within the timeout.
     */
    private fun closeLater(service: XtreamApiService) {
        closeScope.launch {
            delay(CHECK_TIMEOUT_MS)
            service.close()
        }
    }

    /** [url] on [login], remembered as this device's pick for its source. */
    private fun swap(
        entity: ProviderEntity,
        logins: SourceLogins?,
        url: String,
        login: ProviderRepository.Login,
    ): String {
        val swapped = XtreamStreamUrl.withLogin(url, login.username, login.password) ?: url
        val all = logins?.all.orEmpty()
        lastUsed[entity.id] = login.username
        // Taken now: a cached "free" for it no longer holds.
        statusCache.remove(entity.id to login.username)
        synchronized(picks) {
            picks[swapped] = Pick(entity.id, all.indexOfFirst { it.username == login.username }.coerceAtLeast(0), all.size.coerceAtLeast(1))
            while (picks.size > PICKS_KEPT) picks.remove(picks.keys.first())
        }
        return swapped
    }
}
