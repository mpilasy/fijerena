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

/**
 * [XtreamStreamDao.getLiveChannelRows] gives the live channels of one source in list order, with
 * the columns the sports matcher reads. It reads excluded channels too: the matcher hides them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LiveChannelRowsQueryTest {
    private lateinit var db: XtreamDatabase

    @Before
    fun setUp() {
        db =
            Room
                .inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, XtreamDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        db.streamDao().insertAll(
            listOf(
                stream(1, P, XtreamStreamEntity.TYPE_LIVE, num = 3, name = "Sky Sports", epgChannelId = "sky.uk"),
                stream(2, P, XtreamStreamEntity.TYPE_LIVE, num = 1, name = "BBC One", excluded = true),
                stream(3, P, XtreamStreamEntity.TYPE_VOD, num = 2, name = "A Film"),
                stream(4, OTHER, XtreamStreamEntity.TYPE_LIVE, num = 2, name = "Other Source"),
            ),
        )
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun readsTheLiveChannelsOfOneSourceInListOrder() {
        assertEquals(
            listOf(
                LiveChannelRow(P, 2, "BBC One", null, "c2", excluded = true),
                LiveChannelRow(P, 1, "Sky Sports", "sky.uk", "c1", excluded = false),
            ),
            db.streamDao().getLiveChannelRows(P),
        )
    }

    private fun stream(
        id: Int,
        providerId: Long,
        type: String,
        num: Int,
        name: String,
        epgChannelId: String? = null,
        excluded: Boolean = false,
    ) = XtreamStreamEntity(
        streamId = id,
        providerId = providerId,
        type = type,
        num = num,
        name = name,
        streamType = "live",
        streamIcon = "http://logo/$id.png",
        epgChannelId = epgChannelId,
        categoryId = "c$id",
        description = "A long description that the matcher does not read.",
        excluded = excluded,
    )

    private companion object {
        const val P = 7L
        const val OTHER = 8L
    }
}
