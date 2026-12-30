package com.rudnam.wallet.feature.record

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.parseHexColor
import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.FundInput
import com.rudnam.wallet.core.model.MarketFund
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.AccountSheet
import com.rudnam.wallet.core.ui.AddFundSheet
import com.rudnam.wallet.core.ui.DetailLabelWidth
import com.rudnam.wallet.core.ui.DetailRow
import com.rudnam.wallet.core.ui.FundPickSheet
import com.rudnam.wallet.core.ui.FundSaved
import com.rudnam.wallet.core.ui.InlineField
import com.rudnam.wallet.core.ui.R as UiR
import com.rudnam.wallet.core.ui.serverText

// What a record says besides its amount and category, a row each: in the form, and in the sheet
// behind Shop while one's added.

/** Who was paid, or who paid, with [offered] payees under it, filled in with a tap. */
@Composable
internal fun PayeeRow(kind: TransactionKind, payee: String, offered: List<String>, onPayee: (String) -> Unit) {
    val income = kind == TransactionKind.Income
    val label = stringResource(if (income) R.string.feature_record_from_whom else R.string.feature_record_payee)
    Column {
        DetailRow(label) {
            InlineField(
                payee, onPayee, label,
                stringResource(if (income) R.string.feature_record_from_whom_hint else R.string.feature_record_payee_hint),
                KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            )
        }
        if (offered.isNotEmpty()) {
            val recent = stringResource(R.string.feature_record_recently_paid)
            OfferedRow(Modifier.semantics { contentDescription = recent }) { for (p in offered) Offered(p) { onPayee(p) } }
        }
    }
}

@Composable
internal fun NoteRow(note: String, onNote: (String) -> Unit) = DetailRow(stringResource(R.string.feature_record_note)) {
    InlineField(
        note, onNote, stringResource(R.string.feature_record_note), stringResource(R.string.feature_record_optional),
        KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
    )
}

/** The tags it has, each taken off with a tap, a field for another ([text] is what's typed in it), and the ones used lately. */
@Composable
internal fun TagRow(tags: List<String>, suggestions: List<String>, text: String, onText: (String) -> Unit, onAdd: (String) -> Unit, onRemove: (String) -> Unit) {
    val full = tags.size >= MAX_TAGS
    val label = stringResource(R.string.feature_record_tags)
    fun add(tag: String) {
        onAdd(tag)
        onText("")
    }
    Column {
        DetailRow(label) {
            InlineField(
                text,
                { v ->
                    // A comma ends a tag, as on the website.
                    if (',' in v || '、' in v) {
                        v.split(',', '、').dropLast(1).forEach(onAdd)
                        onText(v.substringAfterLast(',').substringAfterLast('、'))
                    } else {
                        onText(v)
                    }
                },
                label,
                when {
                    full -> pluralStringResource(R.plurals.feature_record_tag_full, MAX_TAGS, MAX_TAGS)
                    tags.isNotEmpty() -> stringResource(R.string.feature_record_tag_another)
                    else -> stringResource(R.string.feature_record_tag_hint)
                },
                KeyboardOptions(imeAction = ImeAction.Done),
                enabled = !full,
                onDone = { add(text) },
            )
        }
        val offered = if (full) emptyList() else suggestions.filter { text.isEmpty() || it.contains(text.trim().trimStart('#'), ignoreCase = true) }.take(6)
        if (tags.isNotEmpty() || offered.isNotEmpty()) {
            OfferedRow {
                for (tag in tags) {
                    val remove = stringResource(R.string.feature_record_remove_tag, tag)
                    Surface(onClick = { onRemove(tag) }, shape = CircleShape, color = WalletTheme.colors.actionSoft, contentColor = WalletTheme.colors.action) {
                        Row(Modifier.padding(start = 11.dp, end = 8.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("#$tag", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            LineIcon(WalletIcons.close, contentDescription = remove, size = 14.dp)
                        }
                    }
                }
                for (tag in offered) Offered("#$tag") { add(tag) }
            }
        }
    }
}

/** One of the accounts, chosen from a sheet of them. */
@Composable
internal fun AccountRow(label: String, wallet: Wallet, chosen: Long, onChoose: (Long) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val current = wallet.account(chosen)
    DetailRow(label, Modifier.clickable(role = Role.Button) { open = true }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (current != null) AccountDot(current)
            Text(current?.name.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = WalletTheme.colors.text)
        }
    }
    if (open) AccountSheet(label, wallet, wallet.accounts.filter { !it.archived || it.id == chosen }, chosen, onChoose, onDismiss = { open = false })
}

@Composable
internal fun AccountDot(account: Account) = Box(Modifier.size(10.dp).background(parseHexColor(account.color) ?: WalletTheme.colors.muted, CircleShape))

/** What a transfer into or out of [account] buys or sells, chosen from a sheet: [open] is up while it's true. */
@Composable
internal fun FundChoice(open: Boolean, account: Account, wallet: Wallet, chosen: Long?, onChoose: (Long?) -> Unit, search: suspend (String) -> List<MarketFund>, onAdd: suspend (FundInput) -> FundSaved, onClose: () -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    if (open) FundPickSheet(wallet.fundsIn(account.id), chosen, onChoose, onAdd = { adding = true }, onDismiss = onClose)
    if (adding) AddFundSheet(wallet.settings, search, onAdd, onDismiss = { adding = false })
}

/** Something offered under a field, filled in with a tap. */
@Composable
private fun Offered(text: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = WalletTheme.colors.sunken) {
        Text(text, Modifier.padding(horizontal = 11.dp, vertical = 5.dp), style = MaterialTheme.typography.labelMedium, color = WalletTheme.colors.text, maxLines = 1)
    }
}

/** One line of them, starting in line with the field; it scrolls sideways past the sheet's edge. */
@Composable
private fun OfferedRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = DetailLabelWidth, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

/** What stands in the way of saving, in words; null when nothing does. */
@Composable
internal fun problemText(problem: RecordProblem?, serverMessage: String?, exponent: Int): String? = serverMessage?.let { serverText(it) } ?: when (problem) {
    RecordProblem.NoAmount -> stringResource(if (exponent == 0) R.string.feature_record_no_amount_yen else R.string.feature_record_no_amount_cents)
    RecordProblem.BadUnits -> stringResource(UiR.string.core_ui_bad_units)
    RecordProblem.Offline -> stringResource(R.string.feature_record_offline)
    RecordProblem.SentMeanwhile -> stringResource(R.string.feature_record_sent_meanwhile)
    RecordProblem.SignedOut -> stringResource(R.string.feature_record_signed_out)
    null -> null
}
