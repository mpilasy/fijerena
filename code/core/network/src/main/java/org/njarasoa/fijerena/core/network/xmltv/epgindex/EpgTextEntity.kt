package org.njarasoa.fijerena.core.network.xmltv.epgindex

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * The title, description and category of airings, stored once per guide source (v21, the guide
 * database footprint plan, GD-Q4): each [EpgProgrammeEntity] names its text. [hash] is
 * [GuideTexts.hash] of the three; with [sourceId] it finds a text again (two texts can have the
 * same hash, so a lookup also compares the text). A text that no airing uses is deleted after a
 * refresh.
 */
@Entity(
    tableName = "epg_text",
    indices = [Index(value = ["source_id", "hash"], name = "idx_text_hash")],
)
data class EpgTextEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "source_id")
    val sourceId: Long,
    val hash: Int,
    val title: String,
    @ColumnInfo(name = "title_lowercase")
    val titleLowercase: String,
    val description: String? = null,
    val category: String? = null,
)

/** Mirrors [EpgTextEntity]: the texts that a staged refresh found and the live guide does not have. */
@Entity(
    tableName = "epg_text_staging",
    indices = [Index(value = ["source_id", "hash"], name = "idx_text_staging_hash")],
)
data class EpgTextStagingEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "source_id")
    val sourceId: Long,
    val hash: Int,
    val title: String,
    @ColumnInfo(name = "title_lowercase")
    val titleLowercase: String,
    val description: String? = null,
    val category: String? = null,
)

/**
 * The search index over the texts: one entry for each text, not for each airing. `matchinfo=fts3`
 * leaves out the `_docsize` table, which only `matchinfo` and ranking read; search uses neither.
 */
@Fts4(
    contentEntity = EpgTextEntity::class,
    tokenizer = FtsOptions.TOKENIZER_UNICODE61,
    matchInfo = FtsOptions.MatchInfo.FTS3,
)
@Entity(tableName = "epg_text_fts")
data class EpgTextFts(
    val title: String,
    val description: String?,
)
