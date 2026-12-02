package org.njarasoa.fijerena.core.network.xtream.db

import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlin.random.Random

/**
 * Stores the common start of a source's image addresses once (`catalogue_image_prefix`, v34), not in
 * each catalogue row. See the catalogue footprint plan, Phase 2.
 *
 * - **Kinds.** One start for each source and kind: `LIVE` and `VOD` (`xtream_streams.streamIcon` of
 *   that type), [KIND_COVER] and [KIND_BACKDROP] (`xtream_series.cover`, `.backdropPath`). Channel
 *   logos, film posters, show posters and backdrops come from different folders (on the TV
 *   emulator's catalogue, one start for each kind saves 35.6 MB, one for each source 21.2 MB).
 * - **Stored form.** A row holds [MARKER] (U+0001) at each place where its address held the start:
 *   `replace(address, prefix, MARKER)`. `replace(stored, MARKER, prefix)` gives the address back
 *   exactly, as an address never holds U+0001 ([encode] drops it). An address without the start is
 *   stored whole; a backdrop list (comma-separated) gets a marker for each address that has it.
 * - **Readers.** The DAO queries join the start back ([STREAM_COLUMNS], [SERIES_COLUMNS]): every
 *   entity and map they return has whole addresses, so mappers and screens do not change.
 *   Writers give whole addresses too: `insertAll` encodes them ([CatalogueImagePrefixQueries]).
 * - **Choice.** The start that saves the most bytes: of the starts that end with `/` (after the
 *   host), the one with the highest (count of addresses that hold it) × (length − 1), on a sample of
 *   [SAMPLE_SIZE] addresses ([choose]). It works for any server. A full sync offers its best start
 *   ([CatalogueImagePrefixQueries.offerImagePrefix]); the stored one stays while it saves at least
 *   3/4 of that ([worthChanging]), so a start changes only when the server moves its images.
 * - **Change.** A new start goes in `nextPrefix`. Rows are then written whole, and
 *   [CatalogueImageCompaction] writes the marked rows back whole before the new start takes the
 *   place of the old one. Each row reads right at each step.
 */
object CatalogueImagePrefix {
    const val MARKER = '\u0001'
    const val KIND_COVER = "COVER"
    const val KIND_BACKDROP = "BACKDROP"

    /** Addresses a choice looks at: the sample of a sync, or a first write's batch. */
    internal const val SAMPLE_SIZE = 1000

    /** A first write chooses a start only from a batch with at least this many addresses. */
    internal const val MIN_FIRST_BATCH = 50

    /** Shorter starts save too little: "http://a/" has 9 characters. */
    internal const val MIN_LENGTH = 8

    private const val MARKER_TEXT = MARKER.toString()

    // What the marker stands for in a row of :providerId of the kind that follows.
    private const val PREFIX_OF = "IFNULL((SELECT `prefix` FROM `catalogue_image_prefix` WHERE `providerId` = :providerId AND `kind` = "

    private const val STREAM_HEAD = "s.`streamId`, s.`providerId`, s.`type`, s.`num`, s.`name`, s.`streamType`, "
    private const val STREAM_TAIL =
        " AS `streamIcon`, s.`epgChannelId`, s.`added`, s.`categoryId`, s.`customSid`, s.`tvArchive`, " +
            "s.`directSource`, s.`tvArchiveDuration`, s.`contentHash`, s.`description`, s.`cast`, s.`director`, s.`genre`, " +
            "s.`releaseDate`, s.`rating`, s.`duration`, s.`youtubeTrailer`, s.`excluded`, s.`contentRating`, s.`tmdbId`, " +
            "s.`containerExtension`, s.`detailFetchedAt`, s.`posterPath`, s.`facts`, s.`allowed`, s.`serverItemId`"

    /**
     * Every column of `xtream_streams s`, as `s.*` gives them, with `streamIcon` whole. For a query
     * with `:providerId` and `:type` parameters: the start is looked up once for the query.
     */
    const val STREAM_COLUMNS =
        STREAM_HEAD + "replace(s.`streamIcon`, char(1), " + PREFIX_OF + ":type), ''))" + STREAM_TAIL

    /** As [STREAM_COLUMNS], for a query with no `:type`: the start of each row's own type. */
    const val STREAM_COLUMNS_ANY_TYPE =
        STREAM_HEAD + "replace(s.`streamIcon`, char(1), " + PREFIX_OF + "s.`type`), ''))" + STREAM_TAIL

    /** `streamIcon` whole, for a query of `xtream_streams s` with `:providerId` and `:type`. */
    const val STREAM_ICON = "replace(s.`streamIcon`, char(1), " + PREFIX_OF + ":type), ''))"

    /** `cover` whole, for a query of `xtream_series s` with `:providerId`. */
    const val SERIES_COVER = "replace(s.`cover`, char(1), " + PREFIX_OF + "'" + KIND_COVER + "'), ''))"

    /** Every column of `xtream_series s`, as `s.*` gives them, with `cover` and `backdropPath` whole. */
    const val SERIES_COLUMNS =
        "s.`seriesId`, s.`providerId`, s.`num`, s.`name`, " + SERIES_COVER + " AS `cover`, s.`plot`, s.`cast`, " +
            "s.`director`, s.`genre`, s.`releaseDate`, s.`lastModified`, s.`rating`, s.`rating5based`, s.`youtubeTrailer`, " +
            "s.`episodeRunTime`, s.`categoryId`, replace(s.`backdropPath`, char(1), " + PREFIX_OF + "'" + KIND_BACKDROP +
            "'), '')) AS `backdropPath`, s.`contentHash`, s.`excluded`, s.`contentRating`, s.`tmdbId`, " +
            "s.`detailFetchedAt`, s.`posterPath`, s.`facts`, s.`episodesFetchedAt`, s.`allowed`, s.`serverItemId`"

    /** [address] as a row stores it: [MARKER] in place of each [prefix]. */
    fun encode(
        address: String?,
        prefix: String?,
    ): String? {
        if (address == null) return null
        val clean = if (address.indexOf(MARKER) >= 0) address.replace(MARKER_TEXT, "") else address
        return if (prefix == null) clean else clean.replace(prefix, MARKER_TEXT)
    }

    /** The address a row stored as [stored] holds, as the DAO queries give it back. */
    fun decode(
        stored: String?,
        prefix: String?,
    ): String? = if (stored == null || prefix == null) stored else stored.replace(MARKER_TEXT, prefix)

    /** The bytes [prefix] saves on [values]: one marker in place of each copy. */
    fun saving(
        values: Collection<String>,
        prefix: String,
    ): Long = values.sumOf { count(it, prefix).toLong() } * (prefix.length - 1)

    /** The start that saves the most bytes on [values], or null when none saves anything. */
    fun choose(values: Collection<String>): String? {
        val copies = HashMap<String, Int>()
        for (value in values) {
            if (value.indexOf(MARKER) >= 0) continue
            for (start in starts(value)) copies[start] = (copies[start] ?: 0) + count(value, start)
        }
        return copies.entries
            .filter { it.key.length >= MIN_LENGTH }
            .maxWithOrNull(compareBy<Map.Entry<String, Int>>({ it.value.toLong() * (it.key.length - 1) }, { it.key.length }, { it.key }))
            ?.key
    }

    /** True when the stored start saves less than 3/4 of what the [best] one saves. */
    fun worthChanging(
        stored: Long,
        best: Long,
    ): Boolean = stored * 4 < best * 3

    /** The starts of each address in [value] that end with `/`, from the one after the host on. */
    private fun starts(value: String): Set<String> {
        val starts = HashSet<String>()
        for (address in value.split(',')) {
            val scheme = address.indexOf("://")
            var slash = address.indexOf('/', if (scheme >= 0) scheme + 3 else 0)
            while (slash >= 0) {
                starts += address.substring(0, slash + 1)
                slash = address.indexOf('/', slash + 1)
            }
        }
        return starts
    }

    /** Copies of [part] in [value] that [String.replace] replaces: no overlap. */
    private fun count(
        value: String,
        part: String,
    ): Int {
        var copies = 0
        var at = value.indexOf(part)
        while (at >= 0) {
            copies++
            at = value.indexOf(part, at + part.length)
        }
        return copies
    }

    /**
     * The start a write of [kind] uses: the stored one, none while a change runs, or for a kind
     * with no start yet one chosen from [addresses] (at least [MIN_FIRST_BATCH] of them) and saved
     * with [create], which gives back the row stored after it.
     */
    internal fun writePrefix(
        stored: CatalogueImagePrefixEntity?,
        addresses: () -> List<String>,
        create: (String) -> CatalogueImagePrefixEntity?,
    ): String? {
        val row =
            stored ?: addresses()
                .takeIf { it.size >= MIN_FIRST_BATCH }
                ?.let(::choose)
                ?.let(create)
        return row?.takeIf { it.nextPrefix == null }?.prefix
    }

    /**
     * A sample of the addresses a sync sees, [SAMPLE_SIZE] at most, each address with the same chance
     * (reservoir sampling, the same seed each time). Not thread-safe: one per sync loop.
     */
    class Sample {
        private val values = ArrayList<String>()
        private val random = Random(SEED)
        private var seen = 0

        fun add(value: String?) {
            if (value.isNullOrEmpty()) return
            seen++
            if (values.size < SAMPLE_SIZE) {
                values += value
            } else {
                val at = random.nextInt(seen)
                if (at < SAMPLE_SIZE) values[at] = value
            }
        }

        fun best(): String? = choose(values)

        fun saving(prefix: String): Long = saving(values, prefix)

        private companion object {
            const val SEED = 1L
        }
    }
}

/**
 * The `catalogue_image_prefix` queries the catalogue DAOs share: the start a write uses, and the
 * start a full sync offers. See [CatalogueImagePrefix].
 */
interface CatalogueImagePrefixQueries {
    @Query("SELECT * FROM catalogue_image_prefix WHERE providerId = :providerId AND kind = :kind")
    fun imagePrefix(
        providerId: Long,
        kind: String,
    ): CatalogueImagePrefixEntity?

    /** Saves [row] unless its kind has a start already; never replaces one, as rows use it. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertImagePrefix(row: CatalogueImagePrefixEntity): Long

    /** Asks for a change to [next], only while [prefix] is the stored start and no change runs. */
    @Query(
        "UPDATE catalogue_image_prefix SET nextPrefix = :next " +
            "WHERE providerId = :providerId AND kind = :kind AND prefix = :prefix AND nextPrefix IS NULL",
    )
    fun askImagePrefixChange(
        providerId: Long,
        kind: String,
        prefix: String,
        next: String,
    ): Int

    /**
     * Takes the best start of a full sync's [sample] for [kind]: saved when the kind has none (its
     * rows were written whole, so CatalogueImageCompaction rewrites them), asked for as the next
     * start when the stored one saves much less ([CatalogueImagePrefix.worthChanging]).
     */
    fun offerImagePrefix(
        providerId: Long,
        kind: String,
        sample: CatalogueImagePrefix.Sample,
    ) {
        val best = sample.best() ?: return
        val stored = imagePrefix(providerId, kind)
        when {
            stored == null -> {
                insertImagePrefix(CatalogueImagePrefixEntity(providerId, kind, best, pending = true))
            }

            stored.nextPrefix == null && best != stored.prefix &&
                CatalogueImagePrefix.worthChanging(sample.saving(stored.prefix), sample.saving(best)) -> {
                askImagePrefixChange(providerId, kind, stored.prefix, best)
            }
        }
    }

    /**
     * The start the rows of [kind] in [addresses] are written with; see
     * [CatalogueImagePrefix.writePrefix]. Call it in the write's transaction. [hasRows]: whether the
     * kind has rows already (written whole, so a new start marks them for rewriting).
     */
    fun writeImagePrefix(
        providerId: Long,
        kind: String,
        addresses: () -> List<String>,
        hasRows: () -> Boolean,
    ): String? =
        CatalogueImagePrefix.writePrefix(imagePrefix(providerId, kind), addresses) { prefix ->
            insertImagePrefix(CatalogueImagePrefixEntity(providerId, kind, prefix, pending = hasRows()))
            imagePrefix(providerId, kind)
        }
}
