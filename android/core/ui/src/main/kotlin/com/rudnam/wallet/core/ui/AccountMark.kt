package com.rudnam.wallet.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import com.rudnam.wallet.core.designsystem.component.ListLeadingGap
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.ink
import com.rudnam.wallet.core.designsystem.theme.mixedWith
import com.rudnam.wallet.core.designsystem.theme.parseHexColor
import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.AccountKind

val AccountMarkSize = DpSize(46.dp, 31.dp)
val AccountMarkShape = RoundedCornerShape(7.dp)

/** Where a hairline starts between rows that open with an [AccountMark]: at their text. */
val AccountRowInset = PageMargin + AccountMarkSize.width + ListLeadingGap

/** An account as a small card in its own colour, with its kind's icon; [height] smaller in a menu or beside other text. */
@Composable
fun AccountMark(account: Account, modifier: Modifier = Modifier, height: Dp = AccountMarkSize.height) = AccountMark(account.color, account.kind, modifier, height)

@Composable
fun AccountMark(color: String, kind: AccountKind, modifier: Modifier = Modifier, height: Dp = AccountMarkSize.height) {
    val colors = WalletTheme.colors
    val hue = parseHexColor(color) ?: colors.muted
    val scale = height / AccountMarkSize.height
    val shape = if (scale == 1f) AccountMarkShape else RoundedCornerShape(7.dp * scale)
    Box(modifier.size(AccountMarkSize * scale).background(hue.mixedWith(Color.Black, colors.cardMix), shape), contentAlignment = Alignment.Center) {
        LineIcon(WalletIcons.glyphs.getValue(kindGlyph(kind)), contentDescription = null, tint = hue.ink(), size = 18.dp * scale, stroke = 2f)
    }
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
