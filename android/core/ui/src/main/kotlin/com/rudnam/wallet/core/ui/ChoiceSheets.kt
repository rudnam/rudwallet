package com.rudnam.wallet.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.Cta
import com.rudnam.wallet.core.designsystem.component.QuietCta
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.TitledSheet
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.Fund
import com.rudnam.wallet.core.model.Wallet

/** A change of category for one payment, or for its whole shop. */
@Composable
fun OneOrAllSheet(question: String, payee: String, onAnswer: (all: Boolean) -> Unit, onDismiss: () -> Unit) =
    TitledSheet(question, onDismiss, centered = true) { close -> OneOrAll(payee) { all -> close { onAnswer(all) } } }

@Composable
fun OneOrAll(payee: String, onAnswer: (all: Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Cta(stringResource(R.string.core_ui_all_from, payee), { onAnswer(true) })
        QuietCta(stringResource(R.string.core_ui_only_this_one), { onAnswer(false) })
    }
}

/** Which account, each with what's in it. */
@Composable
fun AccountSheet(title: String, wallet: Wallet, accounts: List<Account>, chosen: Long, onPick: (Long) -> Unit, onDismiss: () -> Unit) {
    val format = rememberMoneyFormat(wallet.settings)
    TitledSheet(title, onDismiss) { close ->
        Column(Modifier.bleed().selectableGroup()) {
            accounts.forEachIndexed { i, a ->
                if (i > 0) RowDivider(start = AccountRowInset + 4.dp)
                ChoiceRow(a.id == chosen, { close { onPick(a.id) } }) {
                    AccountMark(a)
                    Text(a.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(format.money(a.balance), style = MaterialTheme.typography.bodyMedium.figures(), color = WalletTheme.colors.muted)
                }
            }
        }
    }
}

/** Which of an investment account's funds, or none; or another one. */
@Composable
fun FundPickSheet(funds: List<Fund>, chosen: Long?, onPick: (Long?) -> Unit, onAdd: () -> Unit, onDismiss: () -> Unit) =
    TitledSheet(stringResource(R.string.core_ui_fund), onDismiss) { close ->
        Column(Modifier.bleed().selectableGroup()) {
            for (f in funds.map { it.id to it.name } + (null to stringResource(R.string.core_ui_no_fund))) {
                ChoiceRow(f.first == chosen, { close { onPick(f.first) } }) { Text(f.second, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                RowDivider(start = 20.dp)
            }
            ChoiceRow(false, { close(onAdd) }) { Text(stringResource(R.string.core_ui_add_fund), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall) }
        }
    }

/** Rows as wide as the sheet, past its margins. */
private fun Modifier.bleed() = layout { measurable, constraints ->
    val out = 20.dp.roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + out * 2, maxWidth = constraints.maxWidth + out * 2))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-out, 0) }
}

@Composable
private fun ChoiceRow(selected: Boolean, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val haptics = rememberHaptics()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 58.dp)
            .selectable(selected, role = Role.RadioButton) {
                haptics.select()
                onClick()
            }
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
        if (selected) LineIcon(WalletIcons.check, contentDescription = null, size = 20.dp, stroke = 2.2f)
    }
}
