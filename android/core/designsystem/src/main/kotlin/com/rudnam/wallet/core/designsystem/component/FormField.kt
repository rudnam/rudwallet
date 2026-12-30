package com.rudnam.wallet.core.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme

/**
 * A field to fill in, its [label] over it (part of the field, so TalkBack reads them as one and a
 * tap on it goes to the field). Takes what Material's OutlinedTextField does.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = false,
    minLines: Int = 1,
    textStyle: TextStyle = LocalTextStyle.current,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = WalletTheme.colors
    val source = remember { MutableInteractionSource() }
    val look = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface, disabledContainerColor = colors.surface, errorContainerColor = colors.surface,
        focusedBorderColor = colors.text, unfocusedBorderColor = colors.edge, disabledBorderColor = colors.border, errorBorderColor = colors.danger,
        focusedPlaceholderColor = colors.muted, unfocusedPlaceholderColor = colors.muted,
        focusedPrefixColor = colors.muted, unfocusedPrefixColor = colors.muted,
    )
    BasicTextField(
        value, onValueChange, modifier, enabled, readOnly,
        textStyle.copy(color = if (enabled) colors.text else colors.muted),
        keyboardOptions, keyboardActions, singleLine,
        minLines = minLines, visualTransformation = visualTransformation, interactionSource = source, cursorBrush = SolidColor(colors.text),
    ) { field ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            label?.let { ProvideTextStyle(MaterialTheme.typography.labelMedium.copy(color = colors.text), it) }
            Box(Modifier.fillMaxWidth(), propagateMinConstraints = true) {
                OutlinedTextFieldDefaults.DecorationBox(
                    value, field, enabled, singleLine, visualTransformation, source, isError,
                    placeholder = placeholder, leadingIcon = leadingIcon, trailingIcon = trailingIcon, prefix = prefix, suffix = suffix, supportingText = supportingText,
                    colors = look,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    container = { OutlinedTextFieldDefaults.Container(enabled, isError, source, colors = look, shape = MaterialTheme.shapes.small, focusedBorderThickness = 1.6.dp) },
                )
            }
        }
    }
}

/** A field filled in by choosing: what's chosen, and the rest in a menu under it. [choices] are DropdownMenuItems, which close it when done. */
@Composable
fun SelectField(
    value: String,
    label: String?,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    choices: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        FormField(
            value = value,
            onValueChange = {},
            readOnly = true,
            isError = isError,
            label = label?.let { { Text(it) } },
            leadingIcon = leadingIcon,
            trailingIcon = { LineIcon(WalletIcons.expand, contentDescription = null, size = 18.dp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Box(Modifier.matchParentSize().clickable(role = Role.Button) { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = WalletTheme.colors.raised, shape = MaterialTheme.shapes.small) { choices { open = false } }
    }
}
