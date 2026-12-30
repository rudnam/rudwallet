package com.rudnam.wallet.feature.record

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.Cta
import com.rudnam.wallet.core.designsystem.component.FactRow
import com.rudnam.wallet.core.designsystem.component.FlowLayout
import com.rudnam.wallet.core.designsystem.component.IconRowInset
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.Pill
import com.rudnam.wallet.core.designsystem.component.Pills
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.TitledSheet
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.Words
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.Fund
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.ui.AccountSheet
import com.rudnam.wallet.core.ui.BigAmount
import com.rudnam.wallet.core.ui.CategoryGrid
import com.rudnam.wallet.core.ui.CategoryIcon
import com.rudnam.wallet.core.ui.DetailRow
import com.rudnam.wallet.core.ui.InlineField
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.NumberPad
import com.rudnam.wallet.core.ui.R as UiR
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import java.time.Instant

@Composable
internal fun AddDestination(onClose: () -> Unit, viewModel: AddViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val finished by viewModel.finished.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    LaunchedEffect(finished) {
        if (finished) {
            haptics.success()
            onClose()
        }
    }
    AddScreen(state, viewModel, onClose)
}

private enum class AddSheet { From, To, Fund, More }

@Composable
internal fun AddScreen(state: AddUiState, actions: AddActions, onClose: () -> Unit, now: Instant = Instant.now()) {
    val title = stringResource(R.string.feature_record_title_new)
    val pane = Modifier.semantics { paneTitle = title }
    if (state !is AddUiState.Ready) {
        FlowLayout(pane, onClose = onClose) {}
        return
    }
    val form = state.form
    val wallet = state.wallet
    val settings = wallet.settings
    val format = rememberMoneyFormat(settings)
    val transfer = form.kind == TransactionKind.Transfer
    var sheet by rememberSaveable { mutableStateOf<AddSheet?>(null) }
    FlowLayout(
        pane,
        onClose = onClose,
        head = {
            Words(
                listOf(
                    TransactionKind.Expense to stringResource(R.string.feature_record_spent),
                    TransactionKind.Income to stringResource(R.string.feature_record_got),
                    TransactionKind.Transfer to stringResource(R.string.feature_record_moved),
                ),
                form.kind, actions::kind, description = stringResource(R.string.feature_record_type),
            )
        },
        foot = if (transfer) ({ Cta(stringResource(R.string.feature_record_move), { actions.save(null) }, enabled = state.movable) }) else null,
        pad = { NumberPad(settings.currencyExponent > 0, actions::press) },
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 34.dp)) {
            BigAmount(form.amount, format, stringResource(R.string.feature_record_amount, settings.currency))
            Pills(Modifier.padding(top = 16.dp)) {
                if (!transfer) {
                    val account = wallet.account(form.accountId)
                    Pill(
                        account?.name.orEmpty(), { sheet = AddSheet.From },
                        description = stringResource(R.string.feature_record_account_named, account?.name.orEmpty()),
                        leading = account?.let { { AccountDot(it) } },
                    )
                }
                DateTimeRow(form.occurredAt, format, actions::time) { formatted, open ->
                    val shown = if (state.now) stringResource(UiR.string.core_ui_today) else formatted
                    Pill(shown, open, description = stringResource(R.string.feature_record_date_named, shown))
                }
                Pill(
                    listOf(form.payee.takeIf { !transfer }.orEmpty(), form.note, form.tags.firstOrNull().orEmpty()).firstOrNull { it.isNotBlank() } ?: moreTitle(form.kind),
                    { sheet = AddSheet.More },
                    description = stringResource(R.string.feature_record_shop_note_tags),
                )
            }
            problemText(state.problem, state.serverMessage, settings.currencyExponent)?.let {
                Text(
                    it, Modifier.fillMaxWidth().padding(top = 14.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = WalletTheme.colors.danger, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                )
            }
            // What's offered under the amount: what's added often, then where it goes. It fades from one to the other in place.
            AnimatedContent(
                targetState = when {
                    transfer -> Offer.Move
                    state.offersAgain -> Offer.Again
                    form.kind == TransactionKind.Income -> Offer.Income
                    else -> Offer.Expense
                },
                transitionSpec = { fadeIn(WalletMotion.fadeIn()) togetherWith fadeOut(WalletMotion.fadeOut()) using null },
                label = "offer",
            ) { offer ->
                when (offer) {
                    Offer.Move -> Moves(state, actions, { sheet = it }, Modifier.padding(top = 30.dp))
                    Offer.Again -> Again(state, format, actions, Modifier.padding(top = 30.dp))
                    else -> CategoryGrid(
                        wallet, if (offer == Offer.Income) CategoryKind.Income else CategoryKind.Expense, state.uses,
                        onPick = { actions.save(it?.id) },
                        Modifier.padding(top = 40.dp),
                        first = state.first,
                        enabled = !state.busy,
                    )
                }
            }
        }
    }
    val close = { sheet = null }
    when (sheet) {
        AddSheet.From, AddSheet.To -> {
            val to = sheet == AddSheet.To
            AccountSheet(
                stringResource(if (to) R.string.feature_record_to else if (transfer) R.string.feature_record_from else R.string.feature_record_account),
                wallet, wallet.activeAccounts, if (to) form.toAccountId else form.accountId,
                onPick = if (to) actions::toAccount else actions::account, onDismiss = close,
            )
        }
        AddSheet.More -> MoreSheet(state, actions, close)
        else -> Unit
    }
    state.invested?.let { FundChoice(sheet == AddSheet.Fund, it, wallet, state.fund?.id, actions::fund, actions::searchFunds, actions::addFund, onClose = close) }
}

private enum class Offer { Expense, Income, Again, Move }

/** What the user keeps adding, to add again as it is. */
@Composable
private fun Again(state: AddUiState.Ready, format: MoneyFormat, actions: AddActions, modifier: Modifier) {
    Column(modifier) {
        SectionHeader(stringResource(R.string.feature_record_again))
        WalletPanel(Modifier.fillMaxWidth()) {
            state.again.forEachIndexed { i, a ->
                if (i > 0) RowDivider(start = IconRowInset)
                val category = state.wallet.category(a.categoryId)
                WalletListItem(
                    headline = { Text(a.payee.ifEmpty { category?.name.orEmpty() }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    Modifier.clickable(enabled = !state.busy, role = Role.Button) { actions.add(a) },
                    leading = { CategoryIcon(category) },
                    trailing = { Text(format.money(a.amount, signed = a.kind == TransactionKind.Income), style = MaterialTheme.typography.titleSmall.figures()) },
                    minHeight = 58.dp,
                )
            }
        }
    }
}

/** Where a transfer goes from and to, and what it buys. */
@Composable
private fun Moves(state: AddUiState.Ready, actions: AddActions, open: (AddSheet) -> Unit, modifier: Modifier) {
    val colors = WalletTheme.colors
    WalletPanel(modifier.fillMaxWidth()) {
        val row = @Composable { label: String, value: String, sheet: AddSheet ->
            FactRow(label, value, Modifier.clickable(role = Role.Button) { open(sheet) }) {
                LineIcon(WalletIcons.chevron, contentDescription = null, tint = colors.muted, size = 16.dp)
            }
        }
        row(stringResource(R.string.feature_record_from), state.wallet.account(state.form.accountId)?.name.orEmpty(), AddSheet.From)
        RowDivider()
        row(stringResource(R.string.feature_record_to), state.wallet.account(state.form.toAccountId)?.name.orEmpty(), AddSheet.To)
        if (state.invested != null) {
            RowDivider()
            row(stringResource(UiR.string.core_ui_fund), state.fund?.name ?: stringResource(UiR.string.core_ui_no_fund), AddSheet.Fund)
        }
        if (state.fund?.priced == true) {
            RowDivider()
            Box(Modifier.padding(horizontal = PageMargin)) {
                val units = stringResource(UiR.string.core_ui_units)
                DetailRow(units) {
                    InlineField(state.form.units, actions::units, units, stringResource(R.string.feature_record_optional), KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done))
                }
            }
        }
    }
}

@Composable
private fun moreTitle(kind: TransactionKind) = stringResource(
    when (kind) {
        TransactionKind.Expense -> R.string.feature_record_shop
        TransactionKind.Income -> R.string.feature_record_from_whom
        TransactionKind.Transfer -> R.string.feature_record_note
    },
)

/** What a record can say besides its amount: none of it is needed. */
@Composable
private fun MoreSheet(state: AddUiState.Ready, actions: AddActions, onDismiss: () -> Unit) {
    var tag by rememberSaveable { mutableStateOf("") }
    // A tag still being typed counts too.
    val done = {
        if (tag.isNotBlank()) actions.addTag(tag)
        onDismiss()
    }
    TitledSheet(moreTitle(state.form.kind), done) { close -> More(state, actions, tag, { tag = it }) { close {} } }
}

@Composable
internal fun More(state: AddUiState.Ready, actions: AddActions, tag: String, onTag: (String) -> Unit, onDone: () -> Unit) {
    val form = state.form
    Column {
        if (form.kind != TransactionKind.Transfer) {
            val typed = form.payee.trim()
            val offered = if (typed.isEmpty()) state.payees.take(6) else state.payees.filter { it.contains(typed, ignoreCase = true) && it != typed }.take(5)
            PayeeRow(form.kind, form.payee, offered, actions::payee)
            RowDivider(start = 0.dp)
        }
        NoteRow(form.note, actions::note)
        RowDivider(start = 0.dp)
        TagRow(form.tags, state.tags, tag, onTag, actions::addTag, actions::removeTag)
        Cta(stringResource(DesignSystemR.string.designsystem_done), onDone, Modifier.padding(top = 20.dp))
    }
}
