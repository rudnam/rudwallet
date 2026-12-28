package com.rudnam.wallet.core.ui

import com.rudnam.wallet.core.designsystem.component.RollingAmount
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.designsystem.theme.ink
import com.rudnam.wallet.core.designsystem.theme.mixedWith
import com.rudnam.wallet.core.designsystem.theme.parseHexColor
import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.AccountKind

/** How tall an account's card is on its own page (docs/design). */
val AccountCardHeight: Dp = 168.dp

/** How tall a card is in Home's pile: its name and balance on one line. */
val AccountCardFolded: Dp = 54.dp

/**
 * An account as a card in its own colour. In Home's pile it's folded to a line, its name and
 * balance ([open] false); on its own page it's a whole card, with its kind, and its balance large.
 * [balance] marks the balance, so the app can carry it from one to the other.
 */
@Composable
fun AccountCard(
    account: Account,
    format: MoneyFormat,
    modifier: Modifier = Modifier,
    open: Boolean = true,
    height: Dp = if (open) AccountCardHeight else AccountCardFolded,
    elevation: Dp = 0.dp,
    balance: Modifier = Modifier,
) {
    val colors = WalletTheme.colors
    val hue = parseHexColor(account.color) ?: colors.muted
    val ink = hue.ink()
    val spoken = stringResource(R.string.core_ui_account_card, account.name, format.money(account.balance))
    val shape = MaterialTheme.shapes.medium
    Surface(
        modifier = modifier.fillMaxWidth().height(height).clearAndSetSemantics { contentDescription = spoken },
        shape = shape,
        color = hue.mixedWith(Color.Black, colors.cardMix),
        contentColor = ink,
        shadowElevation = elevation,
        // The light along a card's top edge, which tells it from the one behind.
        border = BorderStroke(0.8.dp, Brush.verticalGradient(0f to Color.White.copy(alpha = 0.28f), 0.35f to Color.Transparent)),
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(Modifier.height(AccountCardFolded), verticalAlignment = Alignment.CenterVertically) {
                Text(account.name, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (open) {
                    val kind = stringResource(kindName(account.kind))
                    if (kind != account.name) Text(kind, style = MaterialTheme.typography.labelMedium, color = ink.copy(alpha = 0.8f), maxLines = 1)
                } else {
                    Text(format.money(account.balance), balance, style = MaterialTheme.typography.titleSmall.figures(), maxLines = 1)
                }
            }
            if (open) {
                Spacer(Modifier.weight(1f))
                RollingAmount(
                    account.balance, format::money, MaterialTheme.typography.headlineLarge.figures(),
                    Modifier.padding(bottom = 14.dp).then(balance), name = "account-${account.id}",
                )
            }
        }
    }
}

/** An account's card, tiny, beside its name on a record. */
@Composable
fun MiniCard(account: Account, modifier: Modifier = Modifier) {
    val colors = WalletTheme.colors
    val color = (parseHexColor(account.color) ?: colors.muted).mixedWith(Color.Black, colors.cardMix)
    Canvas(modifier.size(width = 14.dp, height = 10.dp)) {
        clipPath(Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(2.5.dp.toPx()))) }) {
            drawRect(color)
            drawRect(Color.White.copy(alpha = 0.35f), size = Size(size.width, 2.5.dp.toPx()))
        }
    }
}

/** The account kinds' names, as Settings › Accounts calls them. */
fun kindName(kind: AccountKind): Int = when (kind) {
    AccountKind.Bank -> R.string.core_ui_kind_bank
    AccountKind.CreditCard -> R.string.core_ui_kind_credit_card
    AccountKind.EMoney -> R.string.core_ui_kind_e_money
    AccountKind.Cash -> R.string.core_ui_kind_cash
    AccountKind.Savings -> R.string.core_ui_kind_savings
    AccountKind.Investment -> R.string.core_ui_kind_investment
    AccountKind.Other -> R.string.core_ui_kind_other
}
