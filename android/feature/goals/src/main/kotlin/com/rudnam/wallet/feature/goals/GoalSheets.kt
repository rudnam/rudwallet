package com.rudnam.wallet.feature.goals

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.Button
import com.rudnam.wallet.core.designsystem.component.FieldLabel
import com.rudnam.wallet.core.designsystem.component.FormField
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.Segmented
import com.rudnam.wallet.core.designsystem.component.SelectField
import com.rudnam.wallet.core.designsystem.component.Switch
import com.rudnam.wallet.core.designsystem.component.TitledSheet
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Goal
import com.rudnam.wallet.core.model.GoalFollows
import com.rudnam.wallet.core.model.GoalInput
import com.rudnam.wallet.core.model.Plan
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.model.WalletSettings
import com.rudnam.wallet.core.model.amountInput
import com.rudnam.wallet.core.model.parseAmount
import com.rudnam.wallet.core.ui.AmountField
import com.rudnam.wallet.core.ui.BigAmountField
import com.rudnam.wallet.core.ui.GlyphChoice
import com.rudnam.wallet.core.ui.MoneyScale
import com.rudnam.wallet.core.ui.MoneySlide
import com.rudnam.wallet.core.ui.R as CoreUiR
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.serverText
import com.rudnam.wallet.core.ui.whenReady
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
    TitledSheet(stringResource(if (goal == null) R.string.feature_goals_new else R.string.feature_goals_edit), onDone) { GoalForm(goal, wallet, actions, onDone, onDeleting, onDeleted) }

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
internal fun AddMoneySheet(goal: Goal, settings: WalletSettings, actions: GoalsActions, onDone: () -> Unit) = TitledSheet(stringResource(R.string.feature_goals_add_money), onDone) {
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

/** What's saved each month, and what comes of it as it's slid; how it grows, and when the user was born (for their age beside a year). */
@Composable
internal fun PlanSheet(plan: Plan, settings: WalletSettings, now: YearMonth, actions: GoalsActions, onDone: () -> Unit) =
    TitledSheet(stringResource(R.string.feature_goals_saving_monthly), onDone) { PlanForm(plan, settings, now, actions, onDone) }

/** The sheet's insides, apart from its window (screenshots). */
@Composable
internal fun ColumnScope.PlanForm(plan: Plan, settings: WalletSettings, now: YearMonth, actions: GoalsActions, onDone: () -> Unit) {
    val exponent = settings.currencyExponent
    val format = rememberMoneyFormat(settings)
    val colors = WalletTheme.colors
    val was = plan.settings
    val usual = was.usual.coerceAtLeast(0)
    // Until it's changed, it goes on following what's usual.
    var own by rememberSaveable { mutableStateOf(was.monthly != null) }
    var typed by rememberSaveable { mutableStateOf(amountInput(was.monthly ?: usual, exponent)) }
    var growth by rememberSaveable { mutableStateOf(BigDecimal.valueOf(was.growth.toLong(), 2).stripTrailingZeros().toPlainString()) }
    var born by rememberSaveable { mutableStateOf(was.birthYear?.toString().orEmpty()) }
    var checked by rememberSaveable { mutableStateOf(false) }
    val saving = rememberSaving(onDone)
    val each = parseAmount(typed, exponent)
    val rate = growth.trim().replace(',', '.').trimEnd('%', '％').toBigDecimalOrNull()?.movePointRight(2)?.setScale(0, RoundingMode.HALF_UP)?.toInt()
    val year = born.trim().toIntOrNull()
    val wrongYear = born.isNotBlank() && (year == null || year !in 1900..now.year)
    // Up to twice what's put aside now. It stays put while it's moved.
    val scale = remember { MoneyScale.reaching(maxOf(was.monthly ?: 0, usual, 50_000) * 2.0) }
    val then = remember(plan, each, rate, now) { plan.outlook(each ?: 0, rate?.takeIf { it in 0..2000 } ?: was.growth, now) }
    fun save() {
        checked = true
        if ((each != null || !own) && rate != null && !wrongYear) saving.run { actions.setPlan(if (own) each else null, rate, year) }
    }
    fun set(amount: Long, mine: Boolean = true) {
        typed = amountInput(amount, exponent)
        own = mine
    }
    Column {
        BigAmountField(typed, { if (it != typed) { typed = it; own = true } }, stringResource(R.string.feature_goals_saved_monthly, settings.currency), settings)
        val style = MaterialTheme.typography.bodyMedium
        Box(Modifier.heightIn(min = 28.dp), contentAlignment = Alignment.CenterStart) {
            if (own && usual > 0 && each != usual) {
                Text(stringResource(R.string.feature_goals_use_usual, format.money(usual)), Modifier.clickable(role = Role.Button) { set(usual, mine = false) }, style = style, color = colors.goal)
            } else if (usual > 0) {
                Text(stringResource(R.string.feature_goals_your_usual), style = style, color = colors.muted)
            }
        }
        if (checked && own && each == null) Text(stringResource(R.string.feature_goals_enter_amount), color = colors.danger, style = MaterialTheme.typography.bodySmall)
    }
    MoneySlide(stringResource(R.string.feature_goals_each_month), each ?: 0, scale.max, scale.step, format.money(each ?: 0), { set(it) })
    Column {
        for ((id, ready) in then.ready) {
            Result(
                plan.goals.first { it.id == id }.name,
                if (ready != null) whenReady(ready, was.copy(birthYear = year?.takeIf { !wrongYear }), format, now) else stringResource(R.string.feature_goals_no_date),
            )
            RowDivider(start = 0.dp)
        }
        Result(stringResource(R.string.feature_goals_ten_years), format.money(then.inTenYears))
    }
    Column(Modifier.background(colors.sunken, MaterialTheme.shapes.small)) {
        Setting(stringResource(R.string.feature_goals_growth), growth, { growth = it.take(6) }, KeyboardType.Decimal, ImeAction.Next)
        RowDivider(end = PageMargin)
        Setting(stringResource(R.string.feature_goals_birth_year), born, { born = it.take(4) }, KeyboardType.Number, ImeAction.Done, stringResource(CoreUiR.string.core_ui_optional))
    }
    if (checked && (rate == null || wrongYear)) Text(stringResource(R.string.feature_goals_enter_number), color = colors.danger, style = MaterialTheme.typography.bodySmall)
    SheetEnd(saving, stringResource(DesignSystemR.string.designsystem_save), onSave = ::save)
}

/** One thing that comes of it. */
@Composable
private fun Result(name: String, value: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

/** A setting that's typed at the end of its own row. */
@Composable
private fun Setting(label: String, value: String, onValueChange: (String) -> Unit, keyboard: KeyboardType, imeAction: ImeAction, placeholder: String = "") {
    val colors = WalletTheme.colors
    val style = MaterialTheme.typography.titleSmall.copy(color = colors.text, textAlign = TextAlign.End)
    BasicTextField(
        value, onValueChange, Modifier.fillMaxWidth(),
        textStyle = style,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = imeAction),
        cursorBrush = SolidColor(colors.text),
    ) { field ->
        Row(Modifier.heightIn(min = 50.dp).padding(horizontal = PageMargin), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Box(Modifier.weight(1f), propagateMinConstraints = true) {
                if (value.isEmpty()) Text(placeholder, Modifier.fillMaxWidth(), style = style, color = colors.muted)
                field()
            }
        }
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
