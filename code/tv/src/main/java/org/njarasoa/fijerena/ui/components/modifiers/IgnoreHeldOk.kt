package org.njarasoa.fijerena.ui.components.modifiers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

/**
 * For a menu that a held OK opens (a row's actions): the same press is still down when the menu
 * takes focus, so its repeats and its release reach the first action and would run it. This lets
 * the OK key pass only from a new press (repeat count 0); the repeats and the release of the press
 * that opened the menu are consumed. A menu opened by the Menu key has no such press: its first OK
 * is a new press and passes.
 */
@Composable
fun Modifier.ignoreHeldOk(): Modifier {
    val held = remember { HeldOk() }
    return onPreviewKeyEvent { event ->
        val isOk = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
        if (!isOk) return@onPreviewKeyEvent false
        held.consumes(event.type, event.nativeKeyEvent.repeatCount)
    }
}

/** State of [ignoreHeldOk]: true until a new OK press starts. */
internal class HeldOk {
    private var ignoring = true

    /** Whether an OK key event of [type] with [repeatCount] belongs to the opening press. */
    fun consumes(
        type: KeyEventType,
        repeatCount: Int,
    ): Boolean =
        when {
            type == KeyEventType.KeyDown && repeatCount == 0 -> {
                ignoring = false
                false
            }

            type == KeyEventType.KeyDown -> {
                ignoring
            }

            type == KeyEventType.KeyUp && ignoring -> {
                ignoring = false
                true
            }

            else -> {
                false
            }
        }
}
