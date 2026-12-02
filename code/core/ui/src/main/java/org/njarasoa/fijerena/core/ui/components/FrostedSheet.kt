package org.njarasoa.fijerena.core.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetDefaults
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import org.njarasoa.fijerena.core.ui.theme.CinemaTheme

/**
 * Whether the sheets and the dialogs frost the screens behind them: only the live blur can, and
 * not over full-screen video.
 */
@Composable
@ReadOnlyComposable
fun sheetsFrost(): Boolean = LocalGlassFrost.current.liveFrosts(GlassOver.Content)

/**
 * Material's bottom sheet, its fill [containerColor] frosted over the screens behind it where the
 * live blur runs ([sheetsFrost]); elsewhere the plain sheet.
 *
 * The frost goes on a column inside the sheet, which holds the drag handle and the system bar
 * space too: the sheet's own modifier stays where the sheet ends its slide, so a frost there would
 * not move with the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FrostedModalBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    shape: Shape,
    containerColor: Color,
    scrimColor: Color,
    modifier: Modifier = Modifier,
    properties: ModalBottomSheetProperties = ModalBottomSheetDefaults.properties,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!sheetsFrost()) {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            sheetState = sheetState,
            shape = shape,
            containerColor = containerColor,
            scrimColor = scrimColor,
            properties = properties,
            content = content,
        )
        return
    }
    val insets = BottomSheetDefaults.windowInsets
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = shape,
        containerColor = CinemaTheme.colors.clear,
        contentColor = contentColorFor(containerColor),
        scrimColor = scrimColor,
        dragHandle = null,
        contentWindowInsets = { NoInsets },
        properties = properties,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .glassFill(shape, containerColor, GlassOver.Content)
                    .windowInsetsPadding(insets),
        ) {
            BottomSheetDefaults.DragHandle(modifier = Modifier.align(Alignment.CenterHorizontally))
            content()
        }
    }
}

private val NoInsets = WindowInsets(0)
