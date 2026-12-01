package org.njarasoa.fijerena.core.network.xtream.manager

import android.util.Log
import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import org.njarasoa.fijerena.core.network.HttpStatusException
import org.njarasoa.fijerena.core.network.isDiskFull
import org.njarasoa.fijerena.core.network.networkCause
import org.njarasoa.fijerena.core.player.diagnostics.CrashLog

private const val TAG = "XtreamContentManager"

/** How a catalogue list read ended ([readListOrByCategory]). */
internal sealed interface ListRead {
    /** The full list came back complete. */
    data object Full : ListRead

    /** The full list was cut off, then the list of each category in [categoryIds] came back complete. */
    data class ByCategory(
        val categoryIds: List<String>,
    ) : ListRead

    /**
     * The full list was cut off and the read by category did not complete. The items read are
     * kept; the caller deletes nothing and fails the sync with [failure].
     */
    data class Partial(
        val failure: Exception,
    ) : ListRead
}

/** A full list was cut off, and the read by category that followed failed: the cause says why. */
internal class CutOffListException(
    message: String,
    cause: Throwable,
) : Exception(message, cause)

/**
 * True when [e], the failure of a full list read after [itemsRead] items, is a cut-off list. The
 * rule: at least one item came before the failure, and the failure is a network failure that is
 * not a server's HTTP answer (an unexpected end of stream, a connection reset, a read timeout)
 * or a JSON error (the body stopped in the middle of the array). A refused login or an HTTP error
 * comes before any item, so it is never a cut-off list. A full disk is not one either.
 */
internal fun isCutOffList(
    e: Throwable,
    itemsRead: Int,
): Boolean {
    if (itemsRead == 0 || e.isDiskFull()) return false
    val network = e.networkCause()
    return if (network != null) {
        network !is ResponseException && network !is HttpStatusException
    } else {
        e is SerializationException
    }
}

/**
 * Reads the full list of [action] into [onItem]. When the server cuts the list off
 * ([isCutOffList]), the items read stay, and the list of each category from [categoryIds] is
 * read in turn, one at a time. An item read before is not given to [onItem] again ([isSeen]).
 * The read by category stops at the first category that fails.
 *
 * Some panels ignore `category_id` and send the full list for each category. When the first
 * category's list is complete, has an item of another category ([categoryOf] not blank and not
 * that category), and has at least as many different items as the cut-off full list gave, it is
 * the full list: the read stops there with [ListRead.Full]. So such a panel does not send the full
 * list once for each category. A smaller list is not the full list: a panel that gives items
 * more than one category filters by a second category, and the item keeps its first category.
 * Then the read by category goes on.
 *
 * @param readList reads the list of one category, or the full list for a null category
 */
internal suspend fun <T> readListOrByCategory(
    action: String,
    readList: suspend (categoryId: String?, onItem: suspend (T) -> Unit) -> Unit,
    categoryIds: suspend () -> List<String>,
    isSeen: (T) -> Boolean,
    idOf: (T) -> Int,
    categoryOf: (T) -> String?,
    onItem: suspend (T) -> Unit,
): ListRead {
    var itemsRead = 0
    val cut =
        try {
            readList(null) {
                itemsRead++
                onItem(it)
            }
            return ListRead.Full
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isCutOffList(e, itemsRead)) throw e
            e
        }
    Log.w(TAG, "$action: the list was cut off after $itemsRead items (${cut.message}), reading it by category", cut)
    val ids =
        try {
            categoryIds()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val failure = CutOffListException("$action cut off after $itemsRead items; the category list failed: ${e.message}", e)
            return partial(action, failure.apply { addSuppressed(cut) })
        }
    if (ids.isEmpty()) return partial(action, cut)
    var otherCategory = false
    val firstIds = HashSet<Int>()
    ids.forEachIndexed { index, id ->
        try {
            readList(id) {
                if (index == 0) {
                    firstIds += idOf(it)
                    if (!categoryOf(it).isNullOrBlank() && categoryOf(it) != id) otherCategory = true
                }
                if (!isSeen(it)) onItem(it)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val ignores = if (otherCategory) " (items of other categories)" else ""
            val failure =
                CutOffListException(
                    "$action cut off after $itemsRead items; by category, category $id (${index + 1} of ${ids.size}) " +
                        "failed$ignores: ${e.message}",
                    e,
                )
            return partial(action, failure.apply { addSuppressed(cut) })
        }
        if (index == 0 && otherCategory) {
            if (firstIds.size >= itemsRead) {
                val message =
                    "$action cut off after $itemsRead items; panel ignores category_id, " +
                        "its first category list (${firstIds.size} items) was the full list"
                Log.w(TAG, message)
                CrashLog.note("catalogue sync: $action panel ignores category_id", message)
                return ListRead.Full
            }
            Log.w(
                TAG,
                "$action: category $id has items of other categories but only ${firstIds.size} of $itemsRead items, " +
                    "so it is not the full list (items with more than one category); reading on by category",
            )
        }
    }
    val message = "$action cut off after $itemsRead items; fetched by category, all ${ids.size} categories complete"
    Log.w(TAG, message)
    CrashLog.note("catalogue sync: $action fetched by category", message)
    return ListRead.ByCategory(ids)
}

private fun partial(
    action: String,
    failure: Exception,
): ListRead.Partial {
    Log.w(TAG, "$action: the read by category did not complete, nothing is deleted", failure)
    CrashLog.note("catalogue sync: $action cut off", failure.message.orEmpty())
    return ListRead.Partial(failure)
}
