package com.rudnam.wallet.feature.start

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.Cta
import com.rudnam.wallet.core.designsystem.component.FactRow
import com.rudnam.wallet.core.designsystem.component.FlowHeading
import com.rudnam.wallet.core.designsystem.component.FlowLayout
import com.rudnam.wallet.core.designsystem.component.FormField
import com.rudnam.wallet.core.designsystem.component.IconCircle
import com.rudnam.wallet.core.designsystem.component.IconRowInset
import com.rudnam.wallet.core.designsystem.component.Pill
import com.rudnam.wallet.core.designsystem.component.Pills
import com.rudnam.wallet.core.designsystem.component.QuietCta
import com.rudnam.wallet.core.designsystem.component.RollingAmount
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.stepTransition
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.bigFigures
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.ui.AccountMark
import com.rudnam.wallet.core.ui.AccountRowInset
import com.rudnam.wallet.core.ui.AmountSheet
import com.rudnam.wallet.core.ui.BigAmount
import com.rudnam.wallet.core.ui.CurrencySheet
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.MoneySlider
import com.rudnam.wallet.core.ui.NumberPad
import com.rudnam.wallet.core.ui.R as UiR
import com.rudnam.wallet.core.ui.goalGlyph
import com.rudnam.wallet.core.ui.kindColor
import com.rudnam.wallet.core.ui.pressKey
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.serverText
import com.rudnam.wallet.core.ui.suggestedCurrencies
import com.rudnam.wallet.core.ui.typedAmount
import java.time.YearMonth
import kotlin.math.abs

@Composable
internal fun StartDestination(onSignIn: () -> Unit, onSignUp: () -> Unit, viewModel: StartViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.signUp.collect { onSignUp() } }
    StartScreen(state, viewModel, onSignIn)
}

@Composable
internal fun StartScreen(state: StartUiState, actions: StartActions, onSignIn: () -> Unit, now: YearMonth = YearMonth.now()) {
    val format = rememberMoneyFormat(state.settings)
    var choosing by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf<Place?>(null) }
    var saving by rememberSaveable { mutableStateOf(false) }
    val currency: @Composable () -> Unit = { CurrencyPill(state.currency) { choosing = true } }
    val name = state.kind?.let { if (it == GoalKind.Other) state.name.trim() else stringResource(it.label) }.orEmpty()
    val places = Place.entries.associateWith { stringResource(it.label) }
    val finish = { actions.finish(name, places) }

    BackHandler(state.step != StartStep.What, actions::back)
    AnimatedContent(
        state.step,
        Modifier.fillMaxSize().background(WalletTheme.colors.ground),
        transitionSpec = { stepTransition(forward = targetState > initialState) },
        label = "start-step",
    ) { step ->
        when (step) {
            StartStep.What -> What(state, actions, onSignIn)
            StartStep.Name -> Name(state, actions)
            StartStep.Amount -> Amount(state, name, format, actions, currency)
            StartStep.Have -> Have(state, format, actions, currency, onAsk = { asking = it }, onFinish = finish)
            StartStep.Plan -> Plan(state, name, format, now, actions, onSaved = { saving = true }, onFinish = finish)
        }
    }

    if (choosing) CurrencySheet(state.currency, suggestedCurrencies(listOf(state.guess), null), actions::setCurrency, onDismiss = { choosing = false })
    if (saving) AmountSheet(stringResource(R.string.feature_start_saved), state.saved.takeIf { it > 0 }, state.settings, actions::setSaved, onDismiss = { saving = false }, max = state.amount)
    asking?.let { place ->
        AmountSheet(
            stringResource(if (place.owed) R.string.feature_start_owe else place.label), state.has[place]?.let(::abs), state.settings,
            onDone = { actions.has(place, it) }, onDismiss = { asking = null },
        )
    }
}

@Composable
private fun What(state: StartUiState, actions: StartActions, onSignIn: () -> Unit) {
    val colors = WalletTheme.colors
    FlowLayout(
        lead = { Image(painterResource(DesignSystemR.drawable.core_designsystem_logo), contentDescription = null, Modifier.size(40.dp).clip(RoundedCornerShape(11.dp))) },
        action = {
            TextButton(if (state.inside) actions::skip else onSignIn, enabled = !state.busy, colors = ButtonDefaults.textButtonColors(contentColor = colors.text)) {
                Text(stringResource(if (state.inside) R.string.feature_start_skip else R.string.feature_start_sign_in), style = MaterialTheme.typography.titleSmall)
            }
        },
        foot = {
            Failed(state.failed)
            QuietCta(stringResource(R.string.feature_start_just_track), { actions.choose(null) })
        },
    ) {
        FlowHeading(stringResource(R.string.feature_start_what))
        WalletPanel(Modifier.fillMaxWidth()) {
            GoalKind.entries.forEachIndexed { i, kind ->
                if (i > 0) RowDivider(start = IconRowInset)
                WalletListItem(
                    headline = { Text(stringResource(kind.label), style = MaterialTheme.typography.titleSmall) },
                    Modifier.clickable(role = Role.Button) { actions.choose(kind) },
                    leading = { IconCircle(goalGlyph(kind.icon), colors.goalFill) },
                    trailing = { LineIcon(WalletIcons.chevron, contentDescription = null, tint = colors.muted, size = 18.dp) },
                    minHeight = 64.dp,
                )
            }
        }
    }
}

@Composable
private fun Name(state: StartUiState, actions: StartActions) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(focus) { focus.requestFocus() }
    val label = stringResource(R.string.feature_start_name)
    FlowLayout(
        onBack = actions::back,
        foot = { Cta(stringResource(R.string.feature_start_next), actions::next, enabled = state.name.isNotBlank()) },
    ) {
        FlowHeading(stringResource(R.string.feature_start_what))
        FormField(
            state.name,
            actions::setName,
            Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(focus).semantics { contentDescription = label },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleLarge,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { actions.next() }),
        )
    }
}

@Composable
private fun Amount(state: StartUiState, name: String, format: MoneyFormat, actions: StartActions, currency: @Composable () -> Unit) {
    val question = stringResource(R.string.feature_start_how_much)
    FlowLayout(
        onBack = actions::back,
        head = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        action = currency,
        foot = { Cta(stringResource(R.string.feature_start_next), actions::next, enabled = state.amount > 0) },
        pad = { NumberPad(state.exponent > 0, { actions.type(pressKey(state.typed, it, state.exponent)) }) },
        centered = true,
    ) {
        Text(question, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, color = WalletTheme.colors.muted, textAlign = TextAlign.Center)
        BigAmount(state.typed, format, question, size = 52f)
        Pills(Modifier.padding(top = 8.dp)) {
            for (amount in (state.kind ?: GoalKind.Other).amounts(state.currency, state.exponent)) {
                Pill(format.money(amount), { actions.type(typedAmount(amount, state.exponent)) })
            }
        }
    }
}

@Composable
private fun Have(state: StartUiState, format: MoneyFormat, actions: StartActions, currency: @Composable () -> Unit, onAsk: (Place) -> Unit, onFinish: () -> Unit) {
    val colors = WalletTheme.colors
    FlowLayout(
        onBack = actions::back,
        action = currency,
        foot = {
            Failed(state.failed)
            Cta(stringResource(R.string.feature_start_next), { if (state.kind == null) onFinish() else actions.next() }, enabled = !state.busy)
        },
    ) {
        FlowHeading(stringResource(R.string.feature_start_have))
        RollingAmount(
            state.total, { format.money(it) }, MaterialTheme.typography.displayMedium.copy(fontSize = 43.sp, lineHeight = 52.sp).bigFigures(),
            Modifier.padding(horizontal = 4.dp).padding(bottom = 6.dp), name = "start-total",
        )
        WalletPanel(Modifier.fillMaxWidth()) {
            state.places.forEachIndexed { i, place ->
                if (i > 0) RowDivider(start = AccountRowInset)
                val has = state.has[place]
                WalletListItem(
                    headline = { Text(stringResource(place.label), style = MaterialTheme.typography.titleSmall) },
                    Modifier.clickable(role = Role.Button) { onAsk(place) },
                    leading = { AccountMark(kindColor(place.kind), place.kind) },
                    trailing = {
                        if (has == null) Text(stringResource(R.string.feature_start_add), color = colors.muted)
                        else Text(format.money(has), style = MaterialTheme.typography.titleSmall.figures())
                    },
                    minHeight = 58.dp,
                )
            }
        }
    }
}

@Composable
private fun Plan(state: StartUiState, name: String, format: MoneyFormat, now: YearMonth, actions: StartActions, onSaved: () -> Unit, onFinish: () -> Unit) {
    val kind = state.kind ?: return
    val colors = WalletTheme.colors
    val each = state.each
    val month = now.plusMonths((state.left + each - 1) / each)
    // Years away, the year is enough.
    val soon = month < now.plusMonths(36)
    val ready = format.date(month.atDay(1), if (soon) "yMMMM" else "y")
    FlowLayout(
        onBack = actions::back,
        foot = {
            Failed(state.failed)
            Cta(stringResource(R.string.feature_start_save_plan), onFinish, enabled = !state.busy)
        },
    ) {
        FlowHeading(
            when {
                state.left <= 0 -> stringResource(R.string.feature_start_already)
                kind == GoalKind.Other -> stringResource(kind.title, name, ready)
                else -> stringResource(kind.title, ready)
            },
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        WalletPanel(Modifier.fillMaxWidth()) {
            Road(
                kind.icon,
                share = state.left.toFloat() / each / kind.months,
                label = if (state.left <= 0) "" else format.date(month.atDay(1), if (soon) "yMMM" else "y"),
                Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 12.dp),
            )
        }
        if (state.left > 0) {
            val scale = kind.scale(state.amount)
            MoneySlider(stringResource(R.string.feature_start_each_month), each, scale.max, scale.step, format, { actions.setMonthly(maxOf(scale.step, it)) })
        }
        WalletPanel(Modifier.fillMaxWidth()) {
            val saved = stringResource(R.string.feature_start_saved)
            val row = Modifier.clickable(role = Role.Button, onClick = onSaved)
            if (state.saved > 0) FactRow(saved, format.money(state.saved), row) else FactRow(saved, stringResource(R.string.feature_start_add), row, color = colors.muted)
        }
    }
}

@Composable
private fun CurrencyPill(code: String, onClick: () -> Unit) = Pill(code, onClick, description = stringResource(R.string.feature_start_currency, code))

/** What stands in the way of going on. */
@Composable
private fun Failed(failed: ChangeResult?) {
    val text = when (failed) {
        ChangeResult.Offline -> stringResource(UiR.string.core_ui_needs_connection)
        is ChangeResult.Refused -> serverText(failed.message)
        else -> return
    }
    Text(text, Modifier.fillMaxWidth().padding(bottom = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = WalletTheme.colors.danger, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
}
