package com.rudnam.wallet.feature.imports

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.Notice
import com.rudnam.wallet.core.designsystem.component.NoticeTone
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.BankFormat
import com.rudnam.wallet.core.model.ImportSource
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.serverText
import java.time.LocalDate
import com.rudnam.wallet.core.designsystem.R as DesignSystemR

/** How many of a file's first records are shown to check. */
private const val CHECK_ROWS = 4

/** How many of a file's first rows the set-up shows under each column. */
private const val SETUP_ROWS = 3

/** A bank's file that one of RudWallet's own imports reads: offered there. */
@Composable
internal fun BuiltInNotice(stage: ReviewStage.BuiltIn, navigation: ImportsNavigation) {
    val name = when (stage.source) {
        ImportSource.PayPay -> "PayPay"
        ImportSource.Mufg -> "MUFG"
        ImportSource.Vpass -> "Vpass"
        ImportSource.BudgetBakers -> "BudgetBakers"
        else -> ""
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Notice(stringResource(R.string.feature_imports_bank_built_in, name))
        Button(
            onClick = { navigation.review(stage.source, stage.uri) },
            modifier = Modifier.align(Alignment.End),
            colors = ButtonDefaults.buttonColors(containerColor = WalletTheme.colors.action, contentColor = WalletTheme.colors.onAction),
        ) { Text(stringResource(R.string.feature_imports_bank_import_there)) }
    }
}

/** A date such as 03/04/2026 read day first and month first; null if it isn't one that could be either. */
internal fun bothWays(text: String): Pair<LocalDate, LocalDate>? {
    val m = Regex("""^\s*(\d{1,2})[./-](\d{1,2})[./-](\d{2}|\d{4})\b""").find(text) ?: return null
    val a = m.groupValues[1].toInt()
    val b = m.groupValues[2].toInt()
    val y = m.groupValues[3].toInt().let { if (it < 100) it + 2000 else it }
    if (a > 12 || b > 12 || a == b || a == 0 || b == 0) return null
    return runCatching { LocalDate.of(y, b, a) to LocalDate.of(y, a, b) }.getOrNull()
}

/** Does RudWallet read the file right: its first records as read, and only what the file can't say. */
internal fun LazyListScope.bankCheck(stage: ReviewStage.Check, wallet: Wallet, actions: ReviewActions) {
    val p = stage.preview
    val f = stage.format
    val file = p.file
    item {
        Text(
            stringResource(R.string.feature_imports_bank_check),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
        )
    }
    item(key = "read") {
        if (p.records == 0) {
            Notice(stringResource(R.string.feature_imports_bank_none_read), tone = NoticeTone.Attention)
        } else {
            val format = rememberMoneyFormat(wallet.settings)
            WalletPanel(Modifier.fillMaxWidth()) {
                Column {
                    p.rows.take(CHECK_ROWS).forEachIndexed { i, r ->
                        if (i > 0) HorizontalDivider(color = WalletTheme.colors.border)
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.text.ifEmpty { "—" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(format.date(r.date), style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted)
                            }
                            val out = r.kind == TransactionKind.Expense
                            Text(
                                format.money(if (out) -r.amount else r.amount, signed = true),
                                style = MaterialTheme.typography.bodyMedium.figures(),
                                color = if (out) WalletTheme.colors.text else WalletTheme.colors.positive,
                            )
                        }
                    }
                }
            }
        }
    }
    val dates = file?.takeIf { it.datesAmbiguous && f.date >= 0 }?.sample?.firstNotNullOfOrNull { row -> row.getOrNull(f.date)?.let(::bothWays) }
    if (dates != null) {
        item(key = "date-order") {
            val format = rememberMoneyFormat(wallet.settings)
            Choice(
                stringResource(R.string.feature_imports_bank_which_date),
                listOf(BankFormat.DAY_FIRST to format.date(dates.first), BankFormat.MONTH_FIRST to format.date(dates.second)),
                selected = f.dateOrder.ifEmpty { BankFormat.DAY_FIRST },
                enabled = !stage.busy,
                onSelect = actions::setDateOrder,
            )
        }
    }
    if (file?.oneSign == true && f.amount >= 0) {
        item(key = "sign") {
            Choice(
                stringResource(R.string.feature_imports_bank_amounts_are),
                listOf(true to stringResource(R.string.feature_imports_bank_money_spent), false to stringResource(R.string.feature_imports_bank_money_received)),
                selected = f.outPositive,
                enabled = !stage.busy,
                onSelect = actions::setOutPositive,
            )
        }
    }
    stage.error?.let { item { Notice(if (it.isEmpty()) stringResource(R.string.feature_imports_offline) else serverText(it), tone = NoticeTone.Attention) } }
    item(key = "answer") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
            OutlinedButton(onClick = actions::showWhere, enabled = !stage.busy, colors = ButtonDefaults.outlinedButtonColors(contentColor = WalletTheme.colors.text)) { Text(stringResource(R.string.feature_imports_bank_wrong)) }
            Button(
                onClick = actions::readRight,
                enabled = !stage.busy && p.records > 0,
                colors = ButtonDefaults.buttonColors(containerColor = WalletTheme.colors.action, contentColor = WalletTheme.colors.onAction),
            ) { Text(stringResource(R.string.feature_imports_bank_right)) }
        }
    }
}

/** A question with two or three answers, side by side. */
@Composable
private fun <T> Choice(question: String, answers: List<Pair<T, String>>, selected: T, enabled: Boolean, onSelect: (T) -> Unit) {
    val colors = WalletTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(question, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 4.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            answers.forEachIndexed { i, (value, label) ->
                SegmentedButton(
                    selected = selected == value,
                    onClick = { if (selected != value) onSelect(value) },
                    enabled = enabled,
                    shape = SegmentedButtonDefaults.itemShape(i, answers.size),
                    icon = {},
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = colors.text,
                        activeContentColor = colors.surface,
                        inactiveContainerColor = colors.surface,
                    ),
                ) { Text(label, maxLines = 1) }
            }
        }
    }
}

/** What column [i] has been said to hold, before [step]: its label, or null. */
@Composable
private fun columnRole(f: BankFormat, step: SetupStep, i: Int): String? = when {
    f.date == i && step > SetupStep.Date -> stringResource(R.string.feature_imports_bank_role_date)
    f.amount == i && step == SetupStep.Description -> stringResource(R.string.feature_imports_bank_role_amount)
    f.out == i && step > SetupStep.Out -> stringResource(R.string.feature_imports_bank_role_out)
    f.moneyIn == i && step == SetupStep.Description -> stringResource(R.string.feature_imports_bank_role_in)
    else -> null
}

/** Showing RudWallet where things are: one question, the file's columns side by side, each tapped to answer. */
internal fun LazyListScope.bankSetup(stage: ReviewStage.Setup, actions: ReviewActions, navigation: ImportsNavigation) {
    val file = stage.preview.file ?: return
    val question = when (stage.step) {
        SetupStep.Date -> R.string.feature_imports_bank_step_date
        SetupStep.Amount -> R.string.feature_imports_bank_step_amount
        SetupStep.Out -> R.string.feature_imports_bank_step_out
        SetupStep.In -> R.string.feature_imports_bank_step_in
        SetupStep.Description -> R.string.feature_imports_bank_step_description
    }
    item {
        Text(
            stringResource(question),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
        )
    }
    item(key = "columns") {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            file.columns.forEachIndexed { i, name ->
                val role = columnRole(stage.format, stage.step, i)
                val colors = WalletTheme.colors
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (role != null) colors.sunken else colors.surface,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.width(132.dp).clickable(enabled = !stage.busy, role = Role.Button, onClickLabel = name) { actions.pickColumn(i) },
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(name.ifEmpty { "·" }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(role.orEmpty(), style = MaterialTheme.typography.labelSmall, color = colors.action)
                        HorizontalDivider(color = colors.border)
                        for (row in file.sample.take(SETUP_ROWS)) {
                            Text(row.getOrNull(i).orEmpty().ifEmpty { " " }, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
    stage.error?.let { item { Notice(if (it.isEmpty()) stringResource(R.string.feature_imports_offline) else serverText(it), tone = NoticeTone.Attention) } }
    item(key = "answer") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            when (stage.step) {
                SetupStep.Amount -> TextButton(onClick = actions::separateColumns, modifier = Modifier.weight(1f, fill = false)) {
                    Text(stringResource(R.string.feature_imports_bank_separate))
                }
                SetupStep.Description -> OutlinedButton(onClick = { actions.pickColumn(-1) }, enabled = !stage.busy, colors = ButtonDefaults.outlinedButtonColors(contentColor = WalletTheme.colors.text)) {
                    Text(stringResource(R.string.feature_imports_bank_no_column))
                }
                else -> {}
            }
            TextButton(onClick = navigation::back, enabled = !stage.busy) { Text(stringResource(DesignSystemR.string.designsystem_cancel)) }
        }
    }
}
