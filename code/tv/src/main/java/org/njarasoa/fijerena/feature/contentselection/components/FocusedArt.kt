package org.njarasoa.fijerena.feature.contentselection.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo

/** A focused Home card's art: [title] for a film or show (shown crisp), false for a channel's logo. */
internal data class HomeArt(
    val url: String,
    val title: Boolean,
)

/**
 * Gives [onArt] this card's art while the card has focus: when focus comes to it, and again when
 * its art changes while it keeps focus (a row read again on the way back to Home gives the card
 * that has focus new art, with no focus event). A card without art ([url] null or blank) gives
 * nothing, so the backdrop keeps the art it shows.
 */
internal fun Modifier.reportArtOnFocus(
    url: String?,
    title: Boolean,
    onArt: (HomeArt) -> Unit,
): Modifier = this then FocusedArtElement(url, title, onArt)

private class FocusedArtElement(
    val url: String?,
    val title: Boolean,
    val onArt: (HomeArt) -> Unit,
) : ModifierNodeElement<FocusedArtNode>() {
    override fun create() = FocusedArtNode(url, title, onArt)

    override fun update(node: FocusedArtNode) {
        node.update(url, title, onArt)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "reportArtOnFocus"
    }

    override fun equals(other: Any?): Boolean =
        other is FocusedArtElement && other.url == url && other.title == title && other.onArt === onArt

    override fun hashCode(): Int = ((url?.hashCode() ?: 0) * 31 + title.hashCode()) * 31 + onArt.hashCode()
}

private class FocusedArtNode(
    private var url: String?,
    private var title: Boolean,
    private var onArt: (HomeArt) -> Unit,
) : Modifier.Node(),
    FocusEventModifierNode {
    private var hasFocus = false

    override fun onFocusEvent(focusState: FocusState) {
        val gained = focusState.hasFocus && !hasFocus
        hasFocus = focusState.hasFocus
        if (gained) report()
    }

    fun update(
        url: String?,
        title: Boolean,
        onArt: (HomeArt) -> Unit,
    ) {
        val changed = url != this.url || title != this.title
        this.url = url
        this.title = title
        this.onArt = onArt
        if (changed) report()
    }

    private fun report() {
        val art = url
        if (hasFocus && !art.isNullOrBlank()) onArt(HomeArt(art, title))
    }
}
