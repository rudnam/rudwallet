package com.rudnam.wallet.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.rudnam.wallet.core.designsystem.component.FormField
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.WalletSettings

/** A field for an amount in the wallet's currency, its thousands marked as they're typed. [problem]: what's wrong with it, under it. */
@Composable
fun AmountField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    settings: WalletSettings,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    problem: String? = null,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
) = FormField(
    value = value,
    onValueChange = { onValueChange(it.take(20)) },
    modifier = modifier.fillMaxWidth(),
    label = { Text(label) },
    placeholder = placeholder?.let { { Text(it) } },
    prefix = { Text(rememberMoneyFormat(settings).symbol) },
    supportingText = problem?.let { { Text(it) } },
    isError = problem != null,
    singleLine = true,
    textStyle = MaterialTheme.typography.bodyLarge,
    visualTransformation = Thousands,
    keyboardOptions = KeyboardOptions(keyboardType = if (settings.currencyExponent == 0) KeyboardType.Number else KeyboardType.Decimal, imeAction = imeAction),
    keyboardActions = KeyboardActions(onDone = { onDone() }),
)

/** The same as the figure a sheet is about: large, with no box round it. */
@Composable
fun BigAmountField(value: String, onValueChange: (String) -> Unit, label: String, settings: WalletSettings, modifier: Modifier = Modifier, imeAction: ImeAction = ImeAction.Done) {
    val colors = WalletTheme.colors
    val style = MaterialTheme.typography.displayMedium.copy(color = colors.text)
    BasicTextField(
        value, { onValueChange(it.take(20)) },
        modifier.fillMaxWidth().semantics { contentDescription = label },
        textStyle = style,
        singleLine = true,
        visualTransformation = Thousands,
        keyboardOptions = KeyboardOptions(keyboardType = if (settings.currencyExponent == 0) KeyboardType.Number else KeyboardType.Decimal, imeAction = imeAction),
        cursorBrush = SolidColor(colors.text),
    ) { field ->
        Row {
            Text(rememberMoneyFormat(settings).symbol, style = style)
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Text("0", style = style, color = colors.muted.copy(alpha = 0.5f))
                field()
            }
        }
    }
}

/** "1200000" shown as "1,200,000" while the text itself stays plain; anything but a plain number is left as typed. */
internal object Thousands : VisualTransformation {
    private val plain = Regex("^\\d+(\\.\\d*)?$")

    override fun filter(text: AnnotatedString): TransformedText {
        if (!plain.matches(text.text)) return TransformedText(text, OffsetMapping.Identity)
        val whole = text.text.substringBefore('.').length
        // Marks before the digit at i: one for every three digits left to its right, counted from the start.
        fun marks(i: Int) = (whole - 1) / 3 - (whole - i.coerceAtMost(whole)) / 3
        val shown = buildString {
            text.text.forEachIndexed { i, c ->
                if (i in 1 until whole && (whole - i) % 3 == 0) append(',')
                append(c)
            }
        }
        return TransformedText(
            AnnotatedString(shown),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int = if (offset == 0) 0 else offset + marks(offset)

                // The furthest place in the text that's shown no later than here.
                override fun transformedToOriginal(offset: Int): Int = (text.length downTo 0).first { originalToTransformed(it) <= offset }
            },
        )
    }
}
