package org.njarasoa.fijerena.core.network.xmltv.epgindex

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteStatement
import java.util.Locale

/**
 * Gives each airing of one import its text id (the guide database footprint plan, Phase 2): the
 * id of the same text when the guide source has it already, else a new text. A direct import
 * writes new texts into `epg_text`; a staged import into `epg_text_staging`, as a negative id that
 * the swap turns into a live one ([EpgProgrammeStagingEntity]). A staged import also uses the live
 * texts of its source, so a refresh adds only the texts that changed.
 *
 * Open one inside the transaction of a batch and [close] it at its end: the lookups then see the
 * texts the batch has added.
 */
internal class GuideTexts(
    sdb: SupportSQLiteDatabase,
    private val sourceId: Long,
    private val staging: Boolean,
) : AutoCloseable {
    private val findLive = sdb.compileStatement(find("epg_text"))
    private val findStaged = if (staging) sdb.compileStatement(find("epg_text_staging")) else null
    private val insert =
        sdb.compileStatement(
            "INSERT INTO ${if (staging) "epg_text_staging" else "epg_text"} " +
                "(source_id, hash, title, title_lowercase, description, category) VALUES (?, ?, ?, ?, ?, ?)",
        )

    /** The text id of an airing with these texts: a live id above 0, or a staging id below 0. */
    fun idOf(
        title: String,
        description: String?,
        category: String?,
    ): Long {
        val hash = hash(title, description, category)
        lookUp(findLive, hash, title, description, category).takeIf { it > 0 }?.let { return it }
        findStaged?.let { statement -> lookUp(statement, hash, title, description, category).takeIf { it > 0 }?.let { return -it } }
        insert.bindLong(1, sourceId)
        insert.bindLong(2, hash.toLong())
        insert.bindString(3, title)
        insert.bindString(4, title.lowercase(Locale.ROOT))
        insert.bindText(5, description)
        insert.bindText(6, category)
        val id = insert.executeInsert()
        insert.clearBindings()
        return if (staging) -id else id
    }

    private fun lookUp(
        statement: SupportSQLiteStatement,
        hash: Int,
        title: String,
        description: String?,
        category: String?,
    ): Long {
        statement.bindLong(1, sourceId)
        statement.bindLong(2, hash.toLong())
        statement.bindString(3, title)
        statement.bindText(4, description)
        statement.bindText(5, category)
        val id = statement.simpleQueryForLong()
        statement.clearBindings()
        return id
    }

    private fun SupportSQLiteStatement.bindText(
        index: Int,
        value: String?,
    ) = if (value == null) bindNull(index) else bindString(index, value)

    override fun close() {
        findLive.close()
        findStaged?.close()
        insert.close()
    }

    companion object {
        // 0 when there is no such text: a text id is never 0. idx_text_hash finds the candidates.
        private fun find(table: String) =
            "SELECT COALESCE((SELECT id FROM $table WHERE source_id = ? AND hash = ? AND title = ? " +
                "AND description IS ? AND category IS ? LIMIT 1), 0)"

        /** The lookup key of a text: equal texts have equal keys; different texts can have one too. */
        fun hash(
            title: String,
            description: String?,
            category: String?,
        ): Int = (31 * title.hashCode() + description.hashCode()) * 31 + category.hashCode()
    }
}

/**
 * The channel numbers of one import of guide source ([EpgChannelEntity.channelRef]). The numbers
 * the table already has for the source stay (a direct import writes over the live rows), and each
 * new channel id gets the next free number. An airing can name a channel that the file lists
 * after it, or not at all: [orphans] gives the numbers that airings used and no channel has, and
 * the import deletes those airings (no screen can show an airing with no channel row).
 */
internal class ChannelRefs(
    existing: List<ChannelRefRow>,
) {
    private val refs = HashMap<String, Int>(maxOf(16, existing.size * 2))
    private val withChannel = HashSet<Int>()
    private val usedByAirings = HashSet<Int>()
    private var next = 1

    init {
        for (row in existing) {
            refs[row.xmltvId] = row.channelRef
            withChannel += row.channelRef
            if (row.channelRef >= next) next = row.channelRef + 1
        }
    }

    /** The number of the channel [xmltvId], which the file lists. */
    fun ofChannel(xmltvId: String): Int = refOf(xmltvId).also { withChannel += it }

    /** The number of the channel [xmltvId] that an airing names. */
    fun ofAiring(xmltvId: String): Int = refOf(xmltvId).also { if (it !in withChannel) usedByAirings += it }

    /** The numbers that airings used and no channel of the source has. */
    fun orphans(): List<Int> = usedByAirings.filter { it !in withChannel }

    private fun refOf(xmltvId: String): Int = refs.getOrPut(xmltvId) { next++ }
}
