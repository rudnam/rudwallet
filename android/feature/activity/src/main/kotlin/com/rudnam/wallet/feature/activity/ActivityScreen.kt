package com.rudnam.wallet.feature.activity

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.component.countedAmount
import com.rudnam.wallet.core.designsystem.component.stepTransform
import com.rudnam.wallet.core.designsystem.component.EmptyState
import com.rudnam.wallet.core.designsystem.component.PageLoading
import com.rudnam.wallet.core.designsystem.component.TopBarIconButton
import com.rudnam.wallet.core.designsystem.component.WalletTopBar
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.BulkChange
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.RecordFilter
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.ui.CategoryPickerExtra
import com.rudnam.wallet.core.ui.CategoryPickerSheet
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.ServerText
import com.rudnam.wallet.core.ui.recordDays
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import java.time.Instant
import java.time.YearMonth
import com.rudnam.wallet.core.designsystem.R as DesignSystemR

/** Where Activity's taps lead. */
interface ActivityNavigation {
    fun openRecord(record: Transaction)

    fun addRecord()

    /** The possible duplicates set aside automatically. */
    fun openDuplicates()

    fun back()
}

@Composable
internal fun ActivityDestination(navigation: ActivityNavigation, snackbar: SnackbarHostState, viewModel: ActivityViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val res = LocalResources.current

    LifecycleResumeEffect(viewModel) {
        viewModel.refresh(userAsked = false)
        onPauseOrDispose {}
    }

    LaunchedEffect(messages) {
        val message = messages.firstOrNull() ?: return@LaunchedEffect
        viewModel.messageShown(message)
        val text = when (message) {
            is ActivityMessage.ConfirmedOne -> res.getString(R.string.feature_activity_confirmed_payee, message.payee.ifEmpty { res.getString(R.string.feature_activity_payment) })
            is ActivityMessage.Confirmed -> res.getQuantityString(R.plurals.feature_activity_confirmed, message.count, message.count)
            is ActivityMessage.DeletedOne -> res.getString(R.string.feature_activity_deleted_payee, message.payee.ifEmpty { res.getString(R.string.feature_activity_payment) })
            is ActivityMessage.DiscardedOne -> res.getString(R.string.feature_activity_discarded_payee, message.payee.ifEmpty { res.getString(R.string.feature_activity_payment) })
            is ActivityMessage.Restored ->
                if (message.count == 1) res.getString(R.string.feature_activity_restored_one) else res.getQuantityString(R.plurals.feature_activity_restored, message.count, message.count)
            ActivityMessage.Offline -> res.getString(R.string.feature_activity_offline)
            is ActivityMessage.Failed -> res.getString(R.string.feature_activity_failed, ServerText.translate(message.message, res.configuration.locales[0]))
            is ActivityMessage.Bulk -> {
                val n = message.changed
                val done = when (val c = message.change) {
                    is BulkChange.Delete -> res.getQuantityString(R.plurals.feature_activity_deleted, n, n)
                    is BulkChange.Move -> res.getQuantityString(R.plurals.feature_activity_moved, n, n)
                    is BulkChange.Categorize -> res.getQuantityString(R.plurals.feature_activity_recategorised, n, n)
                    is BulkChange.AddTag -> res.getQuantityString(R.plurals.feature_activity_tagged, n, n, c.tag)
                    is BulkChange.RemoveTag -> res.getQuantityString(R.plurals.feature_activity_untagged, n, n, c.tag)
                    is BulkChange.Confirm -> res.getQuantityString(R.plurals.feature_activity_confirmed, n, n)
                }
                if (message.skipped > 0) done + " " + res.getQuantityString(R.plurals.feature_activity_didnt_fit, message.skipped, message.skipped) else done
            }
        }
        // A delete can be undone: the server keeps deleted records a day.
        val undo: List<Long>? = when (message) {
            is ActivityMessage.DeletedOne -> listOf(message.id)
            is ActivityMessage.DiscardedOne -> listOf(message.id)
            is ActivityMessage.Bulk -> (message.change as? BulkChange.Delete)?.ids?.takeIf { message.changed > 0 }
            else -> null
        }
        val result = snackbar.showSnackbar(text, actionLabel = undo?.let { res.getString(R.string.feature_activity_undo) }, duration = SnackbarDuration.Short)
        if (result == SnackbarResult.ActionPerformed && undo != null) viewModel.restore(undo)
    }

    AnimatedContent(
        targetState = state,
        contentKey = { it is ActivityUiState.Ready },
        transitionSpec = { fadeIn(WalletMotion.fadeIn()) togetherWith fadeOut(WalletMotion.fadeOut()) },
        label = "activity-loading",
    ) { s ->
        when (s) {
            ActivityUiState.Loading -> PageLoading(Modifier.fillMaxSize())
            is ActivityUiState.Ready -> ActivityScreen(s, viewModel, navigation)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun ActivityScreen(state: ActivityUiState.Ready, actions: ActivityActions, navigation: ActivityNavigation, now: Instant = Instant.now()) {
    val format = rememberMoneyFormat(state.wallet.settings)
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val choosing = state.selected != null
    val f = state.filter
    val hasActiveFilter = f.accountId != null || f.categoryId != null || f.tag.isNotEmpty()
    var showSearch by rememberSaveable { mutableStateOf(f.query.isNotEmpty()) }
    var showFilters by rememberSaveable { mutableStateOf(hasActiveFilter) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = TopAppBarDefaults.windowInsets,
        topBar = {
            WalletTopBar(
                title = { Text(stringResource(R.string.feature_activity_title)) },
                actions = {
                    TopBarIconButton(
                        glyph = WalletIcons.search,
                        contentDescription = stringResource(R.string.feature_activity_search),
                        onClick = { showSearch = !showSearch },
                        active = showSearch,
                    )
                    TopBarIconButton(
                        glyph = WalletIcons.filter,
                        contentDescription = stringResource(R.string.feature_activity_filters),
                        onClick = { showFilters = !showFilters },
                        active = showFilters,
                        badgeDot = hasActiveFilter && !showFilters,
                    )
                    Box(Modifier.widthIn(min = 72.dp), contentAlignment = Alignment.CenterEnd) {
                        if (!state.records.isNullOrEmpty()) {
                            TextButton(onClick = { actions.startChoosing() }) {
                                Text(stringResource(if (choosing) DesignSystemR.string.designsystem_done else R.string.feature_activity_select))
                            }
                        }
                    }
                },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = { actions.refresh(userAsked = true) },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            val currentMonth = YearMonth.from(now.atZone(java.time.ZoneId.systemDefault()))
            Column(Modifier.fillMaxSize()) {
                PeriodAndSummary(state, format, actions, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                AnimatedVisibility(
                    visible = showSearch || f.query.isNotEmpty(),
                    enter = expandVertically(WalletMotion.piece()) + fadeIn(WalletMotion.fadeIn()),
                    exit = shrinkVertically(WalletMotion.piece()) + fadeOut(WalletMotion.fadeOut()),
                ) {
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { SearchBar(state, actions) }
                }
                AnimatedVisibility(
                    visible = showFilters || hasActiveFilter,
                    enter = expandVertically(WalletMotion.piece()) + fadeIn(WalletMotion.fadeIn()),
                    exit = shrinkVertically(WalletMotion.piece()) + fadeOut(WalletMotion.fadeOut()),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChips(state, actions)
                        if (state.tags.isNotEmpty() || f.tag.isNotEmpty()) {
                            TagFilter(state, actions)
                        }
                    }
                }
                // Month bar stays stationary on top; everything below transitions together,
                // with wallet-wide To check and possible duplicates shown only on the current month.
                AnimatedContent(
                    targetState = state,
                    contentKey = { it.month to it.filter },
                    transitionSpec = {
                        val side = if (initialState.filter == targetState.filter) targetState.month.compareTo(initialState.month) else 0
                        stepTransform(side)
                    },
                    modifier = Modifier.weight(1f),
                    label = "activity-period",
                ) { pageState ->
                    val pf = pageState.filter
                    val pChoosing = pageState.selected != null
                    val showInbox = pageState.month == currentMonth && !pf.everyMonth
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        if (showInbox && pageState.toReview.isNotEmpty()) {
                            toCheck(pageState, format, actions, navigation, now)
                        }
                        if (showInbox && pageState.caught > 0 && !pChoosing) {
                            item(key = "caught", contentType = "caught") { Box(Modifier.animateItem()) { Caught(pageState.caught, navigation) } }
                        }
                        if (pChoosing) {
                            stickyHeader(key = "bulk", contentType = "bulk") { BulkBar(pageState, actions) }
                        }
                        val records = pageState.records
                        when {
                            pageState.searchOffline -> item(key = "offline") { Box(Modifier.animateItem()) { Note(stringResource(R.string.feature_activity_search_offline)) } }
                            records == null -> item(key = "loading") { Box(Modifier.animateItem().fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                            records.isEmpty() -> item(key = "empty") { Box(Modifier.animateItem()) { EmptyState(stringResource(R.string.feature_activity_nothing)) } }
                            else -> {
                                if (pageState.capped) item(key = "capped") { Note(stringResource(R.string.feature_activity_capped, "2,000")) }
                                recordDays(
                                    records, pageState.wallet, format, navigation::openRecord, now,
                                    selected = pageState.selected, onToggle = { actions.toggle(it.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "N possible duplicates were set aside automatically", leading to them. */
@Composable
private fun Caught(count: Int, navigation: ActivityNavigation) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        LineIcon(WalletIcons.check, contentDescription = null, tint = WalletTheme.colors.muted, size = 18.dp)
        Text(
            pluralStringResource(R.plurals.feature_activity_caught, count, count),
            Modifier.weight(1f).padding(horizontal = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = WalletTheme.colors.muted,
        )
        TextButton(onClick = navigation::openDuplicates) { Text(stringResource(R.string.feature_activity_review_caught)) }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(vertical = 24.dp), color = WalletTheme.colors.muted, style = MaterialTheme.typography.bodyMedium)
}

/** Single-line month stepper + compact spent summary, matching Quiet Ledger. */
@Composable
private fun PeriodAndSummary(
    state: ActivityUiState.Ready,
    format: MoneyFormat,
    actions: ActivityActions,
    modifier: Modifier = Modifier,
) {
    val colors = WalletTheme.colors
    val f = state.filter
    val spent = countedAmount(state.spent)
    val income = countedAmount(state.income)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (f.everyMonth) {
                Text(
                    if (f.query.isNotBlank()) stringResource(R.string.feature_activity_every_month) else stringResource(R.string.feature_activity_tag_every_month, f.tag),
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                )
                TextButton(onClick = { actions.clearSearch() }) { Text(stringResource(R.string.feature_activity_back_to, monthTitle(state.month, format))) }
            } else {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { actions.previousMonth() }) {
                        LineIcon(WalletIcons.back, contentDescription = stringResource(R.string.feature_activity_previous_month), size = 18.dp)
                    }
                    AnimatedContent(
                        targetState = state.month,
                        transitionSpec = { stepTransform(targetState.compareTo(initialState)) },
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.width(148.dp),
                        label = "activity-month-title",
                    ) { m ->
                        Text(
                            monthTitle(m, format),
                            Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { actions.nextMonth() }, enabled = state.month < YearMonth.now()) {
                        LineIcon(WalletIcons.chevron, contentDescription = stringResource(R.string.feature_activity_next_month), size = 18.dp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.feature_activity_spent), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    Text(format.money(spent), style = MaterialTheme.typography.titleSmall.figures(), color = colors.text)
                }
            }
        }
        AnimatedVisibility(
            visible = state.income > 0,
            enter = expandVertically(WalletMotion.piece()) + fadeIn(WalletMotion.fadeIn()),
            exit = shrinkVertically(WalletMotion.piece()) + fadeOut(WalletMotion.fadeOut()),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.feature_activity_income), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    Text(format.money(income), style = MaterialTheme.typography.bodySmall.figures(), color = colors.positive)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.feature_activity_net), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    Text(format.money(income - spent, signed = true), style = MaterialTheme.typography.bodySmall.figures(), color = colors.text)
                }
            }
        }
    }
}

private fun monthTitle(month: YearMonth, format: MoneyFormat): String =
    month.atDay(1).format(java.time.format.DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(format.locale, "yMMMM"), format.locale))

@Composable
private fun SearchBar(state: ActivityUiState.Ready, actions: ActivityActions) {
    val colors = WalletTheme.colors
    val f = state.filter
    var text by rememberSaveable(f.query) { mutableStateOf(f.query) }
    TextField(
        value = text,
        onValueChange = { text = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(R.string.feature_activity_search)) },
        leadingIcon = { LineIcon(WalletIcons.search, contentDescription = null, size = 20.dp, tint = colors.muted) },
        trailingIcon = {
            if (text.isNotEmpty()) {
                IconButton(onClick = {
                    text = ""
                    actions.search("")
                }) { LineIcon(WalletIcons.close, contentDescription = stringResource(DesignSystemR.string.designsystem_cancel), size = 18.dp) }
            }
        },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.sunken,
            unfocusedContainerColor = colors.sunken,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { actions.search(text) }),
    )
}

/** Account and category as chips with menus. */
@Composable
private fun FilterChips(state: ActivityUiState.Ready, actions: ActivityActions) {
    val f = state.filter
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MenuChip(
            label = state.wallet.account(f.accountId)?.name ?: stringResource(R.string.feature_activity_account),
            selected = f.accountId != null,
            options = listOf(null to stringResource(R.string.feature_activity_all_accounts)) + state.wallet.accounts.map { it.id to it.name },
            onPick = { actions.setAccount(it) },
        )
        CategoryFilterChip(state, f.categoryId, actions)
    }
}

/** The category filter: the picker, with "All categories" and "No category" above the categories. */
@Composable
private fun CategoryFilterChip(state: ActivityUiState.Ready, categoryId: Long?, actions: ActivityActions) {
    var open by rememberSaveable { mutableStateOf(false) }
    FilterChip(
        selected = categoryId != null,
        onClick = { open = true },
        label = {
            Text(
                when (categoryId) {
                    null -> stringResource(R.string.feature_activity_category)
                    RecordFilter.NO_CATEGORY -> stringResource(R.string.feature_activity_no_category)
                    else -> state.wallet.categoryPath(categoryId) ?: stringResource(R.string.feature_activity_category)
                },
                maxLines = 1,
            )
        },
        trailingIcon = { LineIcon(WalletIcons.expand, contentDescription = null, size = 16.dp) },
    )
    if (open) {
        CategoryPickerSheet(
            wallet = state.wallet,
            kind = null,
            selectedId = categoryId,
            onPick = { actions.setCategory(it.id) },
            onDismiss = { open = false },
            title = stringResource(R.string.feature_activity_category),
            mainTakesInSubs = true,
            extras = listOf(
                CategoryPickerExtra(stringResource(R.string.feature_activity_all_categories), categoryId == null) { actions.setCategory(null) },
                CategoryPickerExtra(stringResource(R.string.feature_activity_no_category), categoryId == RecordFilter.NO_CATEGORY) {
                    actions.setCategory(RecordFilter.NO_CATEGORY)
                },
            ),
        )
    }
}

@Composable
private fun MenuChip(label: String, selected: Boolean, options: List<Pair<Long?, String>>, onPick: (Long?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected,
            onClick = { open = true },
            label = { Text(label, maxLines = 1) },
            trailingIcon = { LineIcon(WalletIcons.expand, contentDescription = null, size = 16.dp) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((id, name) in options) {
                DropdownMenuItem(text = { Text(name) }, onClick = {
                    open = false
                    onPick(id)
                })
            }
        }
    }
}

@Composable
private fun TagFilter(state: ActivityUiState.Ready, actions: ActivityActions) {
    val label = stringResource(R.string.feature_activity_filter_by_tag)
    LazyRow(Modifier.semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(state.tags, key = { it.name }) { tag ->
            val on = tag.name.equals(state.filter.tag, ignoreCase = true)
            FilterChip(
                selected = on,
                onClick = { actions.setTag(if (on) null else tag.name) },
                label = { Text("#${tag.name}  ${tag.count}", style = MaterialTheme.typography.labelLarge.figures()) },
            )
        }
    }
}

/** What to do with the chosen records. */
@Composable
private fun BulkBar(state: ActivityUiState.Ready, actions: ActivityActions) {
    val chosen = state.selected.orEmpty()
    val all = state.records.orEmpty()
    val ids = chosen.toList()
    var deleting by rememberSaveable { mutableStateOf(false) }
    var tagging by rememberSaveable { mutableStateOf(false) }
    var categorizing by rememberSaveable { mutableStateOf(false) }
    Surface(color = WalletTheme.colors.surface, shape = MaterialTheme.shapes.medium, shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth().animateContentSize(WalletMotion.piece())) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (chosen.isEmpty()) stringResource(R.string.feature_activity_choose_records) else pluralStringResource(R.plurals.feature_activity_chosen, chosen.size, chosen.size),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall.figures(),
                )
                val everything = chosen.size == all.size && all.isNotEmpty()
                TextButton(onClick = { actions.chooseAll(!everything) }) {
                    Text(
                        if (everything) stringResource(R.string.feature_activity_choose_none) else stringResource(R.string.feature_activity_choose_all, all.size),
                        style = MaterialTheme.typography.labelLarge.figures(),
                    )
                }
            }
            AnimatedVisibility(
                visible = chosen.isNotEmpty(),
                enter = expandVertically(WalletMotion.piece()) + fadeIn(WalletMotion.fadeIn()),
                exit = shrinkVertically(WalletMotion.piece()) + fadeOut(WalletMotion.fadeOut()),
            ) {
                Column {
                    HorizontalDivider(color = WalletTheme.colors.border)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { categorizing = true }, enabled = !state.busy) { Text(stringResource(R.string.feature_activity_set_category)) }
                        MenuButton(stringResource(R.string.feature_activity_move), state.wallet.activeAccounts.map { it.id to it.name }) {
                            actions.bulk(BulkChange.Move(ids, it))
                        }
                        TextButton(onClick = { tagging = true }, enabled = !state.busy) { Text(stringResource(R.string.feature_activity_tag)) }
                        TextButton(onClick = { deleting = true }, enabled = !state.busy) {
                            Text(stringResource(DesignSystemR.string.designsystem_delete), color = WalletTheme.colors.danger)
                        }
                    }
                }
            }
        }
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(pluralStringResource(R.plurals.feature_activity_delete_ask, chosen.size, chosen.size)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    actions.bulk(BulkChange.Delete(ids))
                }) { Text(stringResource(DesignSystemR.string.designsystem_delete), color = WalletTheme.colors.danger) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(DesignSystemR.string.designsystem_cancel)) } },
        )
    }
    if (tagging) {
        TagDialog(state, chosen, onDismiss = { tagging = false }) { change ->
            tagging = false
            actions.bulk(change)
        }
    }
    if (categorizing) {
        // The chosen records' kind's categories, when they're all of one kind.
        val kinds = all.filter { it.id in chosen }.map { it.kind.apiName }.toSet()
        CategoryPickerSheet(
            wallet = state.wallet,
            kind = CategoryKind.entries.firstOrNull { k -> kinds == setOf(k.apiName) },
            selectedId = null,
            onPick = { actions.bulk(BulkChange.Categorize(ids, it.id)) },
            onDismiss = { categorizing = false },
            title = stringResource(R.string.feature_activity_set_category),
            extras = listOf(CategoryPickerExtra(stringResource(R.string.feature_activity_no_category), false) { actions.bulk(BulkChange.Categorize(ids, null)) }),
        )
    }
}

@Composable
private fun MenuButton(label: String, options: List<Pair<Long, String>>, onPick: (Long) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) { Text(label) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((id, name) in options) DropdownMenuItem(text = { Text(name) }, onClick = {
                open = false
                onPick(id)
            })
        }
    }
}

/** Tagging the chosen records: a new tag or one in use, or taking one of theirs off. */
@Composable
private fun TagDialog(state: ActivityUiState.Ready, chosen: Set<Long>, onDismiss: () -> Unit, onChange: (BulkChange) -> Unit) {
    val ids = chosen.toList()
    var text by rememberSaveable { mutableStateOf("") }
    val theirs = state.records.orEmpty().filter { it.id in chosen }.flatMap { it.tags }.distinctBy { it.lowercase() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.feature_activity_tag_with)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.feature_activity_new_tag)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { cleanTag(text)?.let { onChange(BulkChange.AddTag(ids, it)) } }),
                )
                if (state.tags.isNotEmpty()) {
                    Text(stringResource(R.string.feature_activity_add_tag), style = MaterialTheme.typography.labelMedium, color = WalletTheme.colors.muted)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.tags, key = { it.name }) { t ->
                            FilterChip(selected = false, onClick = { onChange(BulkChange.AddTag(ids, t.name)) }, label = { Text("#${t.name}") })
                        }
                    }
                }
                if (theirs.isNotEmpty()) {
                    Text(stringResource(R.string.feature_activity_remove_tag), style = MaterialTheme.typography.labelMedium, color = WalletTheme.colors.muted)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(theirs, key = { it }) { t ->
                            FilterChip(selected = true, onClick = { onChange(BulkChange.RemoveTag(ids, t)) }, label = { Text("#$t") })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { cleanTag(text)?.let { onChange(BulkChange.AddTag(ids, it)) } }, enabled = cleanTag(text) != null) {
                Text(stringResource(R.string.feature_activity_add_tag))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignSystemR.string.designsystem_cancel)) } },
    )
}

/** A tag as typed, tidied: no "#" in front, single spaces, at most 30 characters. */
internal fun cleanTag(text: String): String? =
    text.trim().trimStart('#', '＃').trim().replace(Regex("\\s+"), " ").take(30).ifEmpty { null }
