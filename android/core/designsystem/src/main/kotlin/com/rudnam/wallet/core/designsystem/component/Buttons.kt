package com.rudnam.wallet.core.designsystem.component

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import kotlinx.coroutines.launch

// Material's buttons as the design's pills (docs/design): imported in place of
// Material's own, since a theme can't change a button's shape.

/** The main action: black. */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    shape: Shape = CircleShape,
    content: @Composable RowScope.() -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    MaterialButton(
    onClick, modifier.gives(press), enabled, shape = shape,
    colors = ButtonDefaults.buttonColors(containerColor = WalletTheme.colors.action, contentColor = WalletTheme.colors.onAction),
    contentPadding = contentPadding, interactionSource = press, content = content,
    )
}

/** Any other action: white on the ground, a soft tint on a white group or sheet. */
@Composable
fun QuietButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    MaterialButton(
    onClick, modifier.gives(press), enabled, shape = CircleShape,
    colors = quiet(if (LocalOnGroup.current) WalletTheme.colors.sunken else WalletTheme.colors.surface),
    contentPadding = contentPadding, interactionSource = press, content = content,
    )
}

@Composable
private fun quiet(color: Color) =
    ButtonDefaults.buttonColors(containerColor = color, contentColor = WalletTheme.colors.text, disabledContainerColor = color, disabledContentColor = WalletTheme.colors.muted)

/** A sheet from the bottom of the screen: white, so what's quiet in it is tinted. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    modifier: Modifier = Modifier,
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.modalWindowInsets },
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle(color = WalletTheme.colors.edge) },
    content: @Composable ColumnScope.() -> Unit,
) = CompositionLocalProvider(LocalOnGroup provides true) {
    ModalBottomSheet(
        onDismissRequest, modifier, sheetState, containerColor = WalletTheme.colors.surface, contentColor = WalletTheme.colors.text,
        contentWindowInsets = contentWindowInsets, dragHandle = dragHandle, content = content,
    )
}

/**
 * A sheet with a title. [content] closes it with what it's given: the sheet slides away first,
 * then what's passed along happens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TitledSheet(title: String, onDismiss: () -> Unit, centered: Boolean = false, content: @Composable ColumnScope.(close: (then: () -> Unit) -> Unit) -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    WalletSheet(onDismiss, sheet) {
        SheetContent(title, centered = centered) {
            content { then ->
                scope.launch { sheet.hide() }.invokeOnCompletion {
                    dismiss()
                    then()
                }
            }
        }
    }
}

/** A sheet's insides, apart from its window, so they can be drawn on their own (screenshots). */
@Composable
fun SheetContent(title: String, modifier: Modifier = Modifier, centered: Boolean = false, content: @Composable ColumnScope.() -> Unit) = CompositionLocalProvider(LocalOnGroup provides true) {
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            title,
            Modifier.fillMaxWidth().semantics { heading() },
            style = MaterialTheme.typography.titleLarge.copy(lineBreak = LineBreak.Heading),
            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        )
        content()
    }
}
