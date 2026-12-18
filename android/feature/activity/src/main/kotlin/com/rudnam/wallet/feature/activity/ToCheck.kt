package com.rudnam.wallet.feature.activity

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.ListLeadingSize
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.ui.CategoryIcon
import com.rudnam.wallet.core.ui.CategoryPickerSheet
import com.rudnam.wallet.core.ui.MoneyFormat
import java.time.Instant

/**
 * "N to check": payments read from the phone's notifications, waiting for
 * the user, above the records, with what they add up to. Pick a category and
 * Confirm (or swipe right), all at once when they're ready, or open one to
 * change it. A possible duplicate shows what it matches and can be deleted here.
 */
internal fun LazyListScope.toCheck(state: ActivityUiState.Ready, format: MoneyFormat, actions: ActivityActions, navigation: ActivityNavigation, now: Instant) {
    item(key = "to-check", contentType = "to-check-panel") {
        val colors = WalletTheme.colors
        WalletPanel(Modifier.fillMaxWidth().animateItem().animateContentSize(WalletMotion.piece())) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(colors.attention))
                Text(stringResource(R.string.feature_activity_to_check, state.toReview.size), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium.figures())
                // What the payments waiting add up to: spending less refunds.
                val waiting = state.toReview.sumOf {
                    when (it.record.kind) {
                        TransactionKind.Income -> it.record.amount
                        TransactionKind.Expense -> -it.record.amount
                        else -> 0L
                    }
                }
                if (waiting != 0L) {
                    Text(format.money(waiting, signed = true), style = MaterialTheme.typography.bodyMedium.figures(), color = colors.muted, maxLines = 1)
                }
            }
            val ready = state.ready
            if (ready.size > 1) {
                HorizontalDivider(thickness = 0.5.dp, color = colors.border)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (ready.size == state.toReview.size) stringResource(R.string.feature_activity_all_ready)
                        else pluralStringResource(R.plurals.feature_activity_some_ready, state.toReview.size, ready.size, state.toReview.size),
                        Modifier.weight(1f).padding(end = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                    Button(
                        onClick = { actions.confirmAll() },
                        enabled = !state.busy,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.action, contentColor = colors.onAction),
                    ) { Text(pluralStringResource(R.plurals.feature_activity_confirm_ready, ready.size, ready.size)) }
                }
            }
            state.toReview.forEach { item ->
                key(item.record.id) {
                    HorizontalDivider(thickness = 0.5.dp, color = colors.border)
                    ReviewRow(item, state, format, actions, navigation, now)
                }
            }
        }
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
    modifier: Modifier = Modifier,
) {
    val today = stringResource(com.rudnam.wallet.core.ui.R.string.core_ui_today)
    val yesterday = stringResource(com.rudnam.wallet.core.ui.R.string.core_ui_yesterday)
    val t = item.record
    val colors = WalletTheme.colors
    val haptics = rememberHaptics()
    val canSwipe = item.ready && !state.busy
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
    // Confirming needs a category (a transfer has none): until there is one, the
    // button under the amount picks it, so the step to take is the one shown.
    val needsCategory = t.kind != TransactionKind.Transfer && item.categoryId == null
    var picking by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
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
            Row(
                Modifier.fillMaxWidth().background(colors.surface).padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CategoryTile(item, state, title) { picking = true }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        title,
                        Modifier.clickable { navigation.openRecord(t) },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // The category the tile picks, by name; until there is one, that it's wanted.
                    val category = state.wallet.category(item.categoryId)?.name
                    Text(
                        listOf(category ?: stringResource(R.string.feature_activity_no_category), format.dateTime(t.occurredAt, today, yesterday, now)).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (category == null) colors.attention else colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // The card that paid, where it says more than the account's name.
                    val account = state.wallet.account(t.accountId)?.name
                    val paidWith = t.sourceLabel.takeIf { it.isNotEmpty() && it != account } ?: account
                    paidWith?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                // The amount, and Confirm under it rather than on a line of its own, so a card
                // takes little more room than a record. A possible duplicate is decided below.
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (t.amount > 0) format.money(if (t.kind == TransactionKind.Income) t.amount else -t.amount, signed = true)
                        else stringResource(R.string.feature_activity_amount_unknown),
                        style = MaterialTheme.typography.bodyMedium.figures(),
                        color = if (t.kind == TransactionKind.Income) colors.positive else colors.text,
                        maxLines = 1,
                    )
                    if (t.duplicateOfId == null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = { actions.discard(item) },
                                enabled = !state.busy,
                                modifier = Modifier.size(36.dp),
                            ) {
                                LineIcon(
                                    WalletIcons.close,
                                    contentDescription = stringResource(R.string.feature_activity_dont_record),
                                    tint = colors.muted,
                                    size = 18.dp,
                                )
                            }
                            if (needsCategory) {
                                FilledTonalButton(
                                    onClick = { picking = true },
                                    enabled = !state.busy,
                                    modifier = Modifier.heightIn(min = 36.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.attentionSoft, contentColor = colors.attention),
                                ) { Text(stringResource(R.string.feature_activity_category), maxLines = 1) }
                            } else {
                                FilledTonalButton(
                                    onClick = { if (t.amount > 0) actions.confirm(item) else navigation.openRecord(t) },
                                    enabled = !state.busy && item.categoryId != null,
                                    modifier = Modifier.heightIn(min = 36.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                ) { Text(stringResource(R.string.feature_activity_confirm), maxLines = 1) }
                            }
                        }
                    }
                }
            }
        }
        if (picking) {
            CategoryPickerSheet(
                wallet = state.wallet,
                kind = CategoryKind.entries.firstOrNull { it.apiName == t.kind.apiName },
                selectedId = item.categoryId,
                onPick = { actions.pickCategory(t.id, it.id) },
                onDismiss = { picking = false },
                title = stringResource(R.string.feature_activity_category_for, title),
            )
        }
        if (t.note.isNotEmpty()) Text(t.note, Modifier.padding(start = 72.dp, end = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = colors.muted)
        if (t.duplicateOfId != null) Duplicate(item, state, format, actions, navigation)
        if (item.overriding) {
            Row(Modifier.padding(start = 60.dp, end = 16.dp, bottom = 8.dp).clickable { actions.setRemember(t.id, !item.remember) }, verticalAlignment = Alignment.CenterVertically) {
                // Short on screen (the category is on the tile, the shop is the card's title);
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

/**
 * The card's category tile, which picks the category. Until there is one it
 * shows the shop's initial, tinted as needing a look, so the card is
 * recognisable before it has a category.
 */
@Composable
private fun CategoryTile(item: ReviewItem, state: ActivityUiState.Ready, title: String, onClick: () -> Unit) {
    val colors = WalletTheme.colors
    val category = state.wallet.category(item.categoryId)
    val label = if (category == null) stringResource(R.string.feature_activity_choose_category)
    else stringResource(R.string.feature_activity_change_category, state.wallet.categoryPath(category.id) ?: category.name)
    Box(
        Modifier.size(48.dp).clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (category == null && item.record.kind != TransactionKind.Transfer) {
            Box(
                Modifier.size(ListLeadingSize).clip(MaterialTheme.shapes.small).background(colors.attentionSoft),
                contentAlignment = Alignment.Center,
            ) { Text(title.take(1).uppercase(), style = MaterialTheme.typography.titleSmall, color = colors.attention) }
        } else {
            CategoryIcon(category, waiting = category == null)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Duplicate(item: ReviewItem, state: ActivityUiState.Ready, format: MoneyFormat, actions: ActivityActions, navigation: ActivityNavigation) {
    val colors = WalletTheme.colors
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp), shape = MaterialTheme.shapes.small, color = colors.attentionSoft) {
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

