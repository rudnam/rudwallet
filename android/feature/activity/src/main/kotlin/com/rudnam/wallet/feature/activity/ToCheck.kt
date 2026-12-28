package com.rudnam.wallet.feature.activity

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.Button
import com.rudnam.wallet.core.designsystem.component.HeaderLink
import com.rudnam.wallet.core.designsystem.component.Leaving
import com.rudnam.wallet.core.designsystem.component.OutlinedButton
import com.rudnam.wallet.core.designsystem.component.RollingAmount
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.RowsThatLeave
import com.rudnam.wallet.core.designsystem.component.closingUp
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.ui.AccountName
import com.rudnam.wallet.core.ui.CategoryIcon
import com.rudnam.wallet.core.ui.CategoryPickerSheet
import com.rudnam.wallet.core.ui.MoneyFormat
import java.time.Instant

/**
 * "N to check": payments read from the phone's notifications, waiting for the user, above the
 * records, with what they add up to. One tap on the category offered files a payment (or swipe
 * right); Other picks another; and all with a category go at once. A possible duplicate shows
 * what it matches and can be deleted here.
 */
internal fun LazyListScope.toCheck(state: ActivityUiState.Ready, format: MoneyFormat, actions: ActivityActions, navigation: ActivityNavigation, now: Instant) {
    item(key = "to-check", contentType = "to-check-panel") {
        val colors = WalletTheme.colors
        val leaving = remember { Leaving().apply { still(CONFIRM_ALL) } }
        Column(Modifier.fillMaxWidth().animateItem().closingUp(leaving, MaterialTheme.shapes.medium, colors.sunken)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.feature_activity_to_check, state.toReview.size),
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium.figures(),
                    color = colors.attention,
                )
                // What the payments waiting add up to: spending less refunds.
                val waiting = state.toReview.sumOf {
                    when (it.record.kind) {
                        TransactionKind.Income -> it.record.amount
                        TransactionKind.Expense -> -it.record.amount
                        else -> 0L
                    }
                }
                if (waiting != 0L) RollingAmount(waiting, { format.money(it, signed = true) }, MaterialTheme.typography.labelLarge.figures())
            }
            val ready = state.ready
            // The button is one of what closes up: with one left to confirm, it goes as that row does.
            val rows: List<ReviewItem?> = if (ready.size > 1) listOf<ReviewItem?>(null) + state.toReview else state.toReview
            RowsThatLeave(rows, key = { it?.record?.id ?: CONFIRM_ALL }, leaving) { item ->
                if (item == null) {
                    ConfirmAll(state, actions)
                } else {
                    Column {
                        if (item.record.id != state.toReview.firstOrNull()?.record?.id) RowDivider()
                        ReviewRow(item, state, format, actions, navigation, now, onDiscarded = { leaving.left(item.record.id) })
                    }
                }
            }
        }
    }
}

private const val CONFIRM_ALL = "confirm-all"

@Composable
private fun ConfirmAll(state: ActivityUiState.Ready, actions: ActivityActions) {
    val ready = state.ready.size
    Button(
        onClick = { actions.confirmAll() },
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp),
        enabled = !state.busy,
    ) {
        Text(
            if (ready == state.toReview.size) stringResource(R.string.feature_activity_confirm_all, ready)
            else pluralStringResource(R.plurals.feature_activity_confirm_ready, ready, ready),
        )
    }
}

@Composable
private fun ReviewRow(
    item: ReviewItem,
    state: ActivityUiState.Ready,
    format: MoneyFormat,
    actions: ActivityActions,
    navigation: ActivityNavigation,
    now: Instant,
    onDiscarded: () -> Unit,
) {
    val today = stringResource(com.rudnam.wallet.core.ui.R.string.core_ui_today)
    val yesterday = stringResource(com.rudnam.wallet.core.ui.R.string.core_ui_yesterday)
    val t = item.record
    val colors = WalletTheme.colors
    val haptics = rememberHaptics()
    // Filing needs a category (a transfer has none): without one offered, there's only choosing one.
    val needsCategory = t.kind != TransactionKind.Transfer && item.offeredId == null
    val canSwipe = t.amount > 0 && t.duplicateOfId == null && !needsCategory && !state.busy
    val canDismiss = t.duplicateOfId == null && !state.busy
    // Swipe right to confirm, or left not to record; past the point where letting go acts, the phone gives a detent.
    val swipe = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when {
                value == SwipeToDismissBoxValue.StartToEnd && canSwipe -> {
                    actions.confirm(item)
                    true
                }
                value == SwipeToDismissBoxValue.EndToStart && canDismiss -> {
                    actions.discard(item)
                    true
                }
                else -> false
            }
        },
    )
    LaunchedEffect(swipe.targetValue) {
        if (swipe.targetValue == SwipeToDismissBoxValue.StartToEnd || swipe.targetValue == SwipeToDismissBoxValue.EndToStart) {
            haptics.threshold()
        }
    }
    val title = t.payee.ifEmpty { stringResource(R.string.feature_activity_payment) }
    var picking by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        SwipeToDismissBox(
            state = swipe,
            enableDismissFromStartToEnd = canSwipe,
            enableDismissFromEndToStart = canDismiss,
            backgroundContent = {
                when (swipe.dismissDirection) {
                    SwipeToDismissBoxValue.StartToEnd -> Row(
                        Modifier.fillMaxSize().background(colors.positive.copy(alpha = 0.16f)).padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LineIcon(WalletIcons.check, contentDescription = null, tint = colors.positive)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.feature_activity_confirm), color = colors.positive, style = MaterialTheme.typography.labelLarge)
                    }
                    SwipeToDismissBoxValue.EndToStart -> Row(
                        Modifier.fillMaxSize().background(colors.danger.copy(alpha = 0.14f)).padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.feature_activity_dont_record), color = colors.danger, style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.width(8.dp))
                        LineIcon(WalletIcons.close, contentDescription = null, tint = colors.danger)
                    }
                    else -> Box(Modifier.fillMaxSize())
                }
            },
        ) {
            Column(Modifier.fillMaxWidth().background(colors.sunken).padding(start = 16.dp, end = 16.dp, top = 11.dp, bottom = 8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(title, Modifier.clickable { navigation.openRecord(t) }, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(format.dateTime(t.occurredAt, today, yesterday, now), style = MaterialTheme.typography.bodySmall.figures(), color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Column(Modifier.widthIn(max = 180.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            if (t.amount > 0) format.money(if (t.kind == TransactionKind.Income) t.amount else -t.amount, signed = true)
                            else stringResource(R.string.feature_activity_amount_unknown),
                            style = MaterialTheme.typography.titleSmall.figures(),
                            color = if (t.kind == TransactionKind.Income) colors.positive else colors.text,
                            maxLines = 1,
                        )
                        // The card that paid, where it says more than the account's name.
                        state.wallet.account(t.accountId)?.let { AccountName(it, name = t.sourceLabel.ifEmpty { it.name }) }
                    }
                }
                val file = { category: Long? -> if (t.amount > 0) actions.confirm(item, category) else navigation.openRecord(t) }
                // A possible duplicate is decided below.
                if (t.duplicateOfId == null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val category = state.wallet.category(item.offeredId)
                        if (!needsCategory) {
                            PickButton(
                                category?.name ?: stringResource(R.string.feature_activity_confirm),
                                onClick = { file(item.offeredId) },
                                Modifier.weight(1f, fill = false),
                                enabled = !state.busy,
                                spoken = category?.let { stringResource(R.string.feature_activity_file, title, it.name) },
                                icon = category?.let { { CategoryIcon(it, Modifier.size(24.dp)) } },
                            )
                        }
                        if (t.kind != TransactionKind.Transfer) {
                            PickButton(
                                stringResource(if (needsCategory) R.string.feature_activity_choose_category else R.string.feature_activity_other),
                                onClick = { picking = true },
                                enabled = !state.busy,
                                spoken = stringResource(R.string.feature_activity_category_for, title),
                            )
                        }
                    }
                    HeaderLink(stringResource(R.string.feature_activity_dont_record), onClick = {
                        if (!state.busy) {
                            onDiscarded()
                            actions.discard(item)
                        }
                    })
                }
            }
        }
        if (picking) {
            CategoryPickerSheet(
                wallet = state.wallet,
                kind = CategoryKind.entries.firstOrNull { it.apiName == t.kind.apiName },
                selectedId = item.categoryId,
                // Picking one files it, unless it goes against what was learned for the shop: then
                // it first asks whether to keep the new one, so a one-off doesn't change later payments.
                onPick = {
                    if (t.duplicateOfId != null || (t.categoryId != null && t.payee.isNotEmpty() && it.id != t.categoryId) || t.amount <= 0) actions.pickCategory(t.id, it.id)
                    else actions.confirm(item, it.id)
                },
                onDismiss = { picking = false },
                title = stringResource(R.string.feature_activity_category_for, title),
            )
        }
        if (t.note.isNotEmpty()) Text(t.note, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp), style = MaterialTheme.typography.bodySmall, color = colors.muted)
        if (t.duplicateOfId != null) Duplicate(item, state, format, actions, navigation)
        if (item.overriding) {
            Row(Modifier.padding(start = 4.dp, end = 16.dp, bottom = 4.dp).clickable { actions.setRemember(t.id, !item.remember) }, verticalAlignment = Alignment.CenterVertically) {
                // Short on screen (the category is on the button, the shop is the row's title);
                // the whole sentence for TalkBack.
                val whole = stringResource(
                    R.string.feature_activity_remember,
                    state.wallet.category(item.categoryId)?.name.orEmpty(),
                    t.payee,
                    state.wallet.category(t.categoryId)?.name.orEmpty(),
                )
                Checkbox(checked = item.remember, onCheckedChange = { actions.setRemember(t.id, it) }, modifier = Modifier.semantics { contentDescription = whole })
                Text(stringResource(R.string.feature_activity_remember_short), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** One of a payment's buttons: what it's filed under, or picking something else. */
@Composable
private fun PickButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, spoken: String? = null, icon: (@Composable () -> Unit)? = null) {
    val colors = WalletTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { spoken?.let { contentDescription = it } },
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        color = colors.ground,
        contentColor = colors.text,
        border = BorderStroke(1.dp, colors.edge),
    ) {
        Row(
            Modifier.height(38.dp).padding(start = if (icon == null) 13.dp else 7.dp, end = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.invoke()
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Duplicate(item: ReviewItem, state: ActivityUiState.Ready, format: MoneyFormat, actions: ActivityActions, navigation: ActivityNavigation) {
    val colors = WalletTheme.colors
    Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp), shape = MaterialTheme.shapes.small, color = colors.attentionSoft, contentColor = colors.text) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val m = item.match
            if (m != null) {
                Text(stringResource(R.string.feature_activity_duplicate_of), style = MaterialTheme.typography.bodySmall, color = colors.attention)
                Text(
                    listOfNotNull(
                        m.payee.ifEmpty { stringResource(R.string.feature_activity_payment) },
                        format.money(if (m.kind == TransactionKind.Income) m.amount else -m.amount, signed = true),
                        format.dateTime(m.occurredAt),
                        state.wallet.account(m.accountId)?.name,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                Text(stringResource(R.string.feature_activity_duplicate), style = MaterialTheme.typography.bodySmall, color = colors.attention)
            }
            // Either it goes, or it's kept as a record of its own: confirming it tells the
            // server it isn't a duplicate. Without a category or an amount yet, the record
            // opens to be finished first.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { actions.deleteDuplicate(item) }, enabled = !state.busy) {
                    Text(stringResource(R.string.feature_activity_delete_duplicate))
                }
                TextButton(
                    onClick = { if (item.categoryId != null && item.record.amount > 0) actions.confirm(item) else navigation.openRecord(item.record) },
                    enabled = !state.busy,
                ) { Text(stringResource(R.string.feature_activity_not_duplicate)) }
            }
        }
    }
}

