package com.rudnam.wallet.core.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.theme.WalletTheme

/** The title over a group on a page, a heading for TalkBack; [trailing] sits at its end. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.padding(horizontal = 4.dp).padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        trailing?.invoke()
    }
}

/** The link at the end of a [SectionHeader] (All, Edit). Its touch area reaches past its text, which keeps to the header's margin. */
@Composable
fun HeaderLink(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** What TalkBack says, where [text] alone doesn't say all of what. */
    description: String = text,
) {
    Text(
        text,
        modifier.offset(x = 10.dp).semantics { contentDescription = description }.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 2.dp),
        style = MaterialTheme.typography.titleSmall,
        maxLines = 1,
    )
}

/** The name over a field in a form or sheet (Date, Colour, How often): smaller than a [SectionHeader]. */
@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier, color: Color = WalletTheme.colors.text) {
    Text(text, modifier, style = MaterialTheme.typography.labelMedium, color = color)
}
