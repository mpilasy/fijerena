package org.njarasoa.fijerena.core.network.xtream.db

import androidx.room.Dao
import androidx.room.Query

/** The `catalogue_image_prefix` steps of [CatalogueImageCompaction]; see [CatalogueImagePrefix]. */
@Dao
interface CatalogueImagePrefixDao : CatalogueImagePrefixQueries {
    @Query("SELECT * FROM catalogue_image_prefix WHERE providerId = :providerId")
    fun imagePrefixes(providerId: Long): List<CatalogueImagePrefixEntity>

    /** The next start takes the place of the old one; its rows are then rewritten. */
    @Query(
        "UPDATE catalogue_image_prefix SET prefix = nextPrefix, nextPrefix = NULL, pending = 1 " +
            "WHERE providerId = :providerId AND kind = :kind AND nextPrefix = :next",
    )
    fun finishImagePrefixChange(
        providerId: Long,
        kind: String,
        next: String,
    ): Int

    /** No row of [kind] holds [prefix] whole any more. */
    @Query(
        "UPDATE catalogue_image_prefix SET pending = 0 " +
            "WHERE providerId = :providerId AND kind = :kind AND prefix = :prefix AND nextPrefix IS NULL",
    )
    fun clearImagePrefixPending(
        providerId: Long,
        kind: String,
        prefix: String,
    ): Int
}
