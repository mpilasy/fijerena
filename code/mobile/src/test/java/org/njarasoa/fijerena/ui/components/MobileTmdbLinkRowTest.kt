package org.njarasoa.fijerena.ui.components

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.ui.history.LocalNerd
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The Details tab's TMDB row: a link for every profile, "None" for a Nerd only when there is no TMDB id. */
@RunWith(RobolectricTestRunner::class)
class MobileTmdbLinkRowTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(
        tmdbId: String?,
        isShow: Boolean = false,
        nerd: Boolean = false,
    ) {
        rule.setContent { CompositionLocalProvider(LocalNerd provides nerd) { MobileTmdbLinkRow(tmdbId = tmdbId, isShow = isShow) } }
    }

    @Test
    fun aTapOpensTheFilmsTmdbPage() {
        show(tmdbId = "550")

        rule.onNodeWithText("themoviedb.org/movie/550", useUnmergedTree = true).assertExists()
        val opensTmdb =
            SemanticsMatcher("opens the TMDB page") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open the TMDB page"
            }
        rule.onNode(opensTmdb).performClick()

        val started = shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals("https://www.themoviedb.org/movie/550", started.dataString)
    }

    @Test
    fun aShowLinksToItsTvPage() {
        show(tmdbId = "1399", isShow = true)

        rule.onNodeWithText("themoviedb.org/tv/1399", useUnmergedTree = true).assertExists()
    }

    @Test
    fun withoutATmdbIdANerdSeesNone() {
        show(tmdbId = null, nerd = true)

        rule.onNodeWithText("None").assertExists()
    }

    @Test
    fun withoutATmdbIdOtherProfilesSeeNoRow() {
        show(tmdbId = null)

        rule.onAllNodesWithText("TMDB", substring = true).assertCountEquals(0)
    }
}
