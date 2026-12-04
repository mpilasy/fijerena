package org.njarasoa.fijerena.core.ui.speedtest

import android.content.Context
import android.content.res.Resources
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.player.model.formatBitrate
import org.njarasoa.fijerena.core.player.network.NetworkModule
import org.njarasoa.fijerena.core.player.network.StreamConnection
import org.njarasoa.fijerena.core.player.network.StreamProbe
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.DialogAction
import org.njarasoa.fijerena.core.ui.deviceinfo.currentConnectionLabel
import org.njarasoa.fijerena.core.ui.history.LocalNerd
import java.util.Locale

/**
 * Device Info's internet speed test: downloads from Cloudflare's speed test server for
 * [MAX_DURATION_MS] at most, throws the bytes away, and reports the rates. Only when the user
 * starts it; Cloudflare sees the device's address, as any website does (PRIVACY.md).
 */
object InternetSpeedTest {
    const val MAX_DURATION_MS = 10_000L
    const val MAX_BYTES = 200L * 1024 * 1024
    const val MAX_BYTES_METERED = 50L * 1024 * 1024

    private const val URL = "https://speed.cloudflare.com/__down?bytes="
    private const val SAMPLE_MS = 250L
    private const val BUFFER_BYTES = 64 * 1024
    private const val PIECE_BYTES = 50L * 1000 * 1000

    data class Result(
        val rates: ThroughputSampler.Rates,
        val bytes: Long,
        val durationMs: Long,
        val firstByteMs: Long,
        /** The connection when the test started, as Device Info names it; null when unknown. */
        @param:StringRes val connection: Int? = null,
    )

    /** Downloads until the time or byte cap, calling [onProgress] with the last second's rate. */
    suspend fun measure(
        context: Context,
        onProgress: (bps: Long) -> Unit,
    ): kotlin.Result<Result> =
        withContext(Dispatchers.IO) {
            val maxBytes = if (isMetered(context)) MAX_BYTES_METERED else MAX_BYTES
            val connection = currentConnectionLabel(context)
            val buffer = ByteArray(BUFFER_BYTES)
            val sampler = ThroughputSampler()
            var firstByteMs = -1L
            var t0 = 0L
            var total = 0L
            var nextSample = SAMPLE_MS
            try {
                // Cloudflare refuses one download above about 50 MB (HTTP 403): pieces, one after the other.
                piece@ while (true) {
                    val size = minOf(PIECE_BYTES, maxBytes - total)
                    val call = NetworkModule.okHttpClient.newCall(Request.Builder().url(URL + size).build())
                    val started = SystemClock.elapsedRealtime()
                    try {
                        call.execute().use { response ->
                            val body = response.body
                            if (!response.isSuccessful ||
                                body == null
                            ) {
                                return@withContext kotlin.Result.failure(Exception("HTTP ${response.code}"))
                            }
                            if (firstByteMs < 0) {
                                firstByteMs = SystemClock.elapsedRealtime() - started
                                t0 = SystemClock.elapsedRealtime()
                                sampler.add(0, 0)
                            }
                            val source = body.byteStream()
                            while (true) {
                                ensureActive()
                                val n = source.read(buffer)
                                val now = SystemClock.elapsedRealtime() - t0
                                if (n > 0) total += n
                                if (now >= nextSample) {
                                    sampler.add(now, total)
                                    onProgress(sampler.currentBps())
                                    nextSample = now + SAMPLE_MS
                                }
                                if (now >= MAX_DURATION_MS || total >= maxBytes) {
                                    sampler.add(now, total)
                                    break@piece
                                }
                                if (n < 0) break
                            }
                        }
                    } catch (e: CancellationException) {
                        call.cancel()
                        throw e
                    }
                }
                kotlin.Result.success(Result(sampler.result(), total, sampler.durationMs, firstByteMs, connection))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                kotlin.Result.failure(e)
            }
        }

    /** True on mobile data and other metered connections: the test costs data there. */
    fun isMetered(context: Context): Boolean =
        try {
            context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true
        } catch (e: SecurityException) {
            false
        }
}

/** Where the speed test dialog is. */
sealed interface SpeedTestState {
    /** On a metered connection: waiting for the user to agree to the data the test uses. */
    data object Confirm : SpeedTestState

    data class Running(
        val bps: Long,
    ) : SpeedTestState

    data class Done(
        val result: InternetSpeedTest.Result,
    ) : SpeedTestState

    data class Failed(
        val detail: String,
    ) : SpeedTestState
}

/** Runs the test for the dialog; leaving the dialog cancels it (its scope ends). */
@Stable
class SpeedTestController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val streamTest: Boolean = false,
) {
    /** A Nerd Admin's: the last stream, downloaded four ways (StreamProbe), line by line. */
    var streamLines by mutableStateOf<List<String>>(emptyList())
        private set

    /** True once the user asked for the stream test. */
    var streamStarted by mutableStateOf(false)
        private set

    /** True when the user stopped the stream test before it ended. */
    var streamStopped by mutableStateOf(false)
        private set

    /** The stream test runs now: asked for, not stopped, not all ways reported. */
    val streamRunning: Boolean get() = streamStarted && !streamStopped && streamLines.size < StreamProbe.WAYS

    /** The stream test is on and a stream is known: the dialog offers it after the speed test. */
    val streamAvailable: Boolean get() = streamTest && StreamConnection.lastStreamUrl != null

    var state by mutableStateOf<SpeedTestState>(SpeedTestState.Running(0))
        private set

    private var job: Job? = null

    init {
        // On mobile data the test downloads up to 50 MB: it asks first.
        if (InternetSpeedTest.isMetered(context)) state = SpeedTestState.Confirm else start()
    }

    /** Starts the download (after the user agreed, when the connection is metered). */
    fun start() {
        state = SpeedTestState.Running(0)
        job =
            scope.launch {
                state =
                    InternetSpeedTest
                        .measure(context) { state = SpeedTestState.Running(it) }
                        .fold(
                            onSuccess = { SpeedTestState.Done(it) },
                            onFailure = { SpeedTestState.Failed(it.message ?: it.javaClass.simpleName) },
                        )
            }
    }

    /** Downloads the last stream four ways; asked for after the speed test, never before. */
    fun startStreamTest() {
        val url = StreamConnection.lastStreamUrl ?: return
        streamStarted = true
        streamStopped = false
        streamLines = emptyList()
        job =
            scope.launch {
                StreamProbe.run(StreamProbe.isCellular(context), url) { streamLines = streamLines + it }
            }
    }

    /** Ends the stream test; the lines so far stay. */
    fun stopStreamTest() {
        streamStopped = true
        job?.cancel()
    }

    fun stop() = job?.cancel()
}

/** A controller whose test starts at once, or after a confirmation on a metered connection. */
@Composable
fun rememberSpeedTestController(): SpeedTestController {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val nerd = LocalNerd.current
    return remember { SpeedTestController(context, scope, streamTest = nerd && AppSettings(context).isAdmin) }
}

/** What each app's dialog shows: its title, its lines (details for a Nerd), its one button. */
class SpeedTestDialogSpec(
    val title: String,
    val lines: List<String>,
    val details: List<String>,
    val button: DialogAction,
    /** The main button, when the dialog asks before it starts (null otherwise). */
    val main: DialogAction? = null,
)

/** The dialog for [controller]'s state; [onClose] closes it. Each app draws it with its own dialog. */
@Composable
fun speedTestDialogSpec(
    controller: SpeedTestController,
    onClose: () -> Unit,
): SpeedTestDialogSpec {
    val nerd = LocalNerd.current
    val title = stringResource(R.string.speed_test_title)
    return when (val state = controller.state) {
        is SpeedTestState.Confirm -> {
            SpeedTestDialogSpec(
                title,
                listOf(stringResource(R.string.speed_test_confirm_mobile, (InternetSpeedTest.MAX_BYTES_METERED / (1024 * 1024)).toInt())),
                emptyList(),
                DialogAction(stringResource(R.string.common_cancel), onClick = onClose),
                main = DialogAction(stringResource(R.string.speed_test_start), onClick = controller::start),
            )
        }

        is SpeedTestState.Running -> {
            SpeedTestDialogSpec(
                title,
                listOf(stringResource(R.string.speed_test_running_format, mbps(state.bps))),
                emptyList(),
                DialogAction(stringResource(R.string.speed_test_stop)) {
                    controller.stop()
                    onClose()
                },
            )
        }

        is SpeedTestState.Done -> {
            val r = state.result
            val line = resultLine(LocalResources.current, r)
            val details =
                if (!nerd) {
                    emptyList()
                } else {
                    listOf(
                        stringResource(
                            R.string.speed_test_details_format,
                            mbps(r.rates.slowestBps),
                            mbps(r.rates.fastestBps),
                            r.firstByteMs.toInt(),
                            (r.bytes / (1024 * 1024)).toInt(),
                            String.format(Locale.US, "%.1f", r.durationMs / 1000f),
                        ),
                    )
                }
            val close = DialogAction(stringResource(R.string.common_close), onClick = onClose)
            when {
                controller.streamStarted -> {
                    val done = controller.streamLines.size
                    val running =
                        if (controller.streamRunning) {
                            listOf(stringResource(R.string.speed_test_stream_running, done + 1, StreamProbe.WAYS))
                        } else {
                            emptyList()
                        }
                    val stream =
                        listOf(stringResource(R.string.speed_test_stream_title, StreamProbe.MAX_MS.toInt() / 1000)) +
                            controller.streamLines + running
                    val button =
                        if (controller.streamRunning) {
                            DialogAction(stringResource(R.string.speed_test_stop), onClick = controller::stopStreamTest)
                        } else {
                            close
                        }
                    SpeedTestDialogSpec(title, listOf(line), details + stream, button)
                }

                controller.streamAvailable -> {
                    SpeedTestDialogSpec(
                        title,
                        listOf(line),
                        details,
                        close,
                        main = DialogAction(stringResource(R.string.speed_test_stream_start), onClick = controller::startStreamTest),
                    )
                }

                else -> {
                    SpeedTestDialogSpec(title, listOf(line), details, close)
                }
            }
        }

        is SpeedTestState.Failed -> {
            SpeedTestDialogSpec(
                title,
                listOf(stringResource(R.string.speed_test_failed)),
                listOfNotNull(state.detail.takeIf { nerd }),
                DialogAction(stringResource(R.string.common_close), onClick = onClose),
            )
        }
    }
}

/** "Download: 177.3 Mbps on mobile data, enough for 4K." Without the connection when it is unknown. */
internal fun resultLine(
    resources: Resources,
    result: InternetSpeedTest.Result,
): String {
    val speed = mbps(result.rates.averageBps)
    val enough = resources.getString(enoughFor(result.rates.slowestBps))
    val on = connectionPhrase(result.connection)
    return if (on == null) {
        resources.getString(R.string.speed_test_result_format, speed, enough)
    } else {
        resources.getString(R.string.speed_test_result_on_format, speed, resources.getString(on), enough)
    }
}

/** "on Wi-Fi", "on mobile data"… for a Device Info connection label; null when not connected or unknown. */
@StringRes
internal fun connectionPhrase(
    @StringRes label: Int?,
): Int? =
    when (label) {
        R.string.device_info_transport_ethernet -> R.string.speed_test_on_ethernet
        R.string.device_info_transport_wifi -> R.string.speed_test_on_wifi
        R.string.device_info_transport_cellular -> R.string.speed_test_on_cellular
        R.string.device_info_transport_bluetooth -> R.string.speed_test_on_bluetooth
        R.string.device_info_transport_vpn -> R.string.speed_test_on_vpn
        R.string.device_info_transport_other -> R.string.speed_test_on_other
        else -> null
    }

/** "4K", "HD" or "SD only": what [bps] is enough for (see [SpeedVerdict]). */
private fun enoughFor(bps: Long): Int =
    when (SpeedVerdict.of(bps)) {
        SpeedVerdict.GOOD_FOR_4K -> R.string.speed_enough_4k
        SpeedVerdict.HD_ONLY -> R.string.speed_enough_hd
        SpeedVerdict.TOO_SLOW_FOR_HD -> R.string.speed_enough_sd
    }

// "…" before the first sample: formatBitrate says "Unknown" (not translated) for 0.
private fun mbps(bps: Long): String = if (bps <= 0) "…" else formatBitrate(bps.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
