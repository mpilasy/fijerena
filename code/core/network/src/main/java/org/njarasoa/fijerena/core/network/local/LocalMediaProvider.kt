package org.njarasoa.fijerena.core.network.local
import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.BaseM3uMediaProvider
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.MediaCategory
import org.njarasoa.fijerena.core.player.domain.MediaItem
import org.njarasoa.fijerena.core.player.domain.ProviderCapabilities

class LocalMediaProvider(
    override val providerId: Long,
    private val context: Context,
    private val config: LocalProviderConfig,
) : BaseM3uMediaProvider() {
    data class LocalProviderConfig(
        val rootPaths: List<String> = emptyList(),
        val m3uPath: String? = null,
    )

    override val capabilities =
        ProviderCapabilities(
            supportedContentTypes =
                buildSet {
                    add(ContentType.MOVIES)
                    if (config.m3uPath != null) add(ContentType.LIVE_TV)
                },
            supportsEpg = false,
            supportsSearch = true,
            supportsAuthentication = false,
            supportsProgressSync = false,
        )

    // Callers (CategoryViewModel.init through viewModelScope.launch) can be on Main, where the
    // ContentResolver reads and LocalFileScanner's directory walk would otherwise run.
    override suspend fun connect(): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val cats = mutableListOf<MediaCategory>()
                val its = mutableListOf<MediaItem>()

                if (config.m3uPath != null) {
                    val m3uUri = config.m3uPath.toUri()
                    val m3uData =
                        context.contentResolver
                            .openInputStream(m3uUri)
                            ?.bufferedReader()
                            ?.use { M3uParser.processEntries(it) }

                    if (m3uData != null) {
                        val (m3uCategories, m3uItems) = m3uData
                        cats.addAll(m3uCategories)
                        its.addAll(m3uItems)
                    }
                }

                for (rootPath in config.rootPaths) {
                    val rootUri = rootPath.toUri()
                    val (dirCategories, dirItems) = LocalFileScanner.scanDirectory(context, rootUri)
                    Log.i("LocalMediaProvider", "Scanned $rootPath: ${dirCategories.size} categories, ${dirItems.size} videos")
                    cats.addAll(dirCategories)
                    its.addAll(dirItems)
                }

                publish(cats.distinctBy { it.id }, its)
                Result.success(Unit)
            } catch (e: Exception) {
                // cancellation-ok: no suspension point in the try (blocking I/O)
                Result.failure(e)
            }
        }
}
