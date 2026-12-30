package com.rudnam.wallet.feature.wallet

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.IconRowInset
import com.rudnam.wallet.core.designsystem.component.ListLeadingGap
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.RollingAmount
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.AccountKind
import com.rudnam.wallet.core.ui.AccountMark
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.kindColor
import com.rudnam.wallet.core.ui.kindName

private val KindOrder = listOf(
    AccountKind.Bank,
    AccountKind.CreditCard,
    AccountKind.EMoney,
    AccountKind.Cash,
    AccountKind.Savings,
    AccountKind.Investment,
    AccountKind.Other,
)

/**
 * Accounts grouped by [AccountKind] in a hairline list, each row showing the summed balance.
 * Tapping a multi-account group expands its accounts underneath; tapping a single-account
 * group opens it directly.
 */
@Composable
internal fun GroupedAccountList(accounts: List<Account>, format: MoneyFormat, onOpen: (Account) -> Unit) {
    if (accounts.isEmpty()) return
    val byKind = remember(accounts) { accounts.groupBy { it.kind } }
    val groups = remember(byKind) { KindOrder.filter { byKind.containsKey(it) }.map { it to byKind.getValue(it) } }
    var expanded by remember { mutableStateOf(emptySet<AccountKind>()) }
    val colors = WalletTheme.colors
    val type = MaterialTheme.typography
    val listLabel = stringResource(R.string.feature_wallet_accounts)

    WalletPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().semantics { contentDescription = listLabel }) {
            groups.forEachIndexed { index, (kind, items) ->
                val multi = items.size > 1
                val isExpanded = multi && kind in expanded
                val total = items.sumOf { it.balance }
                val label = stringResource(kindName(kind))
                val spoken = "$label, ${format.money(total)}"
                val rotation by animateFloatAsState(if (isExpanded) 90f else 0f, label = "group-chevron")

                if (index > 0) RowDivider(start = IconRowInset)

                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .clickable {
                            if (!multi) onOpen(items.single())
                            else expanded = if (isExpanded) expanded - kind else expanded + kind
                        }
                        .padding(horizontal = PageMargin)
                        .clearAndSetSemantics {
                            contentDescription = spoken
                            role = Role.Button
                            if (multi) stateDescription = if (isExpanded) "Expanded" else "Collapsed"
                        },
                    horizontalArrangement = Arrangement.spacedBy(ListLeadingGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AccountMark(kindColor(kind), kind)
                    Row(
                        Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(label, style = type.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (multi) {
                            Text("· ${items.size}", style = type.bodySmall, color = colors.muted, maxLines = 1)
                        }
                    }
                    RollingAmount(total, format::money, type.titleSmall, name = "group-${kind.apiName}")
                    if (multi) {
                        LineIcon(
                            WalletIcons.chevron,
                            contentDescription = null,
                            modifier = Modifier.rotate(rotation),
                            tint = colors.muted,
                            size = 16.dp,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = isExpanded,
                    enter = expandVertically(WalletMotion.piece()) + fadeIn(WalletMotion.fadeIn()),
                    exit = shrinkVertically(WalletMotion.piece()) + fadeOut(WalletMotion.fadeOut()),
                ) {
                    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                        items.forEach { account ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpen(account) }
                                    .padding(start = IconRowInset, end = PageMargin, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AccountMark(account, size = 24.dp)
                                Text(account.name, Modifier.weight(1f), style = type.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(format.money(account.balance), style = type.bodyMedium.figures(), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
