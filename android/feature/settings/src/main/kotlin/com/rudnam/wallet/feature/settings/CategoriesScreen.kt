package com.rudnam.wallet.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.ActionChip
import com.rudnam.wallet.core.designsystem.component.Button
import com.rudnam.wallet.core.designsystem.component.FieldLabel
import com.rudnam.wallet.core.designsystem.component.FilterChip
import com.rudnam.wallet.core.designsystem.component.FormField
import com.rudnam.wallet.core.designsystem.component.IconRowInset
import com.rudnam.wallet.core.designsystem.component.ListLeadingGap
import com.rudnam.wallet.core.designsystem.component.ListLeadingSize
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.QuietButton
import com.rudnam.wallet.core.designsystem.component.Rows
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.Segmented
import com.rudnam.wallet.core.designsystem.component.TopBarIconButton
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.WalletSheet
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Category
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.ExtraCategory
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.CategoryIcon
import com.rudnam.wallet.core.ui.GlyphChoice
import com.rudnam.wallet.core.ui.IconChoice
import com.rudnam.wallet.core.ui.serverText


@Composable
internal fun CategoriesDestination(navigation: SettingsNavigation, snackbar: SnackbarHostState, viewModel: CategoriesViewModel = hiltViewModel()) {
    val wallet by viewModel.wallet.collectAsStateWithLifecycle()
    val missing by viewModel.missing.collectAsStateWithLifecycle()
    val regroup by viewModel.regroup.collectAsStateWithLifecycle()
    val refresh by viewModel.refresh.collectAsStateWithLifecycle()
    val extra by viewModel.extra.collectAsStateWithLifecycle()
    val editor by viewModel.editor.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    ChangeMessages(messages, viewModel::messageShown, snackbar)
    CategoriesScreen(wallet, missing, editor, viewModel, navigation, regroup, refresh = refresh, extra = extra)
}

/**
 * What the money is spent on and earned from: a list for each kind, each
 * main category followed by its subcategories, indented. The defaults a new
 * wallet has and this one doesn't (missing, not grouped like a new one's,
 * with an older name or icon, or non-default categories to remove) wait
 * behind one row at the bottom.
 */
@Composable
internal fun CategoriesScreen(
    wallet: Wallet?,
    missing: List<Category>,
    editor: CategoryEditor?,
    actions: CategoriesActions,
    navigation: SettingsNavigation,
    regroup: List<Category> = emptyList(),
    matching: Boolean = false,
    refresh: List<Category> = emptyList(),
    extra: List<ExtraCategory> = emptyList(),
) {
    var showDefaults by rememberSaveable { mutableStateOf(matching) }
    SettingsPage(
        stringResource(R.string.feature_settings_categories),
        navigation,
        action = { TopBarIconButton(WalletIcons.plus, stringResource(R.string.feature_settings_add_category), actions::create) },
    ) {
        if (wallet != null) {
            for (kind in CategoryKind.entries) {
                item(key = "list:$kind") { CategoryList(wallet, kind, actions) }
            }
            val suggestions = missing.size + regroup.size + refresh.size + extra.size
            if (suggestions > 0) {
                item(key = "defaults") {
                    WalletPanel(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().clickable(role = Role.Button) { showDefaults = true }.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.feature_settings_defaults_title), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    pluralStringResource(R.plurals.feature_settings_defaults_count, suggestions, suggestions),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = WalletTheme.colors.muted,
                                )
                            }
                            LineIcon(WalletIcons.chevron, contentDescription = null, tint = WalletTheme.colors.muted, size = 20.dp)
                        }
                    }
                }
            }
        }
    }
    if (editor != null) CategorySheet(editor, wallet, actions)
    if (showDefaults && wallet != null) {
        DefaultsSheet(wallet, missing, regroup, refresh, extra, onApply = { moves, adds, updates, removes ->
            showDefaults = false
            actions.matchDefaults(moves, adds, updates, removes)
        }, onDismiss = { showDefaults = false })
    }
}

/**
 * One kind's categories, compactly: a row per main category, its
 * subcategories named small under it; tapped, it opens in place to show
 * them as chips to edit, and + for a new one. One opens at a time. The
 * pencil edits the main category; one without subcategories opens its
 * editor when tapped.
 */
@Composable
private fun CategoryList(wallet: Wallet, kind: CategoryKind, actions: CategoriesActions) {
    val colors = WalletTheme.colors
    val mains = wallet.categoriesInOrder().filter { it.kind == kind && !wallet.isSubcategory(it) }
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    Column(Modifier.padding(bottom = 16.dp)) {
        SectionHeader(stringResource(if (kind == CategoryKind.Expense) R.string.feature_settings_expenses else R.string.feature_settings_income))
        WalletPanel(Modifier.fillMaxWidth()) {
            Rows(mains, { it.id }, IconRowInset) { main ->
                MainCategoryRow(wallet, main, open == main.id, onToggle = { open = if (open == main.id) null else main.id }, actions)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MainCategoryRow(wallet: Wallet, main: Category, open: Boolean, onToggle: () -> Unit, actions: CategoriesActions) {
    val colors = WalletTheme.colors
    val subs = wallet.subcategories(main.id)
    val edit = stringResource(R.string.feature_settings_edit_category_named, main.name)
    val state = stringResource(if (open) R.string.feature_settings_open else R.string.feature_settings_closed)
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 62.dp)
                .then(
                    if (subs.isEmpty()) {
                        Modifier.clickable(onClickLabel = edit) { actions.edit(main) }
                    } else {
                        Modifier.clickable(role = Role.Button, onClick = onToggle).semantics { stateDescription = state }
                    },
                )
                .padding(start = PageMargin, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ListLeadingGap),
        ) {
            CategoryIcon(main, Modifier.size(ListLeadingSize))
            Column(Modifier.weight(1f)) {
                Text(main.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subs.isNotEmpty()) {
                    Text(subs.joinToString(stringResource(com.rudnam.wallet.core.ui.R.string.core_ui_list_comma)) { it.name }, style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (subs.isNotEmpty()) {
                val chevronAngle by animateFloatAsState(if (open) 180f else 0f, label = "cat-chevron")
                IconButton(onClick = { actions.edit(main) }) {
                    LineIcon(WalletIcons.edit, contentDescription = edit, tint = colors.muted, size = 18.dp)
                }
                LineIcon(WalletIcons.expand, contentDescription = null, tint = colors.muted, size = 20.dp, modifier = Modifier.padding(end = 12.dp).rotate(chevronAngle))
            }
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(WalletMotion.piece()) + fadeIn(WalletMotion.fadeIn()),
            exit = shrinkVertically(WalletMotion.piece()) + fadeOut(WalletMotion.fadeOut()),
        ) {
            FlowRow(
                Modifier.fillMaxWidth().padding(start = IconRowInset, end = PageMargin, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (c in subs) {
                    val editSub = stringResource(R.string.feature_settings_edit_category_named, wallet.categoryPath(c.id) ?: c.name)
                    ActionChip(
                        onClick = { actions.edit(c) },
                        label = { Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { CategoryIcon(c, Modifier.size(20.dp)) },
                        modifier = Modifier.semantics { contentDescription = editSub },
                    )
                }
                val add = stringResource(R.string.feature_settings_add_subcategory_to, main.name)
                ActionChip(
                    onClick = { actions.createUnder(main) },
                    label = { Text(stringResource(R.string.feature_settings_subcategory)) },
                    leadingIcon = { LineIcon(WalletIcons.plus, contentDescription = null, size = 16.dp) },
                    modifier = Modifier.semantics { contentDescription = add },
                )
            }
        }
    }
}

/**
 * Matching the defaults a new wallet starts with: moving the categories it
 * keeps under a main category there, giving them the names and icons it has,
 * adding the ones this wallet doesn't have, and optionally removing non-default
 * categories (unticked to start with). Apply does the ticked ones.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DefaultsSheet(
    wallet: Wallet,
    missing: List<Category>,
    regroup: List<Category>,
    refresh: List<Category>,
    extra: List<ExtraCategory>,
    onApply: (List<Long>, List<Category>, List<Long>, List<Long>) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val moves = remember(regroup) { mutableStateListOf(*regroup.map { it.id }.toTypedArray()) }
    val updates = remember(refresh) { mutableStateListOf(*refresh.map { it.id }.toTypedArray()) }
    val adds = remember(missing) { mutableStateListOf(*missing.map { "${it.kind}:${it.name}" }.toTypedArray()) }
    val removes = remember(extra) { mutableStateListOf<Long>() }
    val colors = WalletTheme.colors
    WalletSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.feature_settings_defaults_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            if (regroup.isNotEmpty()) {
                SectionHeader(stringResource(R.string.feature_settings_defaults_move), Modifier.padding(top = 8.dp))
                for (c in regroup) {
                    // Under a main category, or (no parent) a main category of its own.
                    val label = wallet.category(c.parentId)?.let { stringResource(R.string.feature_settings_regroup_move, c.name, it.name) }
                        ?: stringResource(R.string.feature_settings_regroup_main, c.name)
                    CheckRow(c, label, c.id in moves) { on ->
                        if (on) moves += c.id else moves -= c.id
                    }
                }
            }
            if (refresh.isNotEmpty()) {
                SectionHeader(stringResource(R.string.feature_settings_defaults_refresh), Modifier.padding(top = 8.dp))
                for (c in refresh) {
                    val now = wallet.category(c.id)
                    val label = if (now != null && now.name != c.name) stringResource(R.string.feature_settings_refresh_rename, now.name, c.name) else c.name
                    // The icon it has, then the one it would get.
                    CheckRow(c, label, c.id in updates, before = now?.takeIf { it.icon != c.icon }) { on ->
                        if (on) updates += c.id else updates -= c.id
                    }
                }
            }
            if (missing.isNotEmpty()) {
                SectionHeader(stringResource(R.string.feature_settings_defaults_add), Modifier.padding(top = 8.dp))
                for (c in missing) {
                    val key = "${c.kind}:${c.name}"
                    // A default subcategory goes under the main category the wallet has.
                    val name = wallet.category(c.parentId)?.let { "${it.name} › ${c.name}" } ?: c.name
                    CheckRow(c, name, key in adds) { on -> if (on) adds += key else adds -= key }
                }
            }
            if (extra.isNotEmpty()) {
                SectionHeader(stringResource(R.string.feature_settings_defaults_remove), Modifier.padding(top = 8.dp))
                for (e in extra) {
                    val c = e.category
                    val name = wallet.category(c.parentId)?.let { "${it.name} › ${c.name}" } ?: c.name
                    val count = e.recordCount.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.feature_settings_record_count, it, it) }
                    CheckRow(c, name, c.id in removes, trailing = count) { on ->
                        if (on) removes += c.id else removes -= c.id
                    }
                }
            }
            Button(
                onClick = { onApply(moves.toList(), missing.filter { "${it.kind}:${it.name}" in adds }, updates.toList(), removes.toList()) },
                enabled = moves.isNotEmpty() || updates.isNotEmpty() || adds.isNotEmpty() || removes.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text(stringResource(R.string.feature_settings_apply)) }
        }
    }
}

@Composable
private fun CheckRow(category: Category, text: String, checked: Boolean, before: Category? = null, trailing: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        if (before != null) {
            CategoryIcon(before, Modifier.size(28.dp))
            Text("→", style = MaterialTheme.typography.bodyMedium, color = WalletTheme.colors.muted)
        }
        // The icon it has, or a default comes with.
        CategoryIcon(category, Modifier.size(28.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted)
        }
    }
}

/** Adding or changing a category: its name, kind (only when new), colour and icon, with how it'll look. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CategorySheet(editor: CategoryEditor, wallet: Wallet?, actions: CategoriesActions) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // A subcategory wears its main category's colour.
    val parent = wallet?.category(editor.parentId)
    val preview = Category(0, editor.name.ifEmpty { "A" }, editor.kind, editor.icon, parent?.color ?: editor.color)
    WalletSheet(onDismissRequest = actions::close, sheetState = sheet) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                CategoryIcon(preview)
                Text(
                    stringResource(if (editor.id == null) R.string.feature_settings_new_category else R.string.feature_settings_edit_category),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
            }
            FormField(
                value = editor.name,
                onValueChange = actions::setName,
                label = { Text(stringResource(R.string.feature_settings_name)) },
                singleLine = true,
                isError = editor.noName,
                supportingText = if (editor.noName) ({ Text(stringResource(R.string.feature_settings_enter_name)) }) else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            if (editor.id == null) {
                val kinds = listOf(CategoryKind.Expense to R.string.feature_settings_expense, CategoryKind.Income to R.string.feature_settings_income)
                Segmented(kinds.map { (k, name) -> k to stringResource(name) }, editor.kind, actions::setKind, stringResource(R.string.feature_settings_kind))
            }
            if (wallet != null) ParentPicker(editor, wallet, actions)
            if (parent == null) ColourPicker(editor.color, actions::setColor)
            FieldLabel(stringResource(R.string.feature_settings_icon))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                IconChoice(editor.icon.isEmpty(), stringResource(R.string.feature_settings_initial_only), onClick = { actions.setIcon("") }) {
                    Text(editor.name.ifEmpty { "A" }.take(1).uppercase(), style = MaterialTheme.typography.titleSmall)
                }
                for (key in WalletIcons.glyphs.keys) {
                    GlyphChoice(key, editor.icon == key, onClick = { actions.setIcon(key) })
                }
            }
            editor.refused?.let { Text(serverText(it), color = WalletTheme.colors.danger, style = MaterialTheme.typography.bodySmall) }
            val saved = editor.id?.let { wallet?.category(it) }
            if (saved != null && saved.parentId == null && editor.parentId == null) {
                QuietButton(onClick = { actions.createUnder(saved) }, enabled = !editor.busy) {
                    LineIcon(WalletIcons.plus, contentDescription = null, size = 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.feature_settings_add_subcategory))
                }
            }
            SheetButtons(
                deletable = editor.id != null,
                busy = editor.busy,
                saveLabel = stringResource(DesignSystemR.string.designsystem_save),
                onDelete = { actions.askDelete(true) },
                onSave = actions::save,
            )
        }
    }
    if (editor.confirmingDelete) {
        val question = stringResource(R.string.feature_settings_delete_category_question, editor.name) +
            if (editor.hasSubcategories) " " + stringResource(R.string.feature_settings_delete_category_subcategories) else ""
        ConfirmDelete(question, onConfirm = actions::delete, onCancel = { actions.askDelete(false) })
    }
}

/**
 * Where the category goes: a main category, or under one of the main
 * categories of its kind. One with subcategories stays a main category.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParentPicker(editor: CategoryEditor, wallet: Wallet, actions: CategoriesActions) {
    val mains = wallet.categoriesInOrder().filter { it.kind == editor.kind && it.parentId == null && it.id != editor.id }
    if (mains.isEmpty()) return
    val title = stringResource(R.string.feature_settings_under)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FieldLabel(title)
        if (editor.hasSubcategories) {
            Text(stringResource(R.string.feature_settings_has_subcategories), style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted)
            return@Column
        }
        FlowRow(Modifier.semantics { contentDescription = title }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = editor.parentId == null,
                onClick = { actions.setParent(null) },
                label = { Text(stringResource(R.string.feature_settings_main_category)) },
            )
            for (c in mains) {
                FilterChip(
                    selected = editor.parentId == c.id,
                    onClick = { actions.setParent(c.id) },
                    label = { Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { CategoryIcon(c, Modifier.size(20.dp)) },
                )
            }
        }
    }
}
