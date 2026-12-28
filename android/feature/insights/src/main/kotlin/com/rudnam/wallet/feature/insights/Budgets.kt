package com.rudnam.wallet.feature.insights

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.BudgetBar
import com.rudnam.wallet.core.designsystem.component.Button
import com.rudnam.wallet.core.designsystem.component.HeaderLink
import com.rudnam.wallet.core.designsystem.component.IconCircle
import com.rudnam.wallet.core.designsystem.component.OutlinedButton
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.Category
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.CategoryIcon
import com.rudnam.wallet.core.ui.CategoryPickerExtra
import com.rudnam.wallet.core.ui.CategoryPickerSheet
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.categoryColor
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.serverText
import java.time.YearMonth
import com.rudnam.wallet.core.designsystem.R as DesignSystemR

/**
 * A month's budgets, a section of Insights: what each has left, or is over by, and a bar with a
 * tick at today. Tapping one opens its records; Edit turns the taps into changes ([changing]).
 */
@Composable
internal fun BudgetsSection(
    state: InsightsUiState.Ready,
    budgets: List<BudgetPace>,
    changing: Boolean,
    onChanging: (Boolean) -> Unit,
    format: MoneyFormat,
    actions: BudgetsActions,
    navigation: InsightsNavigation,
    modifier: Modifier = Modifier,
) {
    val colors = WalletTheme.colors
    val edit = changing && budgets.isNotEmpty()
    Column(modifier.fillMaxWidth().animateContentSize(WalletMotion.pageSpring())) {
        SectionHeader(stringResource(R.string.feature_insights_budgets)) {
            when {
                budgets.isEmpty() -> HeaderLink(stringResource(R.string.feature_insights_set_budget), onClick = actions::create)
                edit -> HeaderLink(stringResource(DesignSystemR.string.designsystem_done), onClick = { onChanging(false) })
                else -> HeaderLink(stringResource(R.string.feature_insights_edit), onClick = { onChanging(true) })
            }
        }
        if (budgets.isEmpty()) return@Column
        WalletPanel(Modifier.padding(top = 4.dp)) {
            budgets.forEachIndexed { i, pace ->
                if (i > 0) RowDivider()
                BudgetRow(pace, state, edit, format, onClick = {
                    if (edit) actions.edit(pace.budget) else navigation.openRecords(YearMonth.from(state.period.from), pace.budget.categoryId, null)
                })
            }
        }
        AnimatedContent(
            targetState = edit,
            transitionSpec = { fadeIn(WalletMotion.fadeIn()) togetherWith fadeOut(WalletMotion.fadeOut()) },
            modifier = Modifier.fillMaxWidth(),
            label = "budgets-foot",
        ) { editing ->
            val heading = state.heading
            if (editing) {
                OutlinedButton(onClick = actions::create, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.feature_insights_new_budget)) }
            } else if (heading != null && heading > 0) {
                Column {
                    RowDivider(start = 0.dp, end = 0.dp)
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            stringResource(R.string.feature_insights_heading_for, format.monthName(YearMonth.from(state.period.from))),
                            Modifier.weight(1f).alignByBaseline(),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.muted,
                        )
                        Text(format.money(heading), Modifier.alignByBaseline(), style = MaterialTheme.typography.titleSmall.figures())
                    }
                }
            }
        }
    }
}

@Composable
private fun BudgetRow(pace: BudgetPace, state: InsightsUiState.Ready, edit: Boolean, format: MoneyFormat, onClick: () -> Unit) {
    val colors = WalletTheme.colors
    val b = pace.budget
    val editLabel = stringResource(R.string.feature_insights_edit_budget_named, b.name)
    Column(
        Modifier.fillMaxWidth()
            // TalkBack says what a tap does: "Double tap to edit budget Eating out".
            .clickable(role = Role.Button, onClickLabel = if (edit) editLabel else null, onClick = onClick)
            .padding(horizontal = PageMargin, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            BudgetMark(state.wallet.category(b.categoryId))
            Column(Modifier.weight(1f)) {
                Text(b.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.feature_insights_of, format.money(pace.spent), format.money(b.amount)),
                    style = MaterialTheme.typography.bodySmall.figures(),
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AnimatedContent(
                targetState = edit,
                transitionSpec = { fadeIn(WalletMotion.fadeIn()) togetherWith fadeOut(WalletMotion.fadeOut()) },
                contentAlignment = Alignment.CenterEnd,
                label = "budget-side",
            ) { editing ->
                if (editing) {
                    LineIcon(WalletIcons.edit, contentDescription = null, tint = colors.muted, size = 20.dp)
                } else {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            if (pace.over) stringResource(R.string.feature_insights_over, format.money(pace.spent - b.amount)) else stringResource(R.string.feature_insights_left, format.money(b.amount - pace.spent)),
                            style = MaterialTheme.typography.titleSmall.figures(),
                            color = if (pace.over) colors.danger else colors.text,
                            maxLines = 1,
                        )
                        pace.perDay?.let {
                            Text(stringResource(R.string.feature_insights_a_day, format.money(it)), style = MaterialTheme.typography.bodySmall.figures(), color = colors.muted, maxLines = 1)
                        }
                    }
                }
            }
        }
        BudgetBar(
            used = if (b.amount > 0) pace.spent.toFloat() / b.amount else 0f,
            over = pace.over,
            today = if (state.ongoing) state.days.toFloat() / state.period.lengthInDays else null,
            name = if (b.categoryId == null) "budget-everything" else "budget-${b.id}",
        )
    }
}

/** A budget's mark: its category's or, for all spending, the budgets glyph. */
@Composable
internal fun BudgetMark(category: Category?, modifier: Modifier = Modifier) {
    if (category == null) IconCircle(WalletIcons.budgets, categoryColor(null), modifier) else CategoryIcon(category, modifier)
}

/** Making or changing a budget: its category, monthly limit and name; a budget being changed can be deleted. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BudgetSheet(wallet: Wallet, editor: BudgetEditor, actions: BudgetsActions) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val format = rememberMoneyFormat(wallet.settings)
    val allSpending = stringResource(R.string.feature_insights_all_spending)
    val chosen = wallet.category(editor.categoryId)
    val defaultName = chosen?.name ?: allSpending
    ModalBottomSheet(onDismissRequest = actions::close, sheetState = sheet, containerColor = WalletTheme.colors.surface) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(if (editor.id == null) R.string.feature_insights_new_budget else R.string.feature_insights_edit_budget),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )

            // The category: the picker, with "All spending" above the categories.
            var open by rememberSaveable { mutableStateOf(false) }
            Box {
                OutlinedTextField(
                    value = wallet.categoryPath(chosen?.id) ?: allSpending,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.feature_insights_category)) },
                    leadingIcon = { BudgetMark(chosen, Modifier.size(28.dp)) },
                    trailingIcon = { LineIcon(WalletIcons.expand, contentDescription = null, size = 18.dp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Box(Modifier.matchParentSize().clickable(role = Role.Button) { open = true })
            }
            if (open) {
                CategoryPickerSheet(
                    wallet = wallet,
                    kind = CategoryKind.Expense,
                    selectedId = chosen?.id,
                    onPick = { actions.setCategory(it.id) },
                    onDismiss = { open = false },
                    title = stringResource(R.string.feature_insights_category),
                    mainTakesInSubs = true,
                    extras = listOf(CategoryPickerExtra(allSpending, chosen == null) { actions.setCategory(null) }),
                )
            }

            val exponent = wallet.settings.currencyExponent
            OutlinedTextField(
                value = editor.amount,
                onValueChange = actions::setAmount,
                label = { Text(stringResource(R.string.feature_insights_monthly_limit, wallet.settings.currency)) },
                prefix = { Text(format.symbol) },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge.figures(),
                isError = editor.invalidAmount,
                supportingText = if (editor.invalidAmount) {
                    { Text(stringResource(R.string.feature_insights_enter_limit)) }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(keyboardType = if (exponent == 0) KeyboardType.Number else KeyboardType.Decimal, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = editor.name,
                onValueChange = actions::setName,
                label = { Text(stringResource(R.string.feature_insights_name_optional)) },
                placeholder = { Text(defaultName) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { actions.save(defaultName) }),
                modifier = Modifier.fillMaxWidth(),
            )
            editor.refused?.let { Text(serverText(it), color = WalletTheme.colors.danger, style = MaterialTheme.typography.bodySmall) }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (editor.id != null) {
                    OutlinedButton(onClick = { actions.askDelete(true) }, enabled = !editor.busy) {
                        Text(stringResource(DesignSystemR.string.designsystem_delete), color = WalletTheme.colors.danger)
                    }
                }
                Box(Modifier.weight(1f))
                Button(
                    onClick = { actions.save(defaultName) },
                    enabled = !editor.busy,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(stringResource(DesignSystemR.string.designsystem_save), Modifier.alpha(if (editor.busy) 0f else 1f))
                        if (editor.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = WalletTheme.colors.onAction)
                    }
                }
            }
        }
    }
    if (editor.confirmingDelete) {
        val name = editor.name.ifEmpty { defaultName }
        AlertDialog(
            onDismissRequest = { actions.askDelete(false) },
            text = { Text(stringResource(R.string.feature_insights_delete_question, name)) },
            confirmButton = { TextButton(onClick = actions::delete) { Text(stringResource(DesignSystemR.string.designsystem_delete), color = WalletTheme.colors.danger) } },
            dismissButton = { TextButton(onClick = { actions.askDelete(false) }) { Text(stringResource(DesignSystemR.string.designsystem_cancel)) } },
        )
    }
}
