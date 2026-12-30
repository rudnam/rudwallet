package com.rudnam.wallet.feature.check

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.component.HeaderLink
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.R as CoreUiR
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import java.time.Instant

/**
 * What's waiting for a check, on Home and Activity: the newest payment, filed with one tap where
 * it stands, and the way to the rest ([onCheck]). Nothing at all when nothing is waiting. Its
 * arguments: whether the wallet has no records yet, and the space under it, where the list adds none.
 */
@Composable
fun toCheckItems(onCheck: () -> Unit, viewModel: CheckViewModel = hiltViewModel()): LazyListScope.(first: Boolean, below: Dp) -> Unit {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    return toCheckItems(state, viewModel, onCheck)
}

fun toCheckItems(state: CheckUiState, actions: CheckActions, onCheck: () -> Unit, now: Instant = Instant.now()): LazyListScope.(first: Boolean, below: Dp) -> Unit = { first, below ->
    val ready = state as? CheckUiState.Ready
    val newest = ready?.waiting?.firstOrNull()
    if (newest != null) {
        item(key = "to-check", contentType = "to-check") {
            Newest(newest, ready.waiting.size, first, ready.wallet, actions, onCheck, now, Modifier.animateItem().padding(bottom = below))
        }
    }
}

@Composable
private fun Newest(item: Waiting, count: Int, first: Boolean, wallet: Wallet, actions: CheckActions, onCheck: () -> Unit, now: Instant, modifier: Modifier) {
    val format = rememberMoneyFormat(wallet.settings)
    Column(modifier) {
        SectionHeader(if (first) stringResource(R.string.feature_check_first) else stringResource(R.string.feature_check_to_check, count)) {
            if (count > 1) HeaderLink(stringResource(R.string.feature_check_all), onClick = onCheck, description = stringResource(R.string.feature_check_check_all, count))
        }
        WalletPanel(Modifier.fillMaxWidth()) {
            // One filed: the next takes its place.
            AnimatedContent(
                item,
                contentKey = { it.record.id },
                transitionSpec = { fadeIn(WalletMotion.fadeIn()) togetherWith fadeOut(WalletMotion.fadeOut()) },
                label = "newest",
            ) { shown ->
                val r = shown.record
                Column {
                    Row(
                        Modifier.fillMaxWidth().clickable(onClick = onCheck).padding(start = PageMargin, end = PageMargin, top = 12.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(nameOf(r), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(whenAndWith(r, wallet, format, now), style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        val income = r.kind == TransactionKind.Income
                        Text(
                            if (r.amount > 0) format.money(if (income) r.amount else -r.amount, signed = true) else stringResource(R.string.feature_check_amount_unknown),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (income) WalletTheme.colors.positive else WalletTheme.colors.text,
                            maxLines = 1,
                        )
                    }
                    Box(Modifier.padding(start = PageMargin, end = PageMargin, bottom = 16.dp)) {
                        if (shown.plain) {
                            Guesses(shown, wallet, more = 1, large = false) { category, remember -> actions.file(r, category, remember) }
                        } else {
                            Guess(stringResource(R.string.feature_check_check), onCheck, 38.dp, main = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun nameOf(r: Transaction): String = r.payee.ifEmpty { stringResource(R.string.feature_check_payment) }

/** "Today 12:14, PayPay Card": when, and what paid. */
@Composable
internal fun whenAndWith(r: Transaction, wallet: Wallet, format: MoneyFormat, now: Instant): String {
    val day = format.day(r.occurredAt, stringResource(CoreUiR.string.core_ui_today), stringResource(CoreUiR.string.core_ui_yesterday), now)
    val with = r.paidWith ?: wallet.account(r.accountId)?.name
    return listOfNotNull("$day ${format.time(r.occurredAt)}", with).joinToString(", ")
}
