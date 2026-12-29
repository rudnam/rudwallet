package com.rudnam.wallet.core.designsystem.component

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import com.rudnam.wallet.core.designsystem.theme.WalletTheme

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
) = MaterialButton(
    onClick, modifier, enabled, shape = shape,
    colors = ButtonDefaults.buttonColors(containerColor = WalletTheme.colors.action, contentColor = WalletTheme.colors.onAction),
    contentPadding = contentPadding, content = content,
)

/** Any other action: white on the ground, a soft tint on a white group or sheet. */
@Composable
fun QuietButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) = MaterialButton(
    onClick, modifier, enabled, shape = CircleShape,
    colors = quiet(if (LocalOnGroup.current) WalletTheme.colors.sunken else WalletTheme.colors.surface),
    contentPadding = contentPadding, content = content,
)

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
