package com.rudnam.wallet.core.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.rudnam.wallet.core.designsystem.component.IconTile
import com.rudnam.wallet.core.designsystem.component.ListLeadingSize
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.ink
import com.rudnam.wallet.core.designsystem.theme.mixedWith
import com.rudnam.wallet.core.designsystem.theme.parseHexColor
import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.AccountKind

/** An account as a tile in its own colour, with its kind's icon in white; [size] smaller in a menu or beside other text. */
@Composable
fun AccountMark(account: Account, modifier: Modifier = Modifier, size: Dp = ListLeadingSize) = AccountMark(account.color, account.kind, modifier, size)

@Composable
fun AccountMark(color: String, kind: AccountKind, modifier: Modifier = Modifier, size: Dp = ListLeadingSize) {
    val colors = WalletTheme.colors
    val hue = parseHexColor(color) ?: colors.muted
    IconTile(WalletIcons.glyphs.getValue(kindGlyph(kind)), hue.mixedWith(Color.Black, colors.cardMix), hue.ink(), modifier.size(size))
}

private fun kindGlyph(kind: AccountKind): String = when (kind) {
    AccountKind.Bank -> "bank"
    AccountKind.CreditCard -> "card"
    AccountKind.EMoney -> "phone"
    AccountKind.Cash -> "money"
    AccountKind.Savings -> "savings"
    AccountKind.Investment -> "growth"
    AccountKind.Other -> "other"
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

/** The colour an account of a kind starts with. */
fun kindColor(kind: AccountKind): String = when (kind) {
    AccountKind.Bank -> "#3b6ea8"
    AccountKind.CreditCard -> "#c8463d"
    AccountKind.EMoney -> "#d4553f"
    AccountKind.Cash -> "#4f8a4c"
    AccountKind.Savings -> "#b08a3e"
    AccountKind.Investment -> "#5b4a8a"
    AccountKind.Other -> "#6f6c63"
}
