package org.njarasoa.fijerena.core.network.xtream.db

import androidx.room.Entity

/**
 * The common start of one kind of image address of a source (v34), stored once instead of in each
 * row. A row of that kind holds [CatalogueImagePrefix.MARKER] where the address held [prefix]; the
 * catalogue DAOs join the prefix back in their queries, so every reader gets the whole address. See
 * [CatalogueImagePrefix] and the catalogue footprint plan, Phase 2.
 */
@Entity(tableName = "catalogue_image_prefix", primaryKeys = ["providerId", "kind"])
data class CatalogueImagePrefixEntity(
    val providerId: Long,
    // LIVE or VOD (xtream_streams.streamIcon of that type), COVER or BACKDROP (xtream_series).
    val kind: String,
    // What the marker stands for in the rows of this kind now.
    val prefix: String,
    // A better start that a full sync found. While it is set, rows are written whole and
    // CatalogueImageCompaction writes the marked rows back whole; then it becomes [prefix].
    val nextPrefix: String? = null,
    // Rows of this kind can still hold [prefix] whole: CatalogueImageCompaction rewrites them.
    val pending: Boolean = false,
)
