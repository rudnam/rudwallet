package com.rudnam.wallet.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.RollingAmount
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures

/** A small amount with what it is over it (Income, Net), read out as one; its digits turn when it changes. Null: not known yet. */
@Composable
fun AmountFigure(
    label: String,
    amount: Long?,
    format: MoneyFormat,
    modifier: Modifier = Modifier,
    signed: Boolean = false,
    color: Color = WalletTheme.colors.text,
) {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted, maxLines = 1)
        val style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold).figures()
        if (amount == null) Text("–", style = style, color = color) else RollingAmount(amount, { format.money(it, signed) }, style, color = color)
    }
}
