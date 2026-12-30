package com.rudnam.wallet.feature.record

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.Cta
import com.rudnam.wallet.core.designsystem.component.FlowLayout
import com.rudnam.wallet.core.designsystem.component.FormField
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.PeriodBar
import com.rudnam.wallet.core.designsystem.component.PeriodBars
import com.rudnam.wallet.core.designsystem.component.Pill
import com.rudnam.wallet.core.designsystem.component.Pills
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.TitledSheet
import com.rudnam.wallet.core.designsystem.component.TopBarIconButton
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Category
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.Shop
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.ui.CategoryGrid
import com.rudnam.wallet.core.ui.CategoryIcon
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.OneOrAllSheet
import com.rudnam.wallet.core.ui.R as UiR
import com.rudnam.wallet.core.ui.TransferIcon
import com.rudnam.wallet.core.ui.categoryColor
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

@Composable
internal fun PaymentDestination(onEdit: (Long) -> Unit, onClose: () -> Unit, viewModel: PaymentViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state) { if (state == PaymentUiState.Gone) onClose() }
    PaymentScreen(state, viewModel, onEdit, onClose)
}

private enum class PaymentSheet { Category, Note }

@Composable
internal fun PaymentScreen(state: PaymentUiState, actions: PaymentActions, onEdit: (Long) -> Unit, onClose: () -> Unit, now: Instant = Instant.now()) {
    if (state !is PaymentUiState.Ready) {
        FlowLayout(onBack = onClose) {}
        return
    }
    val r = state.record
    val wallet = state.wallet
    val colors = WalletTheme.colors
    val format = rememberMoneyFormat(wallet.settings)
    val category = wallet.category(r.categoryId)
    val transfer = r.kind == TransactionKind.Transfer
    val title = wallet.fund(r.fundId)?.name ?: when {
        transfer -> stringResource(R.string.feature_record_to_account, wallet.account(r.toAccountId)?.name ?: "?")
        r.payee.isNotEmpty() -> r.payee
        category != null -> category.name
        else -> stringResource(if (r.kind == TransactionKind.Income) R.string.feature_record_income else R.string.feature_record_expense)
    }
    var sheet by rememberSaveable { mutableStateOf<PaymentSheet?>(null) }
    FlowLayout(
        Modifier.semantics { paneTitle = title },
        onBack = onClose,
        action = { TopBarIconButton(WalletIcons.edit, stringResource(R.string.feature_record_edit), { onEdit(r.id) }) },
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Crossfade(r.categoryId, label = "payment-category") { id ->
                if (transfer) TransferIcon(Modifier.size(60.dp)) else CategoryIcon(wallet.category(id), Modifier.size(60.dp))
            }
            Text(title, Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp), textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(
                format.money(r.amount, signed = r.kind == TransactionKind.Income),
                Modifier.padding(vertical = 5.dp),
                style = MaterialTheme.typography.displayMedium.copy(fontSize = 46.sp, lineHeight = 52.sp),
                color = if (r.kind == TransactionKind.Income) colors.positive else colors.text,
                maxLines = 1,
            )
            val day = format.day(r.occurredAt, stringResource(UiR.string.core_ui_today), stringResource(UiR.string.core_ui_yesterday), now)
            Text(
                listOfNotNull("$day ${format.time(r.occurredAt)}", wallet.account(r.accountId)?.name).joinToString(", "),
                style = MaterialTheme.typography.bodyMedium, color = colors.muted, textAlign = TextAlign.Center,
            )
            if (r.tags.isNotEmpty()) Text(r.tags.joinToString(" ") { "#$it" }, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = colors.muted, textAlign = TextAlign.Center)
            Pills(Modifier.padding(top = 18.dp)) {
                if (!transfer) {
                    Pill(
                        category?.name ?: stringResource(R.string.feature_record_choose_category), { sheet = PaymentSheet.Category },
                        description = stringResource(R.string.feature_record_category_named, category?.name ?: stringResource(R.string.feature_record_none)),
                        trailing = { LineIcon(WalletIcons.expand, contentDescription = null, tint = colors.muted, size = 15.dp, bold = true) },
                    )
                }
                Pill(
                    r.note.ifEmpty { stringResource(R.string.feature_record_add_note) }, { sheet = PaymentSheet.Note },
                    description = if (r.note.isNotEmpty()) stringResource(R.string.feature_record_note_named, r.note) else null,
                )
            }
        }
        state.shop?.let { AtShop(it, r, category, format, now, actions::open) }
    }
    when (sheet) {
        PaymentSheet.Category -> TitledSheet(stringResource(R.string.feature_record_change_to), { sheet = null }) { close ->
            CategoryGrid(
                wallet, CategoryKind.entries.firstOrNull { it.apiName == r.kind.apiName } ?: CategoryKind.Expense, state.uses,
                onPick = { c -> close { actions.change(c?.id) } },
                Modifier.padding(top = 4.dp),
                without = r.categoryId,
            )
        }
        PaymentSheet.Note -> TitledSheet(stringResource(R.string.feature_record_note), { sheet = null }) { close ->
            var text by rememberSaveable { mutableStateOf(r.note) }
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            val save = { close { actions.note(text) } }
            val label = stringResource(R.string.feature_record_note)
            FormField(
                text, { text = it.take(500) }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = label },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
            )
            Cta(stringResource(DesignSystemR.string.designsystem_save), save)
        }
        null -> Unit
    }
    // Gone once it's answered, it keeps what it said as it slides away.
    state.asking?.let { asking ->
        OneOrAllSheet(
            pluralStringResource(R.plurals.feature_record_others_too, asking.others, asking.others, asking.category.name), r.payee,
            onAnswer = actions::answer,
            onDismiss = { actions.answer(false) },
        )
    }
}

/** This month at the shop, beside the five before it, and the recent times there. */
@Composable
private fun AtShop(shop: Shop, r: Transaction, category: Category?, format: MoneyFormat, now: Instant, onOpen: (Transaction) -> Unit) {
    val colors = WalletTheme.colors
    if (shop.months.isEmpty()) return
    val recordMonth = YearMonth.from(r.occurredAt.atZone(ZoneId.systemDefault()))
    val initial = shop.months.indexOfFirst { it.month == recordMonth }.takeIf { it >= 0 } ?: shop.months.lastIndex
    var chosen by remember(shop.payee, r.id) { mutableIntStateOf(initial) }
    val selected = shop.months.getOrElse(chosen) { shop.months.last() }
    val month = format.monthName(selected.month)
    val accent = categoryColor(category)
    WalletPanel(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.padding(horizontal = PageMargin).padding(top = 15.dp, bottom = 14.dp)) {
            Row {
                Column(Modifier.weight(1f)) {
                    Text(if (r.kind == TransactionKind.Income) month else stringResource(R.string.feature_record_here_in, month), style = MaterialTheme.typography.titleSmall)
                    Text(format.money(selected.amount), style = MaterialTheme.typography.headlineSmall.copy(fontSize = 27.sp, lineHeight = 34.sp), maxLines = 1)
                }
                Text(pluralStringResource(R.plurals.feature_record_payments, selected.count, selected.count), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            }
            PeriodBars(
                shop.months.map { PeriodBar(it.month.toString(), format.date(it.month.atDay(1), "MMM"), it.amount, "${format.monthName(it.month)}: ${format.money(it.amount)}") },
                chosen = chosen,
                onChoose = { chosen = it },
                Modifier.padding(top = 14.dp),
                color = accent,
                height = 104.dp,
            )
        }
    }
    if (shop.latest.isNotEmpty()) {
        val times = stringResource(R.string.feature_record_times_here)
        WalletPanel(Modifier.fillMaxWidth().semantics { contentDescription = times }) {
            shop.latest.forEachIndexed { i, t ->
                if (i > 0) RowDivider()
                val current = t.id == r.id
                VisitRow(
                    format.day(t.occurredAt, stringResource(UiR.string.core_ui_today), stringResource(UiR.string.core_ui_yesterday), now),
                    format.money(t.amount, signed = t.kind == TransactionKind.Income),
                    current = current,
                    dot = accent,
                    modifier = if (current) Modifier else Modifier.clickable(role = Role.Button) { onOpen(t) },
                )
            }
        }
    }
}

@Composable
private fun VisitRow(day: String, amount: String, current: Boolean, dot: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = 54.dp).padding(horizontal = PageMargin),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (current) Box(Modifier.size(6.dp).background(dot, CircleShape))
        Text(day, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(amount, style = MaterialTheme.typography.titleSmall)
    }
}
