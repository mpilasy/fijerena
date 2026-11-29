package org.njarasoa.fijerena.core.network.xtream.manager

import android.content.Context
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.njarasoa.fijerena.core.network.AccountManager
import org.njarasoa.fijerena.core.network.Result
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.provider.SettingsDatabase
import org.njarasoa.fijerena.core.network.resultOf
import org.njarasoa.fijerena.core.network.suspendResultOf
import org.njarasoa.fijerena.core.network.xmltv.EpgFileManager
import org.njarasoa.fijerena.core.network.xtream.db.XtreamDatabase
import org.njarasoa.fijerena.core.network.xtream.db.XtreamStreamEntity
import org.njarasoa.fijerena.core.player.api.XtreamApiService
import org.njarasoa.fijerena.core.player.api.XtreamPanelClock
import org.njarasoa.fijerena.core.player.diagnostics.Redact
import org.njarasoa.fijerena.core.player.model.XtreamAuthResponse

class XtreamSessionManager(
    private val context: Context,
    private val accountManager: AccountManager,
    private val onClearCache: suspend () -> Unit,
    private val streamOutputFormat: String = "m3u8",
    private val providerId: Long = 0L,
) {
    private companion object {
        const val TAG = "XtreamSession"
        const val LIVE_CHECK_TIMEOUT_MS = 10_000L
    }

    // The login answer of the session in use, for a caller that finds it already restored.
    private var sessionAuth: XtreamAuthResponse? = null

    // The last failed restore: when, and why.
    private var lastRestoreFailure: Pair<Long, Exception>? = null

    // Restores that failed in a row since the last success: the wait before the next one doubles.
    private var restoreFailuresInARow = 0

    var apiService: XtreamApiService? = null
        private set

    /**
     * The panel's wall clock as its last login answer gave it ([XtreamPanelClock.from]); catch-up
     * URLs are written in it. Set with [apiService], so it always belongs to the session in use.
     */
    @Volatile
    var panelClock: XtreamPanelClock = XtreamPanelClock.UTC
        private set

    // Guards every method that reads, then replaces apiService. Without it, two callers of
    // connect() at once (AppContainer's first connect and a screen's CategoryViewModel.connect())
    // each built and authenticated an XtreamApiService, and the second closed the first one's
    // client mid-request ("executor rejected"). With it, the second caller waits and reuses the
    // session.
    private val sessionMutex = Mutex()

    suspend fun login(
        url: String,
        username: String,
        password: String,
        rememberMe: Boolean,
    ): Result<XtreamAuthResponse> =
        withContext(Dispatchers.IO) {
            sessionMutex.withLock {
                suspendResultOf {
                    var serviceAssigned = false
                    val service = XtreamApiService(url, username, password, streamOutputFormat)
                    try {
                        val authResponse = service.authenticate()

                        if (authResponse.userInfo.auth != 1) {
                            throw Exception("Authentication failed: Invalid credentials")
                        }

                        if (authResponse.userInfo.status != "Active") {
                            throw Exception("Account is not active: ${authResponse.userInfo.status}")
                        }

                        accountManager.saveCredentials(url, username, password, authResponse, rememberMe)

                        // Closes the service it replaces, so its HttpClient (own Dispatcher and
                        // ConnectionPool, see XtreamApiService) does not leak.
                        replaceApiService(service, authResponse)
                        serviceAssigned = true

                        // One automatic XMLTV guide source, while the account has live channels
                        reconcileAutoXmltvSource(service, url)

                        authResponse
                    } finally {
                        if (!serviceAssigned) {
                            service.close()
                        }
                    }
                }
            }
        }

    suspend fun restoreSession(): Result<XtreamAuthResponse> =
        withContext(Dispatchers.IO) {
            sessionMutex.withLock {
                suspendResultOf {
                    // Restored by the caller this one waited behind: that session, not another login.
                    val restored = sessionAuth
                    if (apiService != null && restored != null) return@suspendResultOf restored
                    lastRestoreFailure?.let { (at, failure) ->
                        if (SystemClock.elapsedRealtime() - at < restoreRetryAfterMs(restoreFailuresInARow)) throw failure
                    }

                    val credentials =
                        accountManager.getCredentials()
                            ?: throw Exception("No stored credentials found")

                    // Empty, not only missing: a credentials file reset after a lost Keystore key
                    // seeds an empty password, and logging in with it just earns a server error
                    // that says nothing about why. See the rock solid stability resilience plan → F-28.
                    val password =
                        credentials.password?.takeIf { it.isNotEmpty() }
                            ?: throw Exception("Password not stored. Please login again.")

                    var serviceAssigned = false
                    val service = XtreamApiService(credentials.url, credentials.username, password, streamOutputFormat)
                    try {
                        Log.d(TAG, "Attempting to authenticate with ${Redact.text(credentials.url)}")
                        val authResponse =
                            try {
                                service.authenticate()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.e(TAG, Redact.text("Authentication failed for ${credentials.url}\n${Log.getStackTraceString(e)}"))
                                lastRestoreFailure = SystemClock.elapsedRealtime() to e
                                restoreFailuresInARow++
                                throw e
                            }

                        if (authResponse.userInfo.auth != 1) {
                            accountManager.clearCredentials()
                            throw Exception("Stored credentials are invalid")
                        }

                        if (authResponse.userInfo.status != "Active") {
                            accountManager.clearCredentials()
                            throw Exception("Account is not active: ${authResponse.userInfo.status}")
                        }

                        accountManager.saveCredentials(
                            credentials.url,
                            credentials.username,
                            password,
                            authResponse,
                            rememberMe = true,
                        )

                        replaceApiService(service, authResponse)
                        serviceAssigned = true

                        // One automatic XMLTV guide source, while the account has live channels
                        reconcileAutoXmltvSource(service, credentials.url)

                        authResponse
                    } finally {
                        if (!serviceAssigned) {
                            service.close()
                        }
                    }
                }
            }
        }

    /** Changes the provider URL and keeps the login: signs in again and clears the cached data. */
    suspend fun updateProviderUrl(newUrl: String): Result<XtreamAuthResponse> =
        withContext(Dispatchers.IO) {
            sessionMutex.withLock {
                suspendResultOf {
                    val credentials =
                        accountManager.getCredentials()
                            ?: throw Exception("No stored credentials found")

                    val password =
                        credentials.password
                            ?: throw Exception("Password not stored. Please login again.")

                    accountManager.updateUrl(newUrl)

                    var serviceAssigned = false
                    val service = XtreamApiService(newUrl, credentials.username, password, streamOutputFormat)
                    try {
                        val authResponse = service.authenticate()

                        if (authResponse.userInfo.auth != 1) {
                            throw Exception("Authentication failed with new URL")
                        }

                        if (authResponse.userInfo.status != "Active") {
                            throw Exception("Account is not active: ${authResponse.userInfo.status}")
                        }

                        accountManager.saveCredentials(
                            newUrl,
                            credentials.username,
                            password,
                            authResponse,
                            rememberMe = true,
                        )

                        // Clear all cached data since it's from the old provider
                        onClearCache()

                        replaceApiService(service, authResponse)
                        serviceAssigned = true

                        // One automatic XMLTV guide source, carried over from the old server
                        reconcileAutoXmltvSource(service, newUrl, previousUrl = credentials.url)

                        authResponse
                    } finally {
                        if (!serviceAssigned) {
                            service.close()
                        }
                    }
                }
            }
        }

    /**
     * Keeps this source's automatic XMLTV guide source (`<server>/xmltv.php`, the login added only
     * when it is downloaded) in line with the login: duplicates removed, added only when the
     * account has live channels and removed when it has none; disabled while the source's
     * "Provides a guide" is off. See [AutoXmltvSources].
     */
    private suspend fun reconcileAutoXmltvSource(
        service: XtreamApiService,
        baseUrl: String,
        previousUrl: String? = null,
    ) {
        // EPG sources belong to a provider - without a real provider id there is nothing to attach to.
        if (providerId > 0) {
            try {
                // "Provides a guide" off: the automatic source stays disabled and is never added (no
                // live check needed, so it is never deleted for that either).
                val providesGuide = ProviderRepository(context).getProviderSettings(providerId).providesGuideOn
                val needsRefresh =
                    AutoXmltvSources.reconcile(
                        sourceDao = SettingsDatabase.getInstance(context).epgSourceDao(),
                        deleteIndexRows = AutoXmltvSources.indexRowsDeleter(context),
                        providerId = providerId,
                        providerUrl = baseUrl,
                        hasLiveChannels = if (providesGuide) hasLiveChannels(service) else null,
                        previousProviderUrl = previousUrl,
                        providesGuide = providesGuide,
                    )
                if (needsRefresh) {
                    // Added or rewritten: fetch its guide now rather than at the next scheduled run.
                    EpgFileManager.getInstance(context).refreshOutdatedSources(providerId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, Redact.text("Failed to update the automatic XMLTV source\n${Log.getStackTraceString(e)}"))
            }
        }
    }

    /**
     * Whether the account has live channels: yes when the catalogue already holds some; otherwise
     * asks the server for its live categories (one small request, an empty list meaning none).
     * Null when that request fails or takes too long — then nothing is added or removed.
     */
    private suspend fun hasLiveChannels(service: XtreamApiService): Boolean? {
        val cached = XtreamDatabase.getInstance(context).streamDao().hasStreams(providerId, XtreamStreamEntity.TYPE_LIVE)
        val result =
            if (cached) {
                true
            } else {
                try {
                    withTimeoutOrNull(LIVE_CHECK_TIMEOUT_MS) { service.getCategories().isNotEmpty() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, Redact.text("Live categories check failed: ${e.message}"))
                    null
                }
            }
        return result
    }

    suspend fun reinitialize(
        url: String,
        username: String,
        password: String,
    ): Result<XtreamAuthResponse> =
        withContext(Dispatchers.IO) {
            sessionMutex.withLock {
                suspendResultOf {
                    var serviceAssigned = false
                    val service = XtreamApiService(url, username, password, streamOutputFormat)
                    try {
                        val authResponse = service.authenticate()

                        if (authResponse.userInfo.auth != 1) {
                            throw Exception("Authentication failed: Invalid credentials")
                        }

                        if (authResponse.userInfo.status != "Active") {
                            throw Exception("Account is not active: ${authResponse.userInfo.status}")
                        }

                        replaceApiService(service, authResponse)
                        serviceAssigned = true
                        authResponse
                    } finally {
                        if (!serviceAssigned) {
                            service.close()
                        }
                    }
                }
            }
        }

    fun isAuthenticated(): Boolean = apiService != null && accountManager.hasStoredCredentials()

    /**
     * Closes the network client only; unlike [logout], keeps the stored login and the catalogue.
     * For a provider put aside (another provider picked, a settings screen closed), not one logged
     * out of or deleted.
     */
    suspend fun disconnect() =
        withContext(Dispatchers.IO) {
            sessionMutex.withLock {
                replaceApiService(null)
            }
        }

    suspend fun logout(): Result<Unit> =
        withContext(Dispatchers.IO) {
            sessionMutex.withLock {
                resultOf {
                    accountManager.clearCredentials()
                    replaceApiService(null)
                    onClearCache()
                }
            }
        }

    /**
     * Swaps in [newService] and closes the one it replaces. `XtreamApiService` owns its Dispatcher
     * and ConnectionPool (see its constructor), so the close cannot affect other traffic; without
     * it, each login left the old HttpClient running. See the xtream concurrency fixes plan.
     *
     * Caller must hold [sessionMutex] (see there for the "executor rejected" race).
     */
    private fun replaceApiService(
        newService: XtreamApiService?,
        authResponse: XtreamAuthResponse? = null,
    ) {
        apiService?.close()
        panelClock = XtreamPanelClock.from(authResponse?.serverInfo)
        apiService = newService
        sessionAuth = authResponse.takeIf { newService != null }
        if (newService != null) {
            lastRestoreFailure = null
            restoreFailuresInARow = 0
        }
    }

    /**
     * Lets the next restore try at once, whatever the wait: for a Retry or Refresh the user asks
     * for. A failure after it still counts, so the waits go on growing for a source that stays down.
     */
    fun allowRetryNow() {
        lastRestoreFailure = null
    }

    fun getCurrentUrl(): String? = accountManager.getCredentials()?.url

    fun getCurrentUsername(): String? = accountManager.getCredentials()?.username

    fun getCurrentPassword(): String? = accountManager.getCredentials()?.password
}

// A restore that failed this recently is not tried again: the callers queued on the lock behind it
// get its failure instead of a fresh wait of their own (a server that doesn't answer costs each try
// OkHttp's 30 s connect timeout). The wait doubles with each failure in a row, up to
// RESTORE_RETRY_MAX_MS: a source that stays down was tried about every 45 s for as long as the app
// ran (each screen that opens it asks again).
private const val RESTORE_RETRY_AFTER_MS = 15_000L
private const val RESTORE_RETRY_MAX_MS = 5 * 60_000L

/**
 * The wait after [failuresInARow] failed restores before the next one: [RESTORE_RETRY_AFTER_MS]
 * after the first, then twice as long after each further one, at most [RESTORE_RETRY_MAX_MS].
 */
internal fun restoreRetryAfterMs(failuresInARow: Int): Long {
    val doublings = (failuresInARow - 1).coerceIn(0, 10)
    return (RESTORE_RETRY_AFTER_MS shl doublings).coerceAtMost(RESTORE_RETRY_MAX_MS)
}
