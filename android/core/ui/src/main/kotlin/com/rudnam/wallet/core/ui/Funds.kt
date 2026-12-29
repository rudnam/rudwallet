package com.rudnam.wallet.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.Button
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.Fund
import com.rudnam.wallet.core.model.FundDraft
import com.rudnam.wallet.core.model.FundInput
import com.rudnam.wallet.core.model.FundProblem
import com.rudnam.wallet.core.model.MarketFund
import com.rudnam.wallet.core.model.WalletSettings
import com.rudnam.wallet.core.model.changed
import com.rudnam.wallet.core.model.fields
import com.rudnam.wallet.core.model.newFund
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.rudnam.wallet.core.designsystem.R as DesignSystemR

/** How saving a fund went, for its sheet. */
sealed interface FundSaved {
    data object Done : FundSaved

    data object Offline : FundSaved

    /** The server's reason. */
    data class Refused(val message: String) : FundSaved
}

/**
 * A fund added to an investment account: found by name ([search]), whose
 * price is then looked up, or named by hand and worth what the user says.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddFundSheet(settings: WalletSettings, search: suspend (String) -> List<MarketFund>, onSave: suspend (FundInput) -> FundSaved, onDismiss: () -> Unit) {
    FundSheet(onDismiss) { AddFundContent(settings, search, onSave, onDismiss) }
}

/** A fund held: what it's worth now (one without a price to look up), its name, what's held and what was put in; or deleting it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditFundSheet(
    fund: Fund,
    settings: WalletSettings,
    onSave: suspend (FundInput, value: Long?) -> FundSaved,
    onDelete: suspend () -> FundSaved,
    onDismiss: () -> Unit,
) {
    FundSheet(onDismiss) { EditFundContent(fund, settings, onSave, onDelete, onDismiss) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FundSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = WalletTheme.colors.surface) {
        Box(Modifier.navigationBarsPadding().imePadding()) { content() }
    }
}

/** [AddFundSheet]'s insides, apart from its window, so they can be drawn on their own (screenshots). */
@Composable
fun AddFundContent(
    settings: WalletSettings,
    search: suspend (String) -> List<MarketFund>,
    onSave: suspend (FundInput) -> FundSaved,
    onDone: () -> Unit,
    initialQuery: String = "",
    initialPicked: MarketFund? = null,
) {
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var pickedCode by rememberSaveable { mutableStateOf(initialPicked?.code) }
    var pickedName by rememberSaveable { mutableStateOf(initialPicked?.name.orEmpty()) }
    var units by rememberSaveable { mutableStateOf("") }
    var worth by rememberSaveable { mutableStateOf("") }
    var putIn by rememberSaveable { mutableStateOf("") }
    val picked = pickedCode?.let { MarketFund(it, pickedName) }
    fun pick(fund: MarketFund) {
        pickedCode = fund.code
        pickedName = fund.name
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Title(stringResource(R.string.core_ui_add_fund))
        if (picked == null) {
            FundSearch(query, { query = it }, search, ::pick)
        } else {
            Panel {
                DetailRow(stringResource(R.string.core_ui_fund_name)) { Text(picked.name, style = MaterialTheme.typography.bodyMedium) }
                HorizontalDivider(color = WalletTheme.colors.border)
                if (picked.code.isNotEmpty()) {
                    NumberRow(stringResource(R.string.core_ui_units_held), units, 0) { units = it }
                } else {
                    NumberRow(stringResource(R.string.core_ui_worth_now), worth, settings.currencyExponent) { worth = it }
                }
                HorizontalDivider(color = WalletTheme.colors.border)
                NumberRow(stringResource(R.string.core_ui_put_in), putIn, settings.currencyExponent) { putIn = it }
            }
            SaveRow(settings, onDone) {
                when (val draft = newFund(picked, units, worth, putIn, settings.currencyExponent)) {
                    is FundDraft.Ready -> null to suspend { onSave(draft.input) }
                    is FundDraft.Wrong -> draft.problem to null
                }
            }
        }
    }
}

/** A name typed, and the funds it finds; the last row uses the name as it is. The list keeps its height as they come. */
@Composable
private fun FundSearch(query: String, onQuery: (String) -> Unit, search: suspend (String) -> List<MarketFund>, onPick: (MarketFund) -> Unit) {
    var found by remember { mutableStateOf(emptyList<MarketFund>()) }
    val typed = query.trim()
    LaunchedEffect(typed) {
        if (typed.isEmpty()) {
            found = emptyList()
        } else {
            delay(150)
            found = search(typed)
        }
    }
    Panel {
        val name = stringResource(R.string.core_ui_fund_name)
        DetailRow(name) {
            InlineField(query, { onQuery(it.take(100)) }, name, "", KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Search))
        }
        LazyColumn(Modifier.fillMaxWidth().height(288.dp)) {
            items(found, key = { it.code }) { f -> Offer(f.name) { onPick(f) } }
            if (typed.isNotEmpty()) item(key = "typed") { Offer(stringResource(R.string.core_ui_use_name, typed)) { onPick(MarketFund("", typed)) } }
        }
    }
}

@Composable
private fun Offer(text: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        HorizontalDivider(color = WalletTheme.colors.border)
        Text(text, Modifier.padding(horizontal = 14.dp, vertical = 14.dp), style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Paragraph), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** [EditFundSheet]'s insides. */
@Composable
fun EditFundContent(fund: Fund, settings: WalletSettings, onSave: suspend (FundInput, value: Long?) -> FundSaved, onDelete: suspend () -> FundSaved, onDone: () -> Unit) {
    val exponent = settings.currencyExponent
    val shown = remember(fund.id) { fund.fields(exponent) }
    var name by rememberSaveable { mutableStateOf(shown.name) }
    var worth by rememberSaveable { mutableStateOf(shown.worth) }
    var units by rememberSaveable { mutableStateOf(shown.units) }
    var putIn by rememberSaveable { mutableStateOf(shown.putIn) }
    var asking by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<(suspend () -> FundSaved)?>(null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Title(fund.name)
        if (!fund.priced) WorthNow(worth, settings) { worth = it }
        Panel {
            val label = stringResource(R.string.core_ui_fund_name)
            DetailRow(label) { InlineField(name, { name = it.take(100) }, label, "", KeyboardOptions(imeAction = ImeAction.Next)) }
            if (fund.priced) {
                HorizontalDivider(color = WalletTheme.colors.border)
                NumberRow(stringResource(R.string.core_ui_units_held), units, 0) { units = it }
            }
            HorizontalDivider(color = WalletTheme.colors.border)
            NumberRow(stringResource(R.string.core_ui_put_in), putIn, exponent) { putIn = it }
        }
        SaveRow(settings, onDone, onDelete = { asking = true }, also = deleting, alsoDone = { deleting = null }) {
            when (val draft = fund.changed(shown.copy(name = name, worth = worth, units = units, putIn = putIn), exponent)) {
                is FundDraft.Ready -> null to suspend { onSave(draft.input, draft.value) }
                is FundDraft.Wrong -> draft.problem to null
            }
        }
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            text = { Text(stringResource(R.string.core_ui_delete_fund, fund.name)) },
            confirmButton = {
                TextButton(onClick = {
                    asking = false
                    deleting = onDelete
                }) { Text(stringResource(DesignSystemR.string.designsystem_delete), color = WalletTheme.colors.danger) }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(DesignSystemR.string.designsystem_cancel)) } },
        )
    }
}

/** What a fund is worth, typed as large as an amount on the record sheet. */
@Composable
private fun WorthNow(worth: String, settings: WalletSettings, onChange: (String) -> Unit) {
    val colors = WalletTheme.colors
    val label = stringResource(R.string.core_ui_worth_now)
    val format = rememberMoneyFormat(settings)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.muted)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(format.symbol, style = MaterialTheme.typography.headlineMedium, color = colors.muted, modifier = Modifier.padding(end = 4.dp, bottom = 4.dp))
            BasicTextField(
                value = worth,
                onValueChange = { onChange(it.take(20)) },
                singleLine = true,
                textStyle = MaterialTheme.typography.displayMedium.figures().copy(color = colors.text, textAlign = TextAlign.Start),
                cursorBrush = SolidColor(colors.action),
                keyboardOptions = numberKeyboard(settings.currencyExponent),
                modifier = Modifier.width(IntrinsicSize.Min).semantics { contentDescription = label },
            )
        }
    }
}

private fun numberKeyboard(exponent: Int) = KeyboardOptions(keyboardType = if (exponent == 0) KeyboardType.Number else KeyboardType.Decimal, imeAction = ImeAction.Done)

@Composable
private fun Title(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = WalletTheme.colors.sunken.copy(alpha = 0.55f)) { Column { content() } }
}

@Composable
private fun NumberRow(label: String, value: String, exponent: Int, onChange: (String) -> Unit) {
    DetailRow(label) { InlineField(value, { onChange(it.take(20)) }, label, stringResource(R.string.core_ui_optional), numberKeyboard(exponent)) }
}

/**
 * Save on the right (and Delete on the left, for a fund there is), with why
 * it couldn't above them. [check] says what's wrong as typed, or what saving
 * does; [also] is another change to make now (a delete that was confirmed).
 */
@Composable
private fun SaveRow(
    settings: WalletSettings,
    onDone: () -> Unit,
    onDelete: (() -> Unit)? = null,
    also: (suspend () -> FundSaved)? = null,
    alsoDone: () -> Unit = {},
    check: () -> Pair<FundProblem?, (suspend () -> FundSaved)?>,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<FundProblem?>(null) }
    var failed by remember { mutableStateOf<FundSaved?>(null) }
    suspend fun run(what: suspend () -> FundSaved) {
        busy = true
        val result = what()
        busy = false
        if (result == FundSaved.Done) onDone() else failed = result
    }
    LaunchedEffect(also) {
        if (also != null) {
            run(also)
            alsoDone()
        }
    }
    val said = problem?.let { stringResource(it.text(settings.currencyExponent)) } ?: when (val f = failed) {
        FundSaved.Offline -> stringResource(R.string.core_ui_needs_connection)
        is FundSaved.Refused -> serverText(f.message)
        else -> null
    }
    if (said != null) Text(said, color = WalletTheme.colors.danger, style = MaterialTheme.typography.bodySmall)
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (onDelete != null) {
            TextButton(onClick = onDelete, enabled = !busy) { Text(stringResource(DesignSystemR.string.designsystem_delete), color = WalletTheme.colors.danger) }
        }
        Box(Modifier.weight(1f))
        Button(
            onClick = {
                val (wrong, save) = check()
                problem = wrong
                failed = null
                if (save != null) scope.launch { run(save) }
            },
            enabled = !busy,
        ) { Text(stringResource(DesignSystemR.string.designsystem_save)) }
    }
}

private fun FundProblem.text(exponent: Int) = when (this) {
    FundProblem.NoAmount -> if (exponent == 0) R.string.core_ui_no_amount_yen else R.string.core_ui_no_amount_cents
    FundProblem.BadUnits -> R.string.core_ui_bad_units
    FundProblem.NoCost -> R.string.core_ui_no_cost
    FundProblem.NoUnits -> R.string.core_ui_no_units
    FundProblem.NoName -> R.string.core_ui_no_name
}
