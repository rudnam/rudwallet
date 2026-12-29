package com.rudnam.wallet.feature.activity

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudnam.wallet.core.designsystem.component.HeaderLink
import com.rudnam.wallet.core.designsystem.component.Leaving
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.QuietButton
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.RowsThatLeave
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.closingUp
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.ui.CategoryPickerSheet
import com.rudnam.wallet.core.ui.MoneyFormat
import java.time.Instant

/**
 * "N to check": payments read from the phone's notifications, waiting for the user, above the
 * records. One tap on the category offered files a payment (or swipe
 * right); Other picks another; and all with a category go at once. A possible duplicate shows
 * what it matches and can be deleted here.
 */
internal fun LazyListScope.toCheck(state: ActivityUiState.Ready, format: MoneyFormat, actions: ActivityActions, navigation: ActivityNavigation, now: Instant) {
    item(key = "to-check", contentType = "to-check-panel") {
        val leaving = remember { Leaving() }
        Column(Modifier.fillMaxWidth().animateItem()) {
            SectionHeader(stringResource(R.string.feature_activity_to_check, state.toReview.size)) {
                val ready = state.ready.size
                if (ready > 1) {
                    HeaderLink(
                        if (ready == state.toReview.size) stringResource(R.string.feature_activity_confirm_all, ready)
                        else pluralStringResource(R.plurals.feature_activity_confirm_ready, ready, ready),
                        onClick = { if (!state.busy) actions.confirmAll() },
                    )
                }
            }
            Box(Modifier.fillMaxWidth().closingUp(leaving, MaterialTheme.shapes.medium, WalletTheme.colors.surface)) {
                RowsThatLeave(state.toReview, key = { it.record.id }, leaving) { item ->
                    Column {
                        if (item.record.id != state.toReview.firstOrNull()?.record?.id) RowDivider()
                        ReviewRow(item, state, format, actions, navigation, now, onDiscarded = { leaving.left(item.record.id) })
                    }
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
                        Modifier.fillMaxSize().background(SwipeConfirm).padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LineIcon(WalletIcons.check, contentDescription = null, tint = Color.White, stroke = 2.2f)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.feature_activity_confirm), color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                    SwipeToDismissBoxValue.EndToStart -> Row(
                        Modifier.fillMaxSize().background(SwipeDismiss).padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.feature_activity_dont_record), color = Color.White, style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.width(8.dp))
                        LineIcon(WalletIcons.close, contentDescription = null, tint = Color.White, stroke = 2.2f)
                    }
                    else -> Box(Modifier.fillMaxSize())
                }
            },
        ) {
            Column(Modifier.fillMaxWidth().background(colors.surface).padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 8.dp)) {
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
                        (t.paidWith ?: state.wallet.account(t.accountId)?.name)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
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
                                main = true,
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
                    TextButton(
                        onClick = {
                            onDiscarded()
                            actions.discard(item)
                        },
                        Modifier.offset(x = 12.dp),
                        enabled = !state.busy,
                    ) { Text(stringResource(R.string.feature_activity_dont_record), style = MaterialTheme.typography.labelMedium, color = colors.muted) }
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
            // Short on screen (the category is on the button, the shop is the row's title); the whole sentence for TalkBack.
            val whole = stringResource(
                R.string.feature_activity_remember,
                state.wallet.category(item.categoryId)?.name.orEmpty(),
                t.payee,
                state.wallet.category(t.categoryId)?.name.orEmpty(),
            )
            Row(
                Modifier.fillMaxWidth()
                    .toggleable(item.remember, role = Role.Switch) { actions.setRemember(t.id, it) }
                    .clearAndSetSemantics { contentDescription = whole; role = Role.Switch; toggleableState = ToggleableState(item.remember) }
                    .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Switch(checked = item.remember, onCheckedChange = null)
                Text(stringResource(R.string.feature_activity_remember_short), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** What shows behind a payment swiped away, white on it in light and dark. */
private val SwipeConfirm = Color(0xFF1F6B47)
private val SwipeDismiss = Color(0xFFB3362D)

/** One of a payment's buttons: what it's filed under ([main]: one tap and it's done), or picking something else. */
@Composable
private fun PickButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, spoken: String? = null, main: Boolean = false) {
    val colors = WalletTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { spoken?.let { contentDescription = it } },
        enabled = enabled,
        shape = CircleShape,
        color = if (main) colors.action else colors.sunken,
        contentColor = if (main) colors.onAction else colors.text,
    ) {
        Box(Modifier.height(36.dp).padding(horizontal = 15.dp), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Duplicate(item: ReviewItem, state: ActivityUiState.Ready, format: MoneyFormat, actions: ActivityActions, navigation: ActivityNavigation) {
    val colors = WalletTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = PageMargin).padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RowDivider(start = 0.dp)
        val m = item.match
        Text(
            stringResource(if (m != null) R.string.feature_activity_duplicate_of else R.string.feature_activity_duplicate),
            style = MaterialTheme.typography.bodySmall,
            color = colors.attention,
        )
        if (m != null) {
            MatchRow(
                m.payee.ifEmpty { stringResource(R.string.feature_activity_payment) },
                format.dateTime(m.occurredAt),
                format.money(if (m.kind == TransactionKind.Income) m.amount else -m.amount, signed = true),
                state.wallet.account(m.accountId)?.name,
            )
        }
        // Either it goes, or it's kept as a record of its own: confirming it tells the
        // server it isn't a duplicate. Without a category or an amount yet, the record
        // opens to be finished first.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(onClick = { actions.deleteDuplicate(item) }, enabled = !state.busy) {
                Text(stringResource(R.string.feature_activity_delete_duplicate))
            }
            TextButton(
                onClick = { if (item.categoryId != null && item.record.amount > 0) actions.confirm(item) else navigation.openRecord(item.record) },
                enabled = !state.busy,
            ) { Text(stringResource(R.string.feature_activity_not_duplicate)) }
        }
    }
}

