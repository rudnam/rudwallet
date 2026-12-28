package com.rudnam.wallet.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.OutlinedButton as MaterialOutlinedButton

// Material's buttons with the design's corners and lines (docs/design): imported in place of
// Material's own, since a theme can't change a button's shape.

/** The main action: filled with the accent. */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) = MaterialButton(
    onClick, modifier, enabled, shape = MaterialTheme.shapes.small,
    colors = ButtonDefaults.buttonColors(containerColor = WalletTheme.colors.action, contentColor = WalletTheme.colors.onAction),
    contentPadding = contentPadding, content = content,
)

/** Any other action: outlined, in the text's colour. */
@Composable
fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) = MaterialOutlinedButton(
    onClick, modifier, enabled, shape = MaterialTheme.shapes.small,
    colors = ButtonDefaults.outlinedButtonColors(contentColor = WalletTheme.colors.text),
    border = BorderStroke(1.dp, WalletTheme.colors.edge), contentPadding = contentPadding, content = content,
)
