package org.njarasoa.fijerena.core.ui.sports

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.njarasoa.fijerena.core.network.AppSettings
import org.njarasoa.fijerena.core.network.sports.EpgGuideLookup
import org.njarasoa.fijerena.core.network.sports.GameChannel
import org.njarasoa.fijerena.core.network.sports.GameChannelMatcher
import org.njarasoa.fijerena.core.network.sports.SportsChannels
import java.io.File

/**
 * Debug builds only: the parity check of the channel index plan (Phase 1). It matches each game
 * of Home's saved Upcoming Games row both ways, on the channel index ([SportsChannels.source]) and
 * on every channel read at once ([SportsChannels.readAll], the old way), logs every difference and
 * the time each way took. Run it over adb:
 * `adb shell am broadcast -a org.njarasoa.fijerena.DEBUG_CHANNEL_INDEX -p <package>`, then
 * `adb logcat -s ChannelIndexParity`.
 */
class ChannelIndexParityReceiver : BroadcastReceiver() {
    private companion object {
        const val TAG = "ChannelIndexParity"
        const val ACTION = "org.njarasoa.fijerena.DEBUG_CHANNEL_INDEX"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val json = Json { ignoreUnknownKeys = true }
    }

    @Serializable
    private data class SavedRow(
        val games: List<UpcomingGame>,
    )

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION) return
        val app = context.applicationContext
        val pending = goAsync()
        scope.launch {
            try {
                run(app)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Parity check failed: ${e.message}", e)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun run(context: Context) {
        val profileId = AppSettings(context).activeProfileId
        val file = File(File(context.cacheDir, "upcoming_games"), "upcoming_" + profileId.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".json")
        val games = if (file.exists()) json.decodeFromString<SavedRow>(file.readText()).games.map { it.game } else emptyList()
        if (games.isEmpty()) {
            Log.i(TAG, "No saved Upcoming Games for this profile: open Home with followed teams first")
            return
        }
        val guide = EpgGuideLookup.load(context)

        val t0 = System.currentTimeMillis()
        val source = SportsChannels.source(context)
        val t1 = System.currentTimeMillis()
        val fromIndex = games.map { GameChannelMatcher(guide).match(it, source) }
        val t2 = System.currentTimeMillis()

        val channels = SportsChannels.readAll(context)
        val t3 = System.currentTimeMillis()
        val fromList = games.map { GameChannelMatcher(guide).match(it, channels) }
        val t4 = System.currentTimeMillis()
        SportsChannels.drop() // Lets the old way's index go.

        var differences = 0
        games.forEachIndexed { i, game ->
            val a = fromIndex[i]
            val b = fromList[i]
            if (a != b) {
                differences++
                Log.w(TAG, "DIFF ${game.id} ${game.home.name} v ${game.away?.name}: index ${summary(a)} / list ${summary(b)}")
            } else {
                Log.i(TAG, "same ${game.id}: ${a.size} channels")
            }
        }
        Log.i(
            TAG,
            "games=${games.size} differences=$differences channels=${channels.size} | index: fresh ${t1 - t0} ms, " +
                "match ${t2 - t1} ms | list: read ${t3 - t2} ms, match ${t4 - t3} ms",
        )
    }

    private fun summary(channels: List<GameChannel>) = channels.map { "${it.stream.providerId}/${it.stream.streamId} ${it.how}" }
}
