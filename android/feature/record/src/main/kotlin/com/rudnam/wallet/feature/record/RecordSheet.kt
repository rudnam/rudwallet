package com.rudnam.wallet.feature.record

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.Button
import com.rudnam.wallet.core.designsystem.component.Cta
import com.rudnam.wallet.core.designsystem.component.FieldLabel
import com.rudnam.wallet.core.designsystem.component.ListLeadingSize
import com.rudnam.wallet.core.designsystem.component.Notice
import com.rudnam.wallet.core.designsystem.component.NoticeTone
import com.rudnam.wallet.core.designsystem.component.Segmented
import com.rudnam.wallet.core.designsystem.component.WalletSheet
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.FundInput
import com.rudnam.wallet.core.model.MarketFund
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.model.unitsInput
import com.rudnam.wallet.core.ui.AmountSheet
import com.rudnam.wallet.core.ui.BigAmount
import com.rudnam.wallet.core.ui.CategoryIcon
import com.rudnam.wallet.core.ui.CategoryPickerExtra
import com.rudnam.wallet.core.ui.CategoryPickerSheet
import com.rudnam.wallet.core.ui.DetailRow
import com.rudnam.wallet.core.ui.FundSaved
import com.rudnam.wallet.core.ui.InlineField
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.R as UiR
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.serverText
import com.rudnam.wallet.core.ui.typedAmount
import java.time.Instant
import kotlinx.coroutines.launch

@Composable
internal fun RecordSheetDestination(onDone: () -> Unit, viewModel: RecordViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val finished by viewModel.finished.collectAsStateWithLifecycle()
    // The navigation dialog only hosts the sheet, which has its own scrim.
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect { window?.setDimAmount(0f) }
    LaunchedEffect(finished, state) { if (finished || state == RecordUiState.Missing) onDone() }

    val ready = state as? RecordUiState.Ready ?: return
    val haptics = rememberHaptics()
    LaunchedEffect(finished) { if (finished) haptics.success() }
    RecordSheet(
        state = ready,
        actions = object : RecordActions {
            override fun kind(kind: TransactionKind) { haptics.select(); viewModel.setKind(kind) }
            override fun amount(amount: String) = viewModel.setAmount(amount)
            override fun pickCategory(id: Long?) { haptics.select(); viewModel.pickCategory(id) }
            override fun allCategories(show: Boolean) = viewModel.showAllCategories(show)
            override fun payee(payee: String) = viewModel.setPayee(payee)
            override fun account(id: Long) { haptics.select(); viewModel.setAccount(id) }
            override fun toAccount(id: Long) { haptics.select(); viewModel.setToAccount(id) }
            override fun fund(id: Long?) { haptics.select(); viewModel.setFund(id) }
            override fun units(units: String) = viewModel.setUnits(units)
            override suspend fun searchFunds(query: String) = viewModel.searchFunds(query)
            override suspend fun addFund(input: FundInput) = viewModel.addFund(input)
            override fun time(at: Instant) = viewModel.setTime(at)
            override fun note(note: String) = viewModel.setNote(note)
            override fun addTag(text: String) = viewModel.addTag(text)
            override fun removeTag(tag: String) = viewModel.removeTag(tag)
            override fun save() { if (!viewModel.save()) haptics.error() }
            override fun confirmChanges() = viewModel.confirmChanges()
            override fun cancelChanges() = viewModel.cancelChanges()
            override fun askDelete() = viewModel.askDelete()
            override fun cancelDelete() = viewModel.cancelDelete()
            override fun delete() = viewModel.delete()
        },
        onDismiss = onDone,
    )
}

/** What the sheet's controls do. */
internal interface RecordActions {
    fun kind(kind: TransactionKind)
    /** As typed, or empty for none. */
    fun amount(amount: String)
    /** A category picked from the picker (or null to clear it). */
    fun pickCategory(id: Long?)
    /** Opens or closes the picker with all the categories. */
    fun allCategories(show: Boolean)
    fun payee(payee: String)
    fun account(id: Long)
    fun toAccount(id: Long)
    /** The fund a transfer buys or sells, or null for none. */
    fun fund(id: Long?)
    fun units(units: String)
    suspend fun searchFunds(query: String): List<MarketFund>
    suspend fun addFund(input: FundInput): FundSaved
    fun time(at: Instant)
    fun note(note: String)
    fun addTag(text: String)
    fun removeTag(tag: String)
    fun save()
    fun confirmChanges()
    fun cancelChanges()
    fun askDelete()
    fun cancelDelete()
    fun delete()
}

/** A record's form: everything about it, to change, or to check before it counts. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun RecordSheet(state: RecordUiState.Ready, actions: RecordActions, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val closeSheet: () -> Unit = {
        scope.launch { sheet.hide() }.invokeOnCompletion {
            if (!sheet.isVisible) onDismiss()
        }
    }
    val baseMotion = MaterialTheme.motionScheme
    val snappySheetMotion = remember(baseMotion) {
        object : MotionScheme by baseMotion {
            override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 1400f)
        }
    }
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme,
        motionScheme = snappySheetMotion,
        shapes = MaterialTheme.shapes,
        typography = MaterialTheme.typography,
    ) {
        WalletSheet(
            onDismissRequest = onDismiss,
            modifier = Modifier.statusBarsPadding().padding(top = 48.dp),
            sheetState = sheet,
            contentWindowInsets = { WindowInsets(0) },
            dragHandle = {
                Box(
                    Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(WalletTheme.colors.muted.copy(alpha = 0.35f)),
                    )
                }
            },
        ) {
            RecordSheetContent(state, actions, onClose = closeSheet)
        }
    }
    if (state.pickingCategory) {
        CategoryPickerSheet(
            wallet = state.wallet,
            kind = CategoryKind.entries.firstOrNull { it.apiName == state.form.kind.apiName },
            selectedId = state.form.categoryId,
            onPick = { actions.pickCategory(it.id) },
            onDismiss = { actions.allCategories(false) },
            extras = listOf(
                CategoryPickerExtra(
                    label = stringResource(R.string.feature_record_none),
                    selected = state.form.categoryId == null,
                    onPick = { actions.pickCategory(null) },
                ),
            ),
        )
    }
    state.confirming?.let { ChangesDialog(it, state.wallet, actions) }
    if (state.confirmingDelete) {
        AlertDialog(
            onDismissRequest = actions::cancelDelete,
            title = { Text(stringResource(R.string.feature_record_delete_ask)) },
            confirmButton = {
                TextButton(onClick = actions::delete) { Text(stringResource(DesignSystemR.string.designsystem_delete), color = WalletTheme.colors.danger) }
            },
            dismissButton = { TextButton(onClick = actions::cancelDelete) { Text(stringResource(DesignSystemR.string.designsystem_cancel)) } },
        )
    }
}

/** The sheet's insides, apart from its window, so they can be drawn on their own (previews, screenshots). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecordSheetContent(state: RecordUiState.Ready, actions: RecordActions, onClose: () -> Unit = {}) {
    val format = rememberMoneyFormat(state.wallet.settings)
    val colors = WalletTheme.colors
    val scrollState = rememberScrollState()
    val preventAccidentalDismiss = remember(scrollState) {
        object : NestedScrollConnection {
            private var flingStartedScrolled = false

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (source == NestedScrollSource.UserInput && available.y > 0f && consumed.y != 0f) available else Offset.Zero

            override suspend fun onPreFling(available: Velocity): Velocity {
                flingStartedScrolled = scrollState.value > 0
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val block = flingStartedScrolled
                flingStartedScrolled = false
                return if (block && available.y > 0f) available else Velocity.Zero
            }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(if (state.reviewing) R.string.feature_record_review else R.string.feature_record_edit),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            TextButton(onClick = actions::askDelete, enabled = !state.busy) {
                Text(stringResource(DesignSystemR.string.designsystem_delete), color = colors.danger)
            }
            Surface(
                onClick = onClose,
                modifier = Modifier.size(36.dp),
                shape = CircleShape,
                color = Color.Transparent,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    LineIcon(
                        WalletIcons.close,
                        contentDescription = stringResource(R.string.feature_record_close),
                        tint = colors.muted,
                        size = 20.dp,
                    )
                }
            }
        }
        val dividerAlpha by animateFloatAsState(if (scrollState.canScrollBackward) 1f else 0f, label = "record-divider")
        HorizontalDivider(Modifier.alpha(dividerAlpha), color = colors.border)
        Column(
            Modifier
                .weight(1f, fill = false)
                .nestedScroll(preventAccidentalDismiss)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Notices(state)
            Segmented(
                listOf(
                    TransactionKind.Expense to stringResource(R.string.feature_record_expense),
                    TransactionKind.Income to stringResource(R.string.feature_record_income),
                    TransactionKind.Transfer to stringResource(R.string.feature_record_transfer),
                ),
                state.form.kind, actions::kind, description = stringResource(R.string.feature_record_type),
            )
            Amount(state, format, actions::amount)
            AnimatedVisibility(
                visible = state.form.kind != TransactionKind.Transfer,
                enter = expandVertically(WalletMotion.piece()) + fadeIn(WalletMotion.fadeIn()),
                exit = shrinkVertically(WalletMotion.piece()) + fadeOut(WalletMotion.fadeOut()),
            ) {
                CategoryRail(state, actions)
            }
            Details(state, format, actions)
            Spacer(Modifier.height(12.dp))
        }
        Problem(state)
        Cta(
            stringResource(if (state.reviewing) R.string.feature_record_confirm else DesignSystemR.string.designsystem_save),
            actions::save,
            Modifier.navigationBarsPadding().imePadding().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 14.dp),
            enabled = !state.busy,
        )
    }
}

@Composable
private fun Notices(state: RecordUiState.Ready) {
    val record = state.record
    if (record.duplicateOfId != null) Notice(stringResource(R.string.feature_record_duplicate), tone = NoticeTone.Attention)
    if (record.pending != null) {
        val refused = record.refusal
        Notice(
            if (refused != null) stringResource(R.string.feature_record_refused, serverText(refused)) else stringResource(R.string.feature_record_waiting),
            tone = if (refused != null) NoticeTone.Attention else NoticeTone.Info,
        )
    }
}

/** The amount; a tap types another. */
@Composable
private fun Amount(state: RecordUiState.Ready, format: MoneyFormat, onAmount: (String) -> Unit) {
    val settings = state.wallet.settings
    // A payment that came without one: that's the first thing to say.
    var typing by rememberSaveable { mutableStateOf(state.form.amount.isEmpty()) }
    val label = stringResource(R.string.feature_record_amount, settings.currency)
    BigAmount(
        state.form.amount, format, label,
        Modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button) { typing = true },
        size = 43f,
    )
    if (typing) {
        AmountSheet(
            stringResource(R.string.feature_record_amount_label), state.form.minorAmount(settings.currencyExponent), settings,
            onDone = { onAmount(typedAmount(it ?: 0, settings.currencyExponent)) },
            onDismiss = { typing = false },
        )
    }
}

@Composable
private fun CategoryRail(state: RecordUiState.Ready, actions: RecordActions) {
    val colors = WalletTheme.colors
    val kindName = state.form.kind.apiName
    val chosen = state.wallet.category(state.form.categoryId)?.takeIf { it.kind.apiName == kindName }
    val mains = state.wallet.categories.filter { it.kind.apiName == kindName && it.parentId == null }
    val quick = if (chosen == null) mains.take(4) else (listOf(chosen) + mains.filter { it.id != chosen.id }).take(4)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (cat in quick) {
            val selected = cat.id == state.form.categoryId
            Column(
                Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.small)
                    .clickable { actions.pickCategory(if (selected) null else cat.id) }
                    .padding(vertical = 4.dp, horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CategoryIcon(cat, selected = selected)
                Text(
                    cat.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) colors.text else colors.muted,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(
            Modifier
                .weight(1f)
                .clip(MaterialTheme.shapes.small)
                .clickable { actions.allCategories(true) }
                .padding(vertical = 4.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                Modifier.size(ListLeadingSize).background(if (colors.isDark) colors.border else colors.sunken, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                LineIcon(WalletIcons.more, contentDescription = null, tint = colors.muted, size = 20.dp)
            }
            Text(
                stringResource(R.string.feature_record_all),
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Details(state: RecordUiState.Ready, format: MoneyFormat, actions: RecordActions) {
    val form = state.form
    val colors = WalletTheme.colors
    var tag by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().animateContentSize(WalletMotion.piece())) {
        HorizontalDivider(color = colors.border)
        if (form.kind != TransactionKind.Transfer) {
            PayeeRow(form.kind, form.payee, state.payeeSuggestions, actions::payee)
            HorizontalDivider(color = colors.border)
            AccountRow(stringResource(R.string.feature_record_account), state.wallet, form.accountId, actions::account)
        } else {
            AccountRow(stringResource(R.string.feature_record_from), state.wallet, form.accountId, actions::account)
            HorizontalDivider(color = colors.border)
            AccountRow(stringResource(R.string.feature_record_to), state.wallet, form.toAccountId, actions::toAccount)
        }
        state.invested?.let { FundRows(it, state, actions) }
        HorizontalDivider(color = colors.border)
        DateTimeRow(form.occurredAt, format, actions::time) { formatted, open ->
            DetailRow(stringResource(R.string.feature_record_date), Modifier.clickable(role = Role.Button, onClick = open)) {
                Text(formatted, style = MaterialTheme.typography.bodyMedium, color = colors.text)
            }
        }
        HorizontalDivider(color = colors.border)
        NoteRow(form.note, actions::note)
        HorizontalDivider(color = colors.border)
        TagRow(form.tags, state.tagSuggestions, tag, { tag = it }, actions::addTag, actions::removeTag)
    }
}

/** The fund a transfer into or out of [account] buys or sells, and how many, for one counted in units. */
@Composable
private fun FundRows(account: Account, state: RecordUiState.Ready, actions: RecordActions) {
    val colors = WalletTheme.colors
    var open by rememberSaveable { mutableStateOf(false) }
    HorizontalDivider(color = colors.border)
    DetailRow(stringResource(UiR.string.core_ui_fund), Modifier.clickable(role = Role.Button) { open = true }) {
        Text(
            state.fund?.name ?: stringResource(UiR.string.core_ui_no_fund),
            style = MaterialTheme.typography.bodyMedium,
            color = if (state.fund == null) colors.muted else colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (state.fund?.priced == true) {
        val units = stringResource(UiR.string.core_ui_units)
        HorizontalDivider(color = colors.border)
        DetailRow(units) {
            InlineField(state.form.units, actions::units, units, stringResource(R.string.feature_record_optional), KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done))
        }
    }
    FundChoice(open, account, state.wallet, state.fund?.id, actions::fund, actions::searchFunds, actions::addFund, onClose = { open = false })
}

@Composable
private fun Problem(state: RecordUiState.Ready) {
    val text = problemText(state.problem, state.serverMessage, state.wallet.settings.currencyExponent)
    AnimatedVisibility(
        visible = text != null,
        enter = expandVertically(WalletMotion.piece()) + fadeIn(WalletMotion.fadeIn()),
        exit = shrinkVertically(WalletMotion.piece()) + fadeOut(WalletMotion.fadeOut()),
    ) {
        Text(
            text.orEmpty(),
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color = WalletTheme.colors.danger,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** "Save changes?": what an edit changes, old struck through beside new. */
@Composable
private fun ChangesDialog(changes: List<Change>, wallet: Wallet, actions: RecordActions) {
    val format = rememberMoneyFormat(wallet.settings)
    AlertDialog(
        onDismissRequest = actions::cancelChanges,
        title = { Text(stringResource(R.string.feature_record_changes_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (c in changes) {
                    Column {
                        FieldLabel(stringResource(c.field.label()))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(describe(c.before, wallet, format), style = MaterialTheme.typography.bodyMedium, color = WalletTheme.colors.muted, textDecoration = TextDecoration.LineThrough)
                            LineIcon(WalletIcons.level, contentDescription = null, size = 16.dp, tint = WalletTheme.colors.muted)
                            Text(describe(c.after, wallet, format), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = actions::confirmChanges) { Text(stringResource(R.string.feature_record_changes_save)) } },
        dismissButton = { TextButton(onClick = actions::cancelChanges) { Text(stringResource(R.string.feature_record_back)) } },
    )
}

private fun Change.Field.label(): Int = when (this) {
    Change.Field.Type -> R.string.feature_record_type
    Change.Field.Amount -> R.string.feature_record_amount_label
    Change.Field.Category -> R.string.feature_record_category
    Change.Field.Payee -> R.string.feature_record_payee
    Change.Field.FromWhom -> R.string.feature_record_from_whom
    Change.Field.Account -> R.string.feature_record_account
    Change.Field.From -> R.string.feature_record_from
    Change.Field.To -> R.string.feature_record_to
    Change.Field.Fund -> UiR.string.core_ui_fund
    Change.Field.Units -> UiR.string.core_ui_units
    Change.Field.Date -> R.string.feature_record_date
    Change.Field.Note -> R.string.feature_record_note
    Change.Field.Tags -> R.string.feature_record_tags
}

@Composable
private fun describe(v: Change.Value, wallet: Wallet, format: MoneyFormat): String {
    val none = stringResource(R.string.feature_record_none)
    return when (v) {
        is Change.Value.Kind -> stringResource(
            when (v.kind) {
                TransactionKind.Expense -> R.string.feature_record_expense
                TransactionKind.Income -> R.string.feature_record_income
                TransactionKind.Transfer -> R.string.feature_record_transfer
            },
        )
        is Change.Value.Money -> format.money(v.amount)
        is Change.Value.Category -> wallet.categoryPath(v.id) ?: none
        is Change.Value.Account -> wallet.account(v.id)?.name ?: none
        is Change.Value.Fund -> wallet.fund(v.id)?.name ?: none
        is Change.Value.Units -> v.units?.let(::unitsInput) ?: none
        is Change.Value.Text -> v.text.ifEmpty { none }
        is Change.Value.Time -> format.dateTime(v.at)
        is Change.Value.Tags -> v.tags.joinToString(" ") { "#$it" }.ifEmpty { none }
    }
}
