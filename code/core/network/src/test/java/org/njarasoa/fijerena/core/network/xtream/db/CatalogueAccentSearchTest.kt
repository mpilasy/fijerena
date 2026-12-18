package org.njarasoa.fijerena.core.network.xtream.db

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The catalogue search (SQLite FTS) finds a title with accents from a query without them, and the reverse. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CatalogueAccentSearchTest {
    private lateinit var db: XtreamDatabase

    @Before
    fun setUp() {
        db =
            Room
                .inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, XtreamDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        db.streamDao().insertAll(listOf(movie(1, "Amélie"), movie(2, "Ecole Buissonnière"), movie(3, "Zorro")))
    }

    @After
    fun tearDown() = db.close()

    private fun found(query: String): List<Int> {
        val streams = db.streamDao().searchByFts(P, VOD, query, true)
        return streams.map { it.streamId }.sorted()
    }

    @Test
    fun `a query without accents finds a title with accents`() = assertEquals(listOf(1), found("amelie*"))

    @Test
    fun `a query with accents finds a title without accents`() = assertEquals(listOf(2), found("école*"))

    private fun movie(
        id: Int,
        name: String,
    ) = XtreamStreamEntity(id, P, VOD, id, name, "movie", categoryId = "c")

    private companion object {
        const val P = 7L
        const val VOD = XtreamStreamEntity.TYPE_VOD
    }
}
