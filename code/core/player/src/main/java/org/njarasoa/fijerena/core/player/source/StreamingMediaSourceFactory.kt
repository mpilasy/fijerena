package org.njarasoa.fijerena.core.player.source

import android.content.Context
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import org.njarasoa.fijerena.core.player.config.NetworkType
import org.njarasoa.fijerena.core.player.domain.PlaybackExtras
import org.njarasoa.fijerena.core.player.model.PlayerMetadata
import org.njarasoa.fijerena.core.player.network.CustomUserAgent
import org.njarasoa.fijerena.core.player.network.NetworkModule
import org.njarasoa.fijerena.core.player.network.NetworkMonitor

/**
 * Reuses one [DefaultMediaSourceFactory] against memory churn and binder exhaustion during fast
 * channel switching. The HTTP data source uses OkHttp (via [NetworkModule.streamingClientFor]), so
 * streaming shares the app's connection pool and DNS retry.
 */
@OptIn(UnstableApi::class)
class StreamingMediaSourceFactory(
    private val context: Context,
    /**
     * A live MPEG-TS connection of [MediaItem] dropped or ended: start the channel afresh
     * ([LiveDropDataSource]); loader thread.
     */
    private val onLiveDrop: (item: MediaItem, reason: String) -> Unit = { _, _ -> },
) {
    private val mediaSourceFactory = DefaultMediaSourceFactory(context)

    @Synchronized
    fun createMediaSource(
        streamUrl: String,
        headers: Map<String, String> = emptyMap(),
        isLive: Boolean = false,
        onRetry: (() -> Unit)? = null,
        transferListener: androidx.media3.datasource.TransferListener? = null,
        metadata: PlayerMetadata? = null,
    ): MediaSource {
        val subtitleConfigs =
            metadata?.sidecarSubtitles.orEmpty().map { sub ->
                MediaItem.SubtitleConfiguration
                    .Builder(sub.uri.toUri())
                    .setMimeType(sub.mimeType)
                    .setLanguage(sub.language)
                    .setLabel(sub.label)
                    .build()
            }
        val mediaItem =
            MediaItem
                .Builder()
                .setUri(streamUrl)
                .apply {
                    if (metadata != null) setMediaMetadata(metadata.toMediaMetadata())
                    if (subtitleConfigs.isNotEmpty()) setSubtitleConfigurations(subtitleConfigs)
                }.build()

        val allHeaders =
            buildMap {
                put(CustomUserAgent.HEADER, CustomUserAgent.current)
                putAll(headers)
            }

        // On mobile data, a plain-HTTP stream (not an HLS playlist or a catch-up programme) asks as
        // FFmpeg does, on a new connection (FilmRequest).
        val networkType = NetworkMonitor.currentNetworkType
        val isFilm =
            !isHls(streamUrl) &&
                metadata?.catchupLabel == null &&
                FilmRequest.appliesTo(streamUrl, cellular = networkType == NetworkType.CELLULAR)
        val callFactory =
            if (isFilm) {
                FilmRequest.calls(NetworkModule.streamCalls.wrap(NetworkModule.filmClient))
            } else {
                NetworkModule.streamCalls.wrap(NetworkModule.streamingClientFor(networkType))
            }
        val httpDataSourceFactory =
            OkHttpDataSource
                .Factory(callFactory)
                .setUserAgent(CustomUserAgent.current)
                .setDefaultRequestProperties(allHeaders)
                .setTransferListener(transferListener)

        // A live progressive stream (MPEG-TS) starts afresh when its connection drops. HLS loads
        // short pieces that Media3's error policy retries; a film resumes at its byte position.
        val upstreamFactory: DataSource.Factory =
            if (isLive && !isHls(streamUrl)) {
                DataSource.Factory { LiveDropDataSource(httpDataSourceFactory.createDataSource(), onDrop = { onLiveDrop(mediaItem, it) }) }
            } else {
                httpDataSourceFactory
            }

        // OkHttpDataSource only reads http(s)://; DefaultDataSource dispatches http(s)://,
        // file://, and content://, while SchemeDispatchDataSource routes custom schemes (smb://)
        // to the handler installed by core:network for both video streams and sidecar subtitles.
        val defaultFactory = DefaultDataSource.Factory(context, upstreamFactory)
        val dispatchingFactory =
            DataSource.Factory {
                SchemeDispatchDataSource(
                    defaultSource = defaultFactory.createDataSource(),
                    defaultTransferListener = transferListener,
                )
            }
        mediaSourceFactory.setDataSourceFactory(dispatchingFactory)

        val errorPolicy = AdaptiveLoadErrorPolicy(onRetry = onRetry)

        return mediaSourceFactory
            .setLoadErrorHandlingPolicy(errorPolicy)
            .createMediaSource(mediaItem)
    }

    private fun isHls(url: String): Boolean = url.substringBefore('?').substringBefore('#').endsWith(".m3u8", ignoreCase = true)

    private fun PlayerMetadata.toMediaMetadata(): MediaMetadata =
        MediaMetadata
            .Builder()
            .setTitle(title)
            .setDisplayTitle(showTitle ?: title)
            .setAlbumTitle(showTitle)
            .setSubtitle(episodeLabel)
            .setStation(channelName.ifEmpty { null })
            .setDescription(description)
            .setExtras(PlaybackExtras.toBundle(chapters, skipSegments))
            .build()
}
