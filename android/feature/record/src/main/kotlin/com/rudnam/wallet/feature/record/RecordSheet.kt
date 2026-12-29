package com.rudnam.wallet.feature.record

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.component.Button
import com.rudnam.wallet.core.designsystem.component.FieldLabel
import com.rudnam.wallet.core.designsystem.component.ListLeadingSize
import com.rudnam.wallet.core.designsystem.component.Notice
import com.rudnam.wallet.core.designsystem.component.NoticeTone
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.designsystem.theme.parseHexColor
import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.FundInput
import com.rudnam.wallet.core.model.MarketFund
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.model.unitsInput
import com.rudnam.wallet.core.ui.AddFundSheet
import com.rudnam.wallet.core.ui.CategoryIcon
import com.rudnam.wallet.core.ui.CategoryPickerExtra
import com.rudnam.wallet.core.ui.CategoryPickerSheet
import com.rudnam.wallet.core.ui.DetailLabelWidth
import com.rudnam.wallet.core.ui.DetailRow
import com.rudnam.wallet.core.ui.FundSaved
import com.rudnam.wallet.core.ui.InlineField
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.serverText
import java.time.Instant
import kotlinx.coroutines.launch
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.ui.R as UiR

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
            override fun press(key: PadKey) { haptics.key(); viewModel.press(key) }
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
    fun press(key: PadKey)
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

/**
 * The record sheet (docs/design, "add"): the amount on a docked number pad,
 * a category, Save, in three taps; the rest below for when it's wanted.
 */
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
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            modifier = Modifier.statusBarsPadding().padding(top = 48.dp),
            sheetState = sheet,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            containerColor = WalletTheme.colors.surface,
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
    val typing = WindowInsets.isImeVisible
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
                stringResource(
                    when {
                        state.reviewing -> R.string.feature_record_review
                        state.isNew -> R.string.feature_record_new
                        else -> R.string.feature_record_edit
                    },
                ),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            if (!state.isNew) {
                TextButton(onClick = actions::askDelete, enabled = !state.busy) {
                    Text(stringResource(DesignSystemR.string.designsystem_delete), color = colors.danger)
                }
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
            KindPicker(state.form.kind, actions::kind)
            Amount(state, format)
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
        Box(Modifier.fillMaxWidth().animateContentSize(WalletMotion.piece())) {
            if (typing) {
                // The phone's keyboard is up: the pad steps aside, and Save stays in reach.
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    SaveButton(state, actions)
                }
            } else {
                NumberPad(decimal = state.wallet.settings.currencyExponent > 0, state = state, actions = actions)
            }
        }
    }
}

@Composable
private fun Notices(state: RecordUiState.Ready) {
    val record = state.record ?: return
    if (record.duplicateOfId != null) Notice(stringResource(R.string.feature_record_duplicate), tone = NoticeTone.Attention)
    if (record.pending != null) {
        val refused = record.refusal
        Notice(
            if (refused != null) stringResource(R.string.feature_record_refused, serverText(refused)) else stringResource(R.string.feature_record_waiting),
            tone = if (refused != null) NoticeTone.Attention else NoticeTone.Info,
        )
    }
}

@Composable
private fun KindPicker(kind: TransactionKind, onKind: (TransactionKind) -> Unit) {
    val colors = WalletTheme.colors
    val kinds = listOf(
        TransactionKind.Expense to R.string.feature_record_expense,
        TransactionKind.Income to R.string.feature_record_income,
        TransactionKind.Transfer to R.string.feature_record_transfer,
    )
    val label = stringResource(R.string.feature_record_type)
    val selectedIndex = kinds.indexOfFirst { it.first == kind }.coerceAtLeast(0)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = colors.sunken,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(3.dp).selectableGroup().semantics { contentDescription = label }) {
            val count = kinds.size
            val gap = 2.dp
            val segmentWidth = (maxWidth - gap * (count - 1)) / count
            val pillOffset by animateDpAsState(
                targetValue = (segmentWidth + gap) * selectedIndex,
                animationSpec = WalletMotion.pageSpring(),
                label = "kind-pill",
            )
            Box(
                Modifier
                    .offset(x = pillOffset)
                    .width(segmentWidth)
                    .height(38.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(raised()),
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                for ((k, name) in kinds) {
                    val selected = kind == k
                    val textColor by animateColorAsState(if (selected) colors.text else colors.muted, label = "kind-text")
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(MaterialTheme.shapes.extraSmall)
                            .selectable(selected = selected, role = Role.RadioButton, onClick = { onKind(k) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(name),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = textColor,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Amount(state: RecordUiState.Ready, format: MoneyFormat) {
    val colors = WalletTheme.colors
    val label = stringResource(R.string.feature_record_amount, state.wallet.settings.currency)
    val amount = state.form.amount
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "$label ${amount.ifEmpty { "0" }}" },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(format.symbol, style = MaterialTheme.typography.headlineMedium, color = colors.muted, modifier = Modifier.padding(end = 4.dp, bottom = 4.dp))
        Text(
            amount.ifEmpty { "0" },
            style = MaterialTheme.typography.displayMedium.figures(),
            color = if (amount.isEmpty()) colors.muted.copy(alpha = 0.45f) else colors.text,
            maxLines = 1,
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
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            Modifier.fillMaxWidth().animateContentSize(WalletMotion.piece()),
            shape = MaterialTheme.shapes.medium,
            color = colors.sunken.copy(alpha = 0.55f),
        ) {
            Column {
                if (form.kind != TransactionKind.Transfer) {
                    CompactPayeeRow(state, actions)
                    HorizontalDivider(color = colors.border)
                    CompactAccountRow(stringResource(R.string.feature_record_account), state.wallet, form.accountId, actions::account)
                } else {
                    CompactAccountRow(stringResource(R.string.feature_record_from), state.wallet, form.accountId, actions::account)
                    HorizontalDivider(color = colors.border)
                    CompactAccountRow(stringResource(R.string.feature_record_to), state.wallet, form.toAccountId, actions::toAccount)
                }
                state.invested?.let { FundRows(it, state, actions) }
                HorizontalDivider(color = colors.border)
                DateTimeRow(form.occurredAt, format, actions::time) { formatted, open ->
                    DetailRow(stringResource(R.string.feature_record_date), Modifier.clickable(onClick = open)) {
                        Text(formatted, style = MaterialTheme.typography.bodyMedium, color = colors.text)
                    }
                }
                HorizontalDivider(color = colors.border)
                DetailRow(stringResource(R.string.feature_record_note)) {
                    InlineField(
                        form.note, actions::note, stringResource(R.string.feature_record_note), stringResource(R.string.feature_record_optional),
                        KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    )
                }
                HorizontalDivider(color = colors.border)
                TagRow(state, actions)
            }
        }
    }
}

/** What stands on a sunken part of the sheet (a key, the chosen kind, an offered name): white, or in the dark a lighter grey. */
@Composable
private fun raised(): Color = if (WalletTheme.colors.isDark) WalletTheme.colors.border else WalletTheme.colors.surface

/** Something offered under a field, filled in with a tap; on the panel, so it's the sheet's own colour. */
@Composable
private fun Offered(text: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = raised()) {
        Text(text, Modifier.padding(horizontal = 11.dp, vertical = 5.dp), style = MaterialTheme.typography.labelMedium, color = WalletTheme.colors.text, maxLines = 1)
    }
}

/** One line of them, starting in line with the field; it scrolls sideways past the panel's edge. */
@Composable
private fun OfferedRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 14.dp + DetailLabelWidth, end = 14.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

@Composable
private fun CompactPayeeRow(state: RecordUiState.Ready, actions: RecordActions) {
    val income = state.form.kind == TransactionKind.Income
    val label = stringResource(if (income) R.string.feature_record_from_whom else R.string.feature_record_payee)
    val offered = state.recentPayees.ifEmpty { state.payeeSuggestions }
    Column {
        DetailRow(label) {
            InlineField(
                state.form.payee, actions::payee, label,
                stringResource(if (income) R.string.feature_record_from_whom_hint else R.string.feature_record_payee_hint),
                KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            )
        }
        if (offered.isNotEmpty()) {
            val recentLabel = stringResource(R.string.feature_record_recently_paid)
            OfferedRow(Modifier.semantics { contentDescription = recentLabel }) {
                for (p in offered.take(4)) Offered(p) { actions.payee(p) }
            }
        }
    }
}

@Composable
private fun CompactAccountRow(label: String, wallet: Wallet, chosen: Long, onChoose: (Long) -> Unit) {
    val colors = WalletTheme.colors
    val accounts: List<Account> = wallet.accounts.filter { !it.archived || it.id == chosen }
    val current = accounts.firstOrNull { it.id == chosen }
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        DetailRow(label, Modifier.clickable { open = true }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (current != null) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(parseHexColor(current.color) ?: colors.muted))
                }
                Text(current?.name ?: "", style = MaterialTheme.typography.bodyMedium, color = colors.text)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (a in accounts) {
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(parseHexColor(a.color) ?: colors.muted))
                            Text(a.name)
                        }
                    },
                    onClick = {
                        open = false
                        onChoose(a.id)
                    },
                )
            }
        }
    }
}

/** The fund a transfer into or out of [account] buys or sells, and how many, for one counted in units. */
@Composable
private fun FundRows(account: Account, state: RecordUiState.Ready, actions: RecordActions) {
    val colors = WalletTheme.colors
    val label = stringResource(UiR.string.core_ui_fund)
    val none = stringResource(UiR.string.core_ui_no_fund)
    var open by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    HorizontalDivider(color = colors.border)
    Box {
        DetailRow(label, Modifier.clickable { open = true }) {
            Text(state.fund?.name ?: none, style = MaterialTheme.typography.bodyMedium, color = if (state.fund == null) colors.muted else colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun choose(id: Long?) {
                open = false
                actions.fund(id)
            }
            for (f in state.wallet.fundsIn(account.id)) DropdownMenuItem(text = { Text(f.name) }, onClick = { choose(f.id) })
            DropdownMenuItem(text = { Text(none) }, onClick = { choose(null) })
            HorizontalDivider(color = colors.border)
            DropdownMenuItem(
                text = { Text(stringResource(UiR.string.core_ui_add_fund)) },
                onClick = {
                    open = false
                    adding = true
                },
            )
        }
    }
    if (state.fund?.priced == true) {
        val units = stringResource(UiR.string.core_ui_units)
        HorizontalDivider(color = colors.border)
        DetailRow(units) {
            InlineField(state.form.units, actions::units, units, stringResource(R.string.feature_record_optional), KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done))
        }
    }
    if (adding) AddFundSheet(state.wallet.settings, actions::searchFunds, actions::addFund, onDismiss = { adding = false })
}

/** The tags it has, each taken off with a tap, a field for another, and the ones used lately. */
@Composable
private fun TagRow(state: RecordUiState.Ready, actions: RecordActions) {
    var text by rememberSaveable { mutableStateOf("") }
    val tags = state.form.tags
    val full = tags.size >= MAX_TAGS
    val label = stringResource(R.string.feature_record_tags)
    fun add(tag: String) {
        actions.addTag(tag)
        text = ""
    }
    Column {
        DetailRow(label) {
            InlineField(
                text,
                { v ->
                    // A comma ends a tag, as on the website.
                    if (',' in v || '、' in v) {
                        v.split(',', '、').dropLast(1).forEach(actions::addTag)
                        text = v.substringAfterLast(',').substringAfterLast('、')
                    } else {
                        text = v
                    }
                },
                label,
                when {
                    full -> pluralStringResource(R.plurals.feature_record_tag_full, MAX_TAGS, MAX_TAGS)
                    tags.isNotEmpty() -> stringResource(R.string.feature_record_tag_another)
                    else -> stringResource(R.string.feature_record_tag_hint)
                },
                KeyboardOptions(imeAction = ImeAction.Done),
                enabled = !full,
                onDone = { add(text) },
            )
        }
        val offered = if (full) emptyList() else state.tagSuggestions.filter { text.isEmpty() || it.contains(text.trim().trimStart('#'), ignoreCase = true) }.take(6)
        if (tags.isNotEmpty() || offered.isNotEmpty()) {
            OfferedRow {
                for (tag in tags) {
                    val remove = stringResource(R.string.feature_record_remove_tag, tag)
                    Surface(onClick = { actions.removeTag(tag) }, shape = CircleShape, color = WalletTheme.colors.actionSoft, contentColor = WalletTheme.colors.action) {
                        Row(Modifier.padding(start = 11.dp, end = 8.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("#$tag", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            LineIcon(WalletIcons.close, contentDescription = remove, size = 14.dp)
                        }
                    }
                }
                for (tag in offered) Offered("#$tag") { add(tag) }
            }
        }
    }
}

@Composable
private fun Problem(state: RecordUiState.Ready) {
    val text = state.serverMessage?.let { serverText(it) } ?: when (state.problem) {
        RecordProblem.NoAmount -> stringResource(
            if (state.wallet.settings.currencyExponent == 0) R.string.feature_record_no_amount_yen else R.string.feature_record_no_amount_cents,
        )
        RecordProblem.BadUnits -> stringResource(UiR.string.core_ui_bad_units)
        RecordProblem.Offline -> stringResource(R.string.feature_record_offline)
        RecordProblem.SentMeanwhile -> stringResource(R.string.feature_record_sent_meanwhile)
        RecordProblem.SignedOut -> stringResource(R.string.feature_record_signed_out)
        null -> null
    }
    AnimatedVisibility(
        visible = text != null,
        enter = expandVertically(WalletMotion.piece()) + fadeIn(WalletMotion.fadeIn()),
        exit = shrinkVertically(WalletMotion.piece()) + fadeOut(WalletMotion.fadeOut()),
    ) {
        val msg = text.orEmpty()
        Text(
            msg,
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).semantics { this.contentDescription = msg },
            color = WalletTheme.colors.danger,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun SaveButton(state: RecordUiState.Ready, actions: RecordActions, modifier: Modifier = Modifier) {
    Button(
        onClick = actions::save,
        modifier = modifier,
        enabled = !state.busy,
        // A pad key is narrow: the word keeps to one line ("Confirm", "確定").
        contentPadding = PaddingValues(horizontal = 4.dp),
    ) {
        Text(
            stringResource(if (state.reviewing) R.string.feature_record_confirm else DesignSystemR.string.designsystem_save),
            maxLines = 1,
            softWrap = false,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

/**
 * The number pad, docked at the bottom like the phone's own keyboard, with
 * Save beside the digits: amount, category, Save, with one thumb.
 */
@Composable
private fun NumberPad(decimal: Boolean, state: RecordUiState.Ready, actions: RecordActions) {
    val colors = WalletTheme.colors
    val label = stringResource(R.string.feature_record_number_pad)
    val padBackground = if (colors.isDark) colors.ground else colors.sunken
    val keyColor = raised()
    HorizontalDivider(color = colors.border)
    Row(
        Modifier
            .fillMaxWidth()
            .background(padBackground)
            .navigationBarsPadding()
            .draggable(state = rememberDraggableState {}, orientation = Orientation.Vertical)
            .padding(8.dp)
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(Modifier.weight(3f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (k in row) PadButton(k, Modifier.weight(1f), keyColor) { actions.press(PadKey.Digits(k)) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PadButton("0", Modifier.weight(2f), keyColor) { actions.press(PadKey.Digits("0")) }
                // Yen amounts are mostly round thousands; other currencies need cents.
                if (decimal) PadButton(".", Modifier.weight(1f), keyColor) { actions.press(PadKey.Point) }
                else PadButton("000", Modifier.weight(1f), keyColor) { actions.press(PadKey.Digits("000")) }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val delete = stringResource(R.string.feature_record_delete_digit)
            Surface(
                onClick = { actions.press(PadKey.Back) },
                modifier = Modifier.fillMaxWidth().height(KeyHeight).semantics { contentDescription = delete },
                shape = MaterialTheme.shapes.small,
                color = keyColor,
            ) {
                Box(contentAlignment = Alignment.Center) { LineIcon(WalletIcons.backspace, contentDescription = null, size = 22.dp) }
            }
            SaveButton(state, actions, Modifier.fillMaxWidth().height(KeyHeight * 3 + 12.dp))
        }
    }
}

private val KeyHeight = 52.dp

@Composable
private fun PadButton(key: String, modifier: Modifier, color: Color, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(KeyHeight),
        shape = MaterialTheme.shapes.small,
        color = color,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(key, style = MaterialTheme.typography.titleLarge.figures())
        }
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
