package com.rudnam.wallet.feature.activity

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.EmptyState
import com.rudnam.wallet.core.designsystem.component.FilterChip
import com.rudnam.wallet.core.designsystem.component.FormField
import com.rudnam.wallet.core.designsystem.component.HeaderLink
import com.rudnam.wallet.core.designsystem.component.PageLoading
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.PeriodArrows
import com.rudnam.wallet.core.designsystem.component.ShowMessages
import com.rudnam.wallet.core.designsystem.component.TopBarIconButton
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.WalletTopBar
import com.rudnam.wallet.core.designsystem.component.stepTransform
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.BulkChange
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.RecordFilter
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.ui.AmountFigure
import com.rudnam.wallet.core.ui.CategoryPickerExtra
import com.rudnam.wallet.core.ui.CategoryPickerSheet
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.ServerText
import com.rudnam.wallet.core.ui.recordDays
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import java.time.Instant
import java.time.YearMonth

/** Where Activity's taps lead. */
interface ActivityNavigation {
    fun openRecord(record: Transaction)

    fun addRecord()

    /** The possible duplicates set aside automatically. */
    fun openDuplicates()

    fun back()
}

@Composable
internal fun ActivityDestination(navigation: ActivityNavigation, snackbar: SnackbarHostState, openSearch: Boolean = false, viewModel: ActivityViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val res = LocalResources.current

    LifecycleResumeEffect(viewModel) {
        viewModel.refresh(userAsked = false)
        onPauseOrDispose {}
    }

    ShowMessages(viewModel.messages, viewModel::messageShown) { message ->
        val text = when (message) {
            is ActivityMessage.ConfirmedOne -> {
                val payee = message.record.payee.ifEmpty { res.getString(R.string.feature_activity_payment) }
                message.category?.let { res.getString(R.string.feature_activity_filed_payee, payee, it) } ?: res.getString(R.string.feature_activity_confirmed_payee, payee)
            }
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
        // Filing a payment can be undone, and so can a delete: the server keeps deleted records a day.
        val undo: (() -> Unit)? = when (message) {
            is ActivityMessage.ConfirmedOne -> ({ viewModel.unconfirm(message.record) })
            is ActivityMessage.DeletedOne -> ({ viewModel.restore(listOf(message.id)) })
            is ActivityMessage.DiscardedOne -> ({ viewModel.restore(listOf(message.id)) })
            is ActivityMessage.Bulk -> (message.change as? BulkChange.Delete)?.ids?.takeIf { message.changed > 0 }?.let { ids -> { viewModel.restore(ids) } }
            else -> null
        }
        val result = snackbar.showSnackbar(text, actionLabel = undo?.let { res.getString(R.string.feature_activity_undo) }, duration = SnackbarDuration.Short)
        if (result == SnackbarResult.ActionPerformed) undo?.invoke()
    }

    AnimatedContent(
        targetState = state,
        contentKey = { it is ActivityUiState.Ready },
        transitionSpec = { fadeIn(WalletMotion.fadeIn()) togetherWith fadeOut(WalletMotion.fadeOut()) },
        label = "activity-loading",
    ) { s ->
        when (s) {
            ActivityUiState.Loading -> PageLoading(Modifier.fillMaxSize())
            is ActivityUiState.Ready -> ActivityScreen(s, viewModel, navigation, openSearch = openSearch)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun ActivityScreen(state: ActivityUiState.Ready, actions: ActivityActions, navigation: ActivityNavigation, now: Instant = Instant.now(), openSearch: Boolean = false) {
    val format = rememberMoneyFormat(state.wallet.settings)
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val choosing = state.selected != null
    val f = state.filter
    val narrowed = f.accountId != null || f.categoryId != null || f.tag.isNotEmpty() || f.query.isNotEmpty()
    var showSearch by rememberSaveable { mutableStateOf(narrowed || openSearch) }
    // Opened to type in, rather than to show what the page is narrowed to.
    var typing by rememberSaveable { mutableStateOf(openSearch) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = TopAppBarDefaults.windowInsets,
        topBar = {
            WalletTopBar(
                title = { Text(stringResource(R.string.feature_activity_title)) },
                actions = {
                    if (!state.records.isNullOrEmpty()) {
                        TopBarIconButton(
                            glyph = if (choosing) WalletIcons.check else WalletIcons.select,
                            contentDescription = stringResource(if (choosing) DesignSystemR.string.designsystem_done else R.string.feature_activity_select),
                            onClick = { actions.startChoosing() },
                            active = choosing,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    TopBarIconButton(
                        glyph = if (showSearch) WalletIcons.close else WalletIcons.search,
                        contentDescription = stringResource(R.string.feature_activity_search),
                        onClick = {
                            showSearch = !showSearch
                            typing = showSearch
                        },
                        active = showSearch,
                        badgeDot = narrowed,
                    )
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
                AnimatedVisibility(
                    visible = showSearch,
                    enter = expandVertically(WalletMotion.piece()) + fadeIn(WalletMotion.fadeIn()),
                    exit = shrinkVertically(WalletMotion.piece()) + fadeOut(WalletMotion.fadeOut()),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SearchBar(state, actions, typing, onTyping = { typing = false })
                        FilterChips(state, actions)
                        if (state.tags.isNotEmpty() || f.tag.isNotEmpty()) TagFilter(state, actions)
                    }
                }
                PeriodAndSummary(state, format, actions, Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp))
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
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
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
                            records.isEmpty() -> item(key = "empty") { Box(Modifier.animateItem()) { WalletPanel(Modifier.fillMaxWidth()) { EmptyState(stringResource(R.string.feature_activity_nothing)) } } }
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

/** "N possible duplicates", leading to them. */
@Composable
private fun Caught(count: Int, navigation: ActivityNavigation) {
    Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            pluralStringResource(R.plurals.feature_activity_caught, count, count),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = WalletTheme.colors.muted,
        )
        HeaderLink(stringResource(R.string.feature_activity_review_caught), onClick = navigation::openDuplicates)
    }
}

@Composable
private fun Note(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(vertical = 24.dp), color = WalletTheme.colors.muted, style = MaterialTheme.typography.bodyMedium)
}

/** The month, with the way to the ones beside it, and what it came to. */
@Composable
private fun PeriodAndSummary(
    state: ActivityUiState.Ready,
    format: MoneyFormat,
    actions: ActivityActions,
    modifier: Modifier = Modifier,
) {
    val colors = WalletTheme.colors
    val f = state.filter
    WalletPanel(modifier.fillMaxWidth()) { Column(Modifier.padding(start = PageMargin, end = PageMargin, top = 6.dp, bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            if (f.everyMonth) {
                Text(
                    if (f.query.isNotBlank()) stringResource(R.string.feature_activity_every_month) else stringResource(R.string.feature_activity_tag_every_month, f.tag),
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                )
                HeaderLink(stringResource(R.string.feature_activity_back_to, monthTitle(state.month, format)), onClick = { actions.clearSearch() })
            } else {
                AnimatedContent(
                    targetState = state.month,
                    transitionSpec = { stepTransform(targetState.compareTo(initialState)) },
                    modifier = Modifier.weight(1f),
                    label = "activity-month-title",
                ) { m ->
                    Text(
                        monthTitle(m, format),
                        Modifier.fillMaxWidth().semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PeriodArrows(
                    previous = stringResource(R.string.feature_activity_previous_month),
                    next = stringResource(R.string.feature_activity_next_month),
                    onPrevious = { actions.previousMonth() },
                    onNext = { actions.nextMonth() },
                    nextEnabled = state.month < YearMonth.now(),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            AmountFigure(stringResource(R.string.feature_activity_spent), state.spent, format)
            if (state.income > 0) {
                AmountFigure(stringResource(R.string.feature_activity_income), state.income, format, color = colors.positive)
                AmountFigure(stringResource(R.string.feature_activity_kept), state.income - state.spent, format)
            }
        }
    } }
}

private fun monthTitle(month: YearMonth, format: MoneyFormat): String =
    month.atDay(1).format(java.time.format.DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(format.locale, "yMMMM"), format.locale))

@Composable
private fun SearchBar(state: ActivityUiState.Ready, actions: ActivityActions, typing: Boolean, onTyping: () -> Unit) {
    val colors = WalletTheme.colors
    val f = state.filter
    var text by rememberSaveable(f.query) { mutableStateOf(f.query) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(typing) {
        if (typing) {
            focus.requestFocus()
            onTyping()
        }
    }
    TextField(
        value = text,
        onValueChange = { text = it },
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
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
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.surface,
            unfocusedContainerColor = colors.surface,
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
    Surface(color = WalletTheme.colors.surface, shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, WalletTheme.colors.border), modifier = Modifier.fillMaxWidth().animateContentSize(WalletMotion.piece())) {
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
                FormField(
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
