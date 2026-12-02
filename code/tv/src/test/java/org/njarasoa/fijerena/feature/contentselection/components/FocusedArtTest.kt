package org.njarasoa.fijerena.feature.contentselection.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The art a Home card gives the backdrop: when focus comes to the card, and again when the card's
 * art changes while it keeps focus (the row read again on the way back to Home).
 */
@RunWith(RobolectricTestRunner::class)
class FocusedArtTest {
    @get:Rule
    val rule =
        androidx.compose.ui.test.junit4
            .createComposeRule()

    private val reported = mutableListOf<HomeArt>()
    private val first = FocusRequester()
    private val second = FocusRequester()
    private var firstUrl by mutableStateOf<String?>(GODFATHER)
    private var secondUrl by mutableStateOf<String?>(BREAKING_BAD)

    private fun setCards() {
        rule.setContent {
            Column {
                Box(
                    Modifier
                        .size(10.dp)
                        .reportArtOnFocus(firstUrl, title = true) { reported += it }
                        .focusRequester(first)
                        .focusable(),
                )
                Box(
                    Modifier
                        .size(10.dp)
                        .reportArtOnFocus(secondUrl, title = false) { reported += it }
                        .focusRequester(second)
                        .focusable(),
                )
            }
        }
    }

    @Test
    fun `focus on a card gives its art`() {
        setCards()
        rule.runOnIdle { first.requestFocus() }
        rule.runOnIdle { second.requestFocus() }

        rule.runOnIdle {
            assertEquals(listOf(HomeArt(GODFATHER, title = true), HomeArt(BREAKING_BAD, title = false)), reported)
        }
    }

    @Test
    fun `new art on the focused card gives the new art`() {
        setCards()
        rule.runOnIdle { first.requestFocus() }
        // The row is read again: the card that has focus now shows other art, with no focus event.
        rule.runOnIdle { firstUrl = BREAKING_BAD }

        rule.runOnIdle {
            assertEquals(listOf(HomeArt(GODFATHER, title = true), HomeArt(BREAKING_BAD, title = true)), reported)
        }
    }

    @Test
    fun `new art on a card without focus gives nothing`() {
        setCards()
        rule.runOnIdle { first.requestFocus() }
        rule.runOnIdle { secondUrl = GODFATHER }

        rule.runOnIdle { assertEquals(listOf(HomeArt(GODFATHER, title = true)), reported) }
    }

    @Test
    fun `a card without art gives nothing`() {
        firstUrl = null
        setCards()
        rule.runOnIdle { first.requestFocus() }
        rule.runOnIdle { firstUrl = " " }

        rule.runOnIdle { assertEquals(emptyList<HomeArt>(), reported) }
    }

    private companion object {
        const val GODFATHER = "https://example.org/godfather.jpg"
        const val BREAKING_BAD = "https://example.org/breaking-bad.jpg"
    }
}
