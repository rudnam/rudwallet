package com.rudnam.wallet.feature.goals

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.Button
import com.rudnam.wallet.core.designsystem.component.FieldLabel
import com.rudnam.wallet.core.designsystem.component.FormField
import com.rudnam.wallet.core.designsystem.component.Segmented
import com.rudnam.wallet.core.designsystem.component.SelectField
import com.rudnam.wallet.core.designsystem.component.WalletSheet
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Goal
import com.rudnam.wallet.core.model.GoalFollows
import com.rudnam.wallet.core.model.GoalInput
import com.rudnam.wallet.core.model.PlanSettings
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.model.WalletSettings
import com.rudnam.wallet.core.model.amountInput
import com.rudnam.wallet.core.model.grouped
import com.rudnam.wallet.core.model.parseAmount
import com.rudnam.wallet.core.ui.AmountField
import com.rudnam.wallet.core.ui.GlyphChoice
import com.rudnam.wallet.core.ui.R as CoreUiR
import com.rudnam.wallet.core.ui.serverText
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
/** The icons a goal can wear, the likely ones first. */
private val goalIcons = listOf("car", "home", "travel", "savings", "bank", "school", "kids", "laptop", "phone", "gift", "health", "sofa", "shield", "sport", "palette", "fun")

/** A new goal, or [goal] to change or delete. */
@Composable
internal fun GoalSheet(goal: Goal?, wallet: Wallet, actions: GoalsActions, onDone: () -> Unit, onDeleting: () -> Unit = {}, onDeleted: () -> Unit) =
    Sheet(stringResource(if (goal == null) R.string.feature_goals_new else R.string.feature_goals_edit), onDone) { GoalForm(goal, wallet, actions, onDone, onDeleting, onDeleted) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.GoalForm(goal: Goal?, wallet: Wallet, actions: GoalsActions, onDone: () -> Unit, onDeleting: () -> Unit, onDeleted: () -> Unit) {
    val exponent = wallet.settings.currencyExponent
    val accounts = wallet.accounts.filter { !it.archived || it.id == goal?.accountId }
    var name by rememberSaveable { mutableStateOf(goal?.name.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(goal?.let { amountInput(it.amount, exponent) }.orEmpty()) }
    var icon by rememberSaveable { mutableStateOf(goal?.icon ?: goalIcons.first()) }
    var follows by rememberSaveable { mutableStateOf(goal?.follows ?: GoalFollows.SetAside) }
    var account by rememberSaveable { mutableStateOf(goal?.accountId ?: accounts.firstOrNull()?.id) }
    var monthly by rememberSaveable { mutableStateOf(goal?.monthly?.takeIf { it > 0 }?.let { amountInput(it, exponent) }.orEmpty()) }
    var day by rememberSaveable { mutableStateOf(if (goal != null) goal.addDay else 25) }
    var spends by rememberSaveable { mutableStateOf(goal?.spends ?: true) }
    var checked by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    val saving = rememberSaving(onDone)

    val target = parseAmount(amount, exponent)?.takeIf { it > 0 }
    val each = if (follows == GoalFollows.Worth || monthly.isBlank()) 0L else parseAmount(monthly, exponent)
    fun problem(wrong: Boolean, @StringRes text: Int) = if (checked && wrong) text else null

    FormField(
        name, { name = it.take(60) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.feature_goals_name)) },
        isError = checked && name.isBlank(),
        supportingText = problem(name.isBlank(), R.string.feature_goals_enter_name)?.let { { Text(stringResource(it)) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
    )
    AmountField(amount, { amount = it }, stringResource(R.string.feature_goals_amount, wallet.settings.currency), wallet.settings, problem = problem(target == null, R.string.feature_goals_enter_amount)?.let { stringResource(it) })
    val iconLabel = stringResource(R.string.feature_goals_icon)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel(iconLabel)
        FlowRow(
            Modifier.selectableGroup().semantics { contentDescription = iconLabel },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (key in if (icon in goalIcons || icon !in WalletIcons.glyphs) goalIcons else listOf(icon) + goalIcons) GlyphChoice(key, icon == key, onClick = { icon = key })
        }
    }
    val counts = stringResource(R.string.feature_goals_what_counts)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel(counts)
        Segmented(
            listOf(
                GoalFollows.SetAside to stringResource(R.string.feature_goals_set_aside),
                GoalFollows.Account to stringResource(R.string.feature_goals_an_account),
                GoalFollows.Worth to stringResource(R.string.feature_goals_net_worth),
            ),
            follows, { follows = it }, counts,
        )
    }
    // What each way of counting asks for opens and closes under it.
    Asked(follows == GoalFollows.Account) {
        SelectField(accounts.firstOrNull { it.id == account }?.name.orEmpty(), stringResource(R.string.feature_goals_account)) { close ->
            for (a in accounts) DropdownMenuItem({ Text(a.name) }, { close(); account = a.id })
        }
    }
    Asked(follows != GoalFollows.Worth) {
        AmountField(
            monthly, { monthly = it }, stringResource(R.string.feature_goals_each_month_in, wallet.settings.currency), wallet.settings,
            placeholder = "0", problem = problem(each == null, R.string.feature_goals_enter_amount)?.let { stringResource(it) }, imeAction = ImeAction.Done,
        )
    }
    Asked(follows == GoalFollows.SetAside) {
        val byHand = stringResource(R.string.feature_goals_by_hand)
        SelectField(day?.let { stringResource(R.string.feature_goals_day, it) } ?: byHand, stringResource(R.string.feature_goals_added_on)) { close ->
            DropdownMenuItem({ Text(byHand) }, { close(); day = null })
            for (d in 1..31) DropdownMenuItem({ Text(stringResource(R.string.feature_goals_day, d)) }, { close(); day = d })
        }
    }
    Asked(follows != GoalFollows.Worth) {
        Row(
            Modifier.fillMaxWidth().toggleable(spends, role = Role.Switch) { spends = it }.heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.feature_goals_spent), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(spends, onCheckedChange = null)
        }
    }
    SheetEnd(
        saving,
        stringResource(if (goal == null) R.string.feature_goals_add_goal else DesignSystemR.string.designsystem_save),
        onDelete = if (goal != null) ({ asking = true }) else null,
    ) {
        checked = true
        if (name.isNotBlank() && target != null && each != null) {
            val input = GoalInput(
                name.trim(), icon, target, follows,
                accountId = account.takeIf { follows == GoalFollows.Account },
                monthly = each,
                addDay = day.takeIf { follows == GoalFollows.SetAside },
                spends = spends && follows != GoalFollows.Worth,
                done = goal?.done == true,
            )
            saving.run { actions.save(goal?.id, input) }
        }
    }
    if (asking && goal != null) {
        AlertDialog(
            onDismissRequest = { asking = false },
            text = { Text(stringResource(R.string.feature_goals_delete_question)) },
            confirmButton = {
                TextButton({
                    asking = false
                    onDeleting()
                    saving.run(then = onDeleted) { actions.delete(goal) }
                }) { Text(stringResource(DesignSystemR.string.designsystem_delete), color = WalletTheme.colors.danger) }
            },
            dismissButton = { TextButton({ asking = false }) { Text(stringResource(DesignSystemR.string.designsystem_cancel)) } },
        )
    }
}

/** Money put aside for a goal, now. */
@Composable
internal fun AddMoneySheet(goal: Goal, settings: WalletSettings, actions: GoalsActions, onDone: () -> Unit) = Sheet(stringResource(R.string.feature_goals_add_money), onDone) {
    var amount by rememberSaveable { mutableStateOf("") }
    var checked by rememberSaveable { mutableStateOf(false) }
    val saving = rememberSaving(onDone)
    val value = parseAmount(amount, settings.currencyExponent)?.takeIf { it > 0 }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun save() {
        checked = true
        if (value != null) saving.run { actions.addMoney(goal, value) }
    }
    AmountField(
        amount, { amount = it }, stringResource(R.string.feature_goals_amount, settings.currency), settings, Modifier.focusRequester(focus),
        problem = if (checked && value == null) stringResource(R.string.feature_goals_enter_amount) else null, imeAction = ImeAction.Done, onDone = ::save,
    )
    SheetEnd(saving, stringResource(DesignSystemR.string.designsystem_add), onSave = ::save)
}

/** What's saved each month, how it grows, and when the user was born (for their age beside a year). */
@Composable
internal fun PlanSheet(plan: PlanSettings, settings: WalletSettings, now: YearMonth, actions: GoalsActions, onDone: () -> Unit) = Sheet(stringResource(R.string.feature_goals_plan), onDone) {
    val exponent = settings.currencyExponent
    var monthly by rememberSaveable { mutableStateOf(plan.monthly?.let { amountInput(it, exponent) }.orEmpty()) }
    var growth by rememberSaveable { mutableStateOf(BigDecimal.valueOf(plan.growth.toLong(), 2).stripTrailingZeros().toPlainString()) }
    var born by rememberSaveable { mutableStateOf(plan.birthYear?.toString().orEmpty()) }
    var checked by rememberSaveable { mutableStateOf(false) }
    val saving = rememberSaving(onDone)
    val each = if (monthly.isBlank()) null else parseAmount(monthly, exponent)
    val rate = growth.trim().replace(',', '.').trimEnd('%', '％').toBigDecimalOrNull()?.movePointRight(2)?.setScale(0, RoundingMode.HALF_UP)?.toInt()
    val year = born.trim().toIntOrNull()
    val wrongMonthly = monthly.isNotBlank() && each == null
    val wrongYear = born.isNotBlank() && (year == null || year !in 1900..now.year)
    fun save() {
        checked = true
        if (!wrongMonthly && rate != null && !wrongYear) saving.run { actions.setPlan(each, rate, year) }
    }
    val number = stringResource(R.string.feature_goals_enter_number)
    AmountField(
        monthly, { monthly = it }, stringResource(R.string.feature_goals_saved_monthly, settings.currency), settings,
        placeholder = stringResource(R.string.feature_goals_as_usual, grouped(amountInput(plan.usual.coerceAtLeast(0), exponent))),
        problem = if (checked && wrongMonthly) stringResource(R.string.feature_goals_enter_amount) else null,
    )
    FormField(
        growth, { growth = it.take(6) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.feature_goals_growth)) },
        isError = checked && rate == null,
        supportingText = if (checked && rate == null) ({ Text(number) }) else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
    )
    FormField(
        born, { born = it.take(4) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.feature_goals_birth_year)) },
        placeholder = { Text(stringResource(CoreUiR.string.core_ui_optional)) },
        isError = checked && wrongYear,
        supportingText = if (checked && wrongYear) ({ Text(number) }) else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { save() }),
    )
    SheetEnd(saving, stringResource(DesignSystemR.string.designsystem_save), onSave = ::save)
}

/** A sheet with a title and a form. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    WalletSheet(onDismiss, rememberModalBottomSheetState(skipPartiallyExpanded = true)) { SheetContent(title, content) }
}

@Composable
internal fun SheetContent(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        content()
    }
}

/** A field that's only asked for sometimes: it opens and closes in place. */
@Composable
private fun ColumnScope.Asked(visible: Boolean, content: @Composable () -> Unit) = AnimatedVisibility(
    visible,
    enter = expandVertically(WalletMotion.piece()) + fadeIn(WalletMotion.fadeIn()),
    exit = shrinkVertically(WalletMotion.piece()) + fadeOut(WalletMotion.fadeOut()),
) { content() }

/** A sheet's change on its way: whether it is, and why the last one couldn't be made. */
@Stable
private class Saving(private val scope: CoroutineScope, private val onDone: () -> Unit) {
    var busy by mutableStateOf(false)
        private set
    var failed by mutableStateOf<ChangeResult?>(null)
        private set

    fun run(then: () -> Unit = {}, change: suspend () -> ChangeResult) {
        if (busy) return
        busy = true
        failed = null
        scope.launch {
            val result = change()
            busy = false
            if (result == ChangeResult.Saved) {
                onDone()
                then()
            } else {
                failed = result
            }
        }
    }
}

@Composable
private fun rememberSaving(onDone: () -> Unit): Saving {
    val scope = rememberCoroutineScope()
    val done by rememberUpdatedState(onDone)
    return remember(scope) { Saving(scope) { done() } }
}

/** Why it couldn't be saved, and the buttons. */
@Composable
private fun SheetEnd(saving: Saving, label: String, onDelete: (() -> Unit)? = null, onSave: () -> Unit) {
    val why = when (val f = saving.failed) {
        ChangeResult.Offline -> stringResource(CoreUiR.string.core_ui_needs_connection)
        is ChangeResult.Refused -> serverText(f.message)
        else -> null
    }
    if (why != null) Text(why, color = WalletTheme.colors.danger, style = MaterialTheme.typography.bodySmall)
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (onDelete != null) TextButton(onDelete, enabled = !saving.busy) { Text(stringResource(DesignSystemR.string.designsystem_delete), color = WalletTheme.colors.danger) }
        Spacer(Modifier.weight(1f))
        Button(onSave, enabled = !saving.busy) { Text(label) }
    }
}
