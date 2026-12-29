package com.rudnam.wallet.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.theme.WalletTheme

/** A row of the details: its label in a column of its own, then the field, which starts in line with the others'. */
@Composable
fun DetailRow(label: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(DetailLabelWidth).padding(end = 8.dp), style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { content() }
    }
}

/** How wide the labels' column is. */
val DetailLabelWidth = 92.dp

/** Typing in a [DetailRow], without a box of its own; [name] is for TalkBack. */
@Composable
fun InlineField(value: String, onChange: (String) -> Unit, name: String, hint: String, keyboard: KeyboardOptions, enabled: Boolean = true, onDone: (() -> Unit)? = null) {
    val colors = WalletTheme.colors
    if (value.isEmpty()) {
        Text(hint, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.bodyMedium, color = colors.muted.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    BasicTextField(
        value = value,
        onValueChange = onChange,
        enabled = enabled,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.text),
        cursorBrush = SolidColor(colors.action),
        keyboardOptions = keyboard,
        keyboardActions = if (onDone != null) KeyboardActions(onDone = { onDone() }) else KeyboardActions.Default,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = name },
    )
}
