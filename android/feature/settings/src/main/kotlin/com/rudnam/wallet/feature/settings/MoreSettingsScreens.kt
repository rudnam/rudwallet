package com.rudnam.wallet.feature.settings

import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.Button
import com.rudnam.wallet.core.designsystem.component.FormField
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.ProblemMessage
import com.rudnam.wallet.core.designsystem.component.QuietButton
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.Rows
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.SelectField
import com.rudnam.wallet.core.designsystem.component.Switch
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.McpToken
import com.rudnam.wallet.core.model.Me
import com.rudnam.wallet.core.model.NotificationLayout
import com.rudnam.wallet.core.model.NotificationStatus
import com.rudnam.wallet.core.model.PaymentNotification
import com.rudnam.wallet.core.model.PhoneApp
import com.rudnam.wallet.core.model.Rules
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.AccountMark
import com.rudnam.wallet.core.ui.AddAppSheet
import com.rudnam.wallet.core.ui.CategoryIcon
import com.rudnam.wallet.core.ui.CategoryPickerSheet
import com.rudnam.wallet.core.ui.ServerText
import com.rudnam.wallet.core.ui.builtInApps
import com.rudnam.wallet.core.ui.openNotificationAccess
import com.rudnam.wallet.core.ui.rememberAlertPermission
import com.rudnam.wallet.core.ui.rememberNotificationAccess
import com.rudnam.wallet.core.ui.serverText
import java.time.Instant

/** The snackbar for a page's messages. */
@Composable
internal fun PageMessages(messages: List<PageMessage>, shown: (PageMessage) -> Unit, snackbar: SnackbarHostState) {
    val resources = LocalResources.current
    val haptics = rememberHaptics()
    LaunchedEffect(messages) {
        val message = messages.firstOrNull() ?: return@LaunchedEffect
        shown(message)
        snackbar.showSnackbar(
            when (message) {
                is PageMessage.Said -> resources.getString(message.text, message.arg)
                PageMessage.Offline -> resources.getString(R.string.feature_settings_offline).also { haptics.error() }
                is PageMessage.Refused -> ServerText.translate(message.message, resources.configuration.locales[0]).also { haptics.error() }
            },
        )
    }
}

@Composable
private fun Muted(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted, modifier = modifier)
}

/** Loading, or why it couldn't load (with Try again), for a [Loadable] that isn't ready. */
@Composable
private fun NotReady(state: Loadable<*>, onRetry: (() -> Unit)? = null) {
    when (state) {
        Loadable.Loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        Loadable.Offline, is Loadable.Failed -> ProblemMessage(
            when (state) {
                is Loadable.Failed -> state.message.ifEmpty { null }?.let { serverText(it) } ?: stringResource(R.string.feature_settings_failed_load)
                else -> stringResource(R.string.feature_settings_offline)
            },
            onRetry = onRetry,
        )
        is Loadable.Ready<*> -> Unit
    }
}

// ---------- Shops and cards ----------

@Composable
internal fun RulesDestination(navigation: SettingsNavigation, snackbar: SnackbarHostState, viewModel: RulesViewModel = hiltViewModel()) {
    val wallet by viewModel.wallet.collectAsStateWithLifecycle()
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    PageMessages(messages, viewModel::messageShown, snackbar)
    RulesScreen(wallet, rules, viewModel, navigation)
}

/** What confirming payments taught the app (each shop's category, each card's account), to check, correct or forget. */
@Composable
internal fun RulesScreen(wallet: Wallet?, rules: Loadable<Rules>, actions: RulesActions, navigation: SettingsNavigation) {
    SettingsPage(stringResource(R.string.feature_settings_rules), navigation) {
        val ready = (rules as? Loadable.Ready)?.value
        if (wallet == null || ready == null) {
            item { NotReady(rules, actions::reload) }
            return@SettingsPage
        }
        item {
            SectionHeader(stringResource(R.string.feature_settings_shops), Modifier.padding(top = 16.dp))
            WalletPanel(Modifier.fillMaxWidth()) {
                if (ready.payees.isEmpty()) {
                    Muted(stringResource(R.string.feature_settings_no_shops), Modifier.padding(12.dp))
                }
                Rows(ready.payees, { it.key }) { rule ->
                    RuleRow(
                        title = rule.payee,
                        records = rule.records,
                        onForget = { actions.forgetShop(rule.key, rule.payee) },
                    ) {
                        CategoryChoice(wallet, rule.categoryId, stringResource(R.string.feature_settings_category_for, rule.payee)) {
                            actions.setShop(rule.key, rule.payee, it)
                        }
                    }
                }
            }
        }
        item { AddShop(wallet, actions::addShop) }
        item {
            SectionHeader(stringResource(R.string.feature_settings_cards), Modifier.padding(top = 16.dp))
            WalletPanel(Modifier.fillMaxWidth()) {
                if (ready.cards.isEmpty()) {
                    Muted(stringResource(R.string.feature_settings_no_cards), Modifier.padding(12.dp))
                }
                Rows(ready.cards, { it.source }) { rule ->
                    RuleRow(title = rule.source, records = rule.records, onForget = { actions.forgetCard(rule.source) }) {
                        AccountChoice(wallet, rule.accountId, stringResource(R.string.feature_settings_account_for, rule.source)) { actions.setCard(rule.source, it) }
                    }
                }
            }
        }
    }
}

/** A shop or a card: its name and records, what it's filed under, and Forget. */
@Composable
private fun RuleRow(title: String, records: Int, onForget: () -> Unit, choice: @Composable () -> Unit) {
    WalletListItem(
        headline = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supporting = { Text(pluralStringResource(R.plurals.feature_settings_record_count, records, records)) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                choice()
                IconButton(onClick = onForget) {
                    LineIcon(WalletIcons.close, contentDescription = stringResource(R.string.feature_settings_forget_named, title), tint = WalletTheme.colors.muted, size = 20.dp)
                }
            }
        },
    )
}

/** The category chosen, compactly; tapped, the picker (expenses, then income). */
@Composable
private fun CategoryChoice(wallet: Wallet, chosen: Long?, label: String, onChoose: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = wallet.category(chosen)
    TextButton(onClick = { open = true }, modifier = Modifier.widthIn(max = 168.dp).semantics { contentDescription = "$label: ${wallet.categoryPath(chosen).orEmpty()}" }) {
        current?.let { CategoryIcon(it, Modifier.size(24.dp)) }
        Text(
            wallet.categoryPath(chosen) ?: stringResource(R.string.feature_settings_pick_category),
            Modifier.padding(start = 8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = WalletTheme.colors.text,
        )
    }
    if (open) {
        CategoryPickerSheet(wallet = wallet, kind = null, selectedId = chosen, onPick = { onChoose(it.id) }, onDismiss = { open = false }, title = label)
    }
}

/** A compact menu of the accounts in use (and the chosen one, if it's archived). */
@Composable
private fun AccountChoice(wallet: Wallet, chosen: Long?, label: String, onChoose: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = wallet.account(chosen)
    val options = wallet.activeAccounts + listOfNotNull(current?.takeIf { it.archived })
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.widthIn(max = 168.dp).semantics { contentDescription = "$label: ${current?.name.orEmpty()}" }) {
            current?.let { AccountMark(it, size = 24.dp) }
            Text(
                current?.name ?: stringResource(R.string.feature_settings_archived_account),
                Modifier.padding(start = 8.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = WalletTheme.colors.text,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (a in options) {
                DropdownMenuItem(
                    text = { Text(a.name) },
                    leadingIcon = { AccountMark(a, size = 24.dp) },
                    onClick = {
                        open = false
                        onChoose(a.id)
                    },
                )
            }
        }
    }
}

/** A shop added by hand, before its first payment: its name and category. */
@Composable
private fun AddShop(wallet: Wallet, onAdd: (String, Long) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<Long?>(null) }
    val add = {
        category?.let {
            onAdd(name, it)
            name = ""
            category = null
        }
    }
    WalletPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.feature_settings_add_shop), style = MaterialTheme.typography.titleSmall)
            FormField(
                value = name,
                onValueChange = { name = it.take(60) },
                label = { Text(stringResource(R.string.feature_settings_shop_name)) },
                placeholder = { Text(stringResource(R.string.feature_settings_shop_name_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    CategoryChoice(wallet, category, stringResource(R.string.feature_settings_category)) { category = it }
                }
                Button(
                    onClick = { add() },
                    enabled = name.isNotBlank() && category != null,
                ) { Text(stringResource(DesignSystemR.string.designsystem_add)) }
            }
        }
    }
}

// ---------- Payment notifications ----------

@Composable
internal fun NotificationsDestination(navigation: SettingsNavigation, snackbar: SnackbarHostState, viewModel: NotificationsViewModel = hiltViewModel()) {
    val wallet by viewModel.wallet.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val autoConfirm by viewModel.autoConfirm.collectAsStateWithLifecycle()
    val picked by viewModel.picked.collectAsStateWithLifecycle()
    val off by viewModel.off.collectAsStateWithLifecycle()
    val installed by viewModel.installed.collectAsStateWithLifecycle()
    val layouts by viewModel.layouts.collectAsStateWithLifecycle()
    val teaching by viewModel.teaching.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val context = LocalContext.current
    PageMessages(messages, viewModel::messageShown, snackbar)
    val access = rememberNotificationAccess()
    val alerts = rememberAlertPermission()
    NotificationsScreen(
        wallet, access, autoConfirm, recent, viewModel,
        onOpenAccess = { openNotificationAccess(context) },
        navigation = navigation,
        // Only once reading works: then the alert is for losing it.
        onAllowAlerts = alerts.takeIf { access == true },
        picked = picked,
        off = off,
        installed = installed,
        icon = { pkg -> viewModel.icon(pkg)?.toBitmap(96, 96)?.asImageBitmap() },
        layouts = layouts,
        teaching = teaching,
    )
}

/**
 * The app reads PayPay's and Google Wallet's payment notifications once
 * it's allowed to, and each payment becomes a record. Where they go, and
 * what arrived, are here too.
 */
@Composable
internal fun NotificationsScreen(
    wallet: Wallet?,
    access: Boolean?,
    autoConfirm: Boolean?,
    recent: Loadable<List<PaymentNotification>>,
    actions: NotificationsActions,
    onOpenAccess: () -> Unit,
    navigation: SettingsNavigation,
    /** Asks to post notifications, so losing access is said with one; null when allowed already. */
    onAllowAlerts: (() -> Unit)? = null,
    /** The apps added besides the built-in ones. */
    picked: List<PhoneApp> = emptyList(),
    /** The apps switched off. */
    off: Set<String> = emptySet(),
    /** The phone's apps to pick from, once listed. */
    installed: List<PhoneApp>? = null,
    icon: (String) -> ImageBitmap? = { null },
    /** What the user taught RudWallet of the apps they added. */
    layouts: List<NotificationLayout> = emptyList(),
    /** Teach RudWallet this, while open. */
    teaching: Teaching? = null,
    /** The Add an app sheet open at first (for screenshots). */
    adding: Boolean = false,
    /** Teach RudWallet this opened at this step (for screenshots). */
    teachStep: Int = 0,
) {
    var addingApp by rememberSaveable { mutableStateOf(adding) }
    if (addingApp) {
        AddAppSheet(installed, icon, onPick = {
            actions.pickApp(it)
            addingApp = false
        }, onDismiss = { addingApp = false })
    }
    val learned = remember(layouts) { layouts.mapTo(HashSet()) { it.packageName } }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    picked.firstOrNull { it.packageName == opened }?.let { app ->
        AppSheet(
            app, app.packageName in learned, icon,
            onForget = {
                actions.forgetLearned(app.packageName)
                opened = null
            },
            onRemove = {
                actions.unpickApp(app.packageName)
                opened = null
            },
            onDismiss = { opened = null },
        )
    }
    teaching?.let { TeachSheet(it, actions::teach, onDismiss = { actions.startTeaching(null) }, step0 = teachStep) }
    var triedAccess by rememberSaveable { mutableStateOf(false) }
    SettingsPage(stringResource(R.string.feature_settings_notifications), navigation) {
        // PayPay, Vpass and Osaifu-Keitai are Japan's.
        val japan = wallet == null || wallet.settings.currency == "JPY"
        item {
            WalletPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (access == null) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(10.dp).background(if (access) WalletTheme.colors.positive else WalletTheme.colors.attention, RoundedCornerShape(5.dp)))
                            Text(stringResource(if (access) R.string.feature_settings_access_on else R.string.feature_settings_access_off), Modifier.weight(1f))
                        }
                        if (access) {
                            QuietButton(onClick = onOpenAccess) { Text(stringResource(R.string.feature_settings_turn_off)) }
                            onAllowAlerts?.let {
                                Muted(stringResource(R.string.feature_settings_alerts_help), Modifier.padding(0.dp))
                                QuietButton(onClick = it) { Text(stringResource(R.string.feature_settings_allow_alerts)) }
                            }
                        } else {
                            // What's read, said before it's allowed (Google Play asks for it).
                            Text(stringResource(R.string.feature_settings_only_payments), style = MaterialTheme.typography.bodyMedium)
                            Button(
                                onClick = {
                                    triedAccess = true
                                    onOpenAccess()
                                },
                            ) { Text(stringResource(R.string.feature_settings_allow_access)) }
                            // Turning it on didn't work: where Android hides the switch.
                            if (triedAccess) Muted(stringResource(R.string.feature_settings_access_help), Modifier.padding(0.dp))
                        }
                    }
                }
            }
        }
        item {
            SectionHeader(stringResource(R.string.feature_settings_apps), Modifier.padding(top = 16.dp))
            Apps(
                builtIn = if (japan) builtInApps else builtInApps.take(1),
                picked = picked,
                learned = learned,
                off = off,
                icon = icon,
                onSwitch = { app, on -> actions.setAppOn(app.packageName, on) },
                onOpen = { opened = it.packageName },
                onAdd = {
                    actions.findApps()
                    addingApp = true
                },
            )
        }
        if (wallet != null) {
            item {
                WalletPanel(Modifier.fillMaxWidth()) {
                    val on = autoConfirm ?: wallet.settings.autoConfirm
                    Row(
                        Modifier.fillMaxWidth()
                            .toggleable(value = on, role = Role.Switch, onValueChange = actions::setAutoConfirm)
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(stringResource(R.string.feature_settings_confirm_known), Modifier.weight(1f))
                        Switch(checked = on, onCheckedChange = null)
                    }
                    RowDivider()
                    DefaultAccount(wallet, actions::setDefaultAccount)
                }
            }
        }
        val list = (recent as? Loadable.Ready)?.value
        if (!list.isNullOrEmpty()) {
            item {
                SectionHeader(stringResource(R.string.feature_settings_recent_notifications), Modifier.padding(top = 16.dp))
                WalletPanel(Modifier.fillMaxWidth()) {
                    val shown = list.take(10)
                    Rows(shown, { it.id }) { n ->
                        NotificationRow(n, onTeach = { actions.startTeaching(n) }.takeIf { n.teachable }, offerTeach = n.teachable && !n.learned)
                    }
                }
            }
        }
    }
}

/** Where payments go: an account, or the first one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DefaultAccount(wallet: Wallet, onChoose: (Long?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val first = stringResource(R.string.feature_settings_first_account)
    val current = wallet.account(wallet.settings.defaultAccountId)?.takeIf { !it.archived }
    SelectField(
        current?.name ?: first,
        stringResource(R.string.feature_settings_payments_go_to),
        Modifier.padding(PageMargin),
        leadingIcon = current?.let { { AccountMark(it, size = 24.dp) } },
    ) { close ->
        DropdownMenuItem(text = { Text(first) }, onClick = {
            close()
            onChoose(null)
        })
        for (a in wallet.activeAccounts) {
            DropdownMenuItem(text = { Text(a.name) }, leadingIcon = { AccountMark(a, size = 24.dp) }, onClick = {
                close()
                onChoose(a.id)
            })
        }
    }
}

/** A moment as a list writes it, in the screen's language: "Nov 12, 18:05". */
@Composable
private fun shortDateTime(at: Instant, skeleton: String = "MMMdjmm"): String {
    val locale = LocalResources.current.configuration.locales[0]
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton)
    return at.atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern(pattern, locale))
}

@Composable
private fun NotificationRow(n: PaymentNotification, onTeach: (() -> Unit)?, offerTeach: Boolean) {
    val label = when (n.status) {
        NotificationStatus.Payment -> R.string.feature_settings_status_payment
        NotificationStatus.Matched -> R.string.feature_settings_status_matched
        NotificationStatus.Ignored -> R.string.feature_settings_status_ignored
        NotificationStatus.Unparsed -> R.string.feature_settings_status_unparsed
    }
    WalletListItem(
        modifier = Modifier.semantics(mergeDescendants = true) {}.let { m -> onTeach?.let { m.clickable(onClick = it) } ?: m },
        headline = { Text(n.title.ifEmpty { n.app }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supporting = {
            Column {
                // Why it needs a look, or what it said.
                val why = n.detail.takeIf { it.isNotEmpty() && n.status == NotificationStatus.Unparsed }?.let { serverText(it) }
                Text(why ?: n.text.ifEmpty { n.app }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // An app the user added, read by guesswork or not at all: one tap to teach it.
                // One read by what was taught can be tapped to teach again, without saying so on every row.
                if (offerTeach) Text(stringResource(R.string.feature_settings_teach), color = WalletTheme.colors.action, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
            }
        },
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                Text(stringResource(label), style = MaterialTheme.typography.bodySmall, color = if (n.status == NotificationStatus.Unparsed) WalletTheme.colors.attention else WalletTheme.colors.text)
                Text(shortDateTime(n.postedAt), style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted)
            }
        },
    )
}

// ---------- Home screen widgets ----------

private data class WidgetInfo(val name: Int, val receiver: String)

private val widgets = listOf(
    WidgetInfo(R.string.feature_settings_this_month, "com.rudnam.wallet.widget.MonthWidget"),
    WidgetInfo(R.string.feature_settings_budgets, "com.rudnam.wallet.widget.BudgetsWidget"),
    WidgetInfo(R.string.feature_settings_net_worth, "com.rudnam.wallet.widget.NetWorthWidget"),
    WidgetInfo(R.string.feature_settings_goals, "com.rudnam.wallet.widget.GoalsWidget"),
    WidgetInfo(R.string.feature_settings_new_record, "com.rudnam.wallet.widget.NewRecordWidget"),
)

@Composable
internal fun WidgetsDestination(navigation: SettingsNavigation) {
    val context = LocalContext.current
    val manager = AppWidgetManager.getInstance(context)
    // Android 8 and up can put one on the home screen from here, if the launcher allows it.
    val canPin = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.isRequestPinAppWidgetSupported
    WidgetsScreen(
        canPin = canPin,
        onPin = { receiver ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) manager.requestPinAppWidget(ComponentName(context.packageName, receiver), null, null)
        },
        navigation = navigation,
    )
}

/** What the widgets show, and putting one on the home screen. */
@Composable
internal fun WidgetsScreen(canPin: Boolean, onPin: (String) -> Unit, navigation: SettingsNavigation) {
    SettingsPage(stringResource(R.string.feature_settings_widgets), navigation) {
        // Where Android can't put one there itself, how to.
        if (!canPin) item { Intro(stringResource(R.string.feature_settings_widgets_how)) }
        item {
            WalletPanel(Modifier.fillMaxWidth()) {
                widgets.forEachIndexed { i, w ->
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(w.name), Modifier.weight(1f))
                        if (canPin) {
                            val name = stringResource(w.name)
                            val add = stringResource(R.string.feature_settings_add_to_home)
                            IconButton(onClick = { onPin(w.receiver) }, modifier = Modifier.semantics { contentDescription = "$add: $name" }) {
                                LineIcon(WalletIcons.plus, contentDescription = null)
                            }
                        }
                    }
                    if (i < widgets.lastIndex) RowDivider()
                }
            }
        }
    }
}

// ---------- AI assistants (MCP clients; "claude" is still the route) ----------

/** Copies [text]; a token is marked sensitive, so Android doesn't show it in its copy preview. */
private fun copy(context: Context, text: String, sensitive: Boolean) {
    val clip = ClipData.newPlainText("Save", text)
    if (sensitive) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
        }
    }
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
}

@Composable
internal fun ClaudeDestination(navigation: SettingsNavigation, snackbar: SnackbarHostState, viewModel: ClaudeViewModel = hiltViewModel()) {
    val me by viewModel.me.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    PageMessages(messages, viewModel::messageShown, snackbar)
    var copiedNote by remember { mutableIntStateOf(0) }
    LaunchedEffect(copiedNote) {
        // Android 13 and up says so itself.
        if (copiedNote > 0 && Build.VERSION.SDK_INT < 33) snackbar.showSnackbar(resources.getString(R.string.feature_settings_copied))
    }
    ClaudeScreen(me, state, viewModel, onCopy = { text, sensitive ->
        copy(context, text, sensitive)
        copiedNote++
    }, navigation = navigation)
}

/** Connections that let an MCP client (Claude, ChatGPT, Cursor, …) reach the wallet, to sort records and answer questions. */
@Composable
internal fun ClaudeScreen(me: Me?, state: ClaudeUiState, actions: ClaudeActions, onCopy: (String, Boolean) -> Unit, navigation: SettingsNavigation) {
    val links = LocalUriHandler.current
    SettingsPage(stringResource(R.string.feature_settings_claude), navigation) {
        item {
            WalletPanel(Modifier.fillMaxWidth()) {
                CopyRow(stringResource(R.string.feature_settings_claude_address), onCopy = { onCopy(state.address, false) }) {
                    Text(stringResource(R.string.feature_settings_claude_address), style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted)
                    Text(state.address, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                RowDivider()
                WalletListItem(
                    headline = { Text(stringResource(R.string.feature_settings_copy_open_claude), style = MaterialTheme.typography.titleSmall) },
                    trailing = { LineIcon(WalletIcons.chevron, contentDescription = null, tint = WalletTheme.colors.muted, size = 20.dp) },
                    modifier = Modifier.clickable(role = Role.Button) {
                        onCopy(state.address, false)
                        links.openUri(CLAUDE_CONNECTORS)
                    },
                )
            }
        }
        val tokens = (state.tokens as? Loadable.Ready)?.value
        if (!tokens.isNullOrEmpty()) {
            item {
                SectionHeader(stringResource(R.string.feature_settings_connections), Modifier.padding(top = 20.dp))
                WalletPanel(Modifier.fillMaxWidth()) {
                    Rows(tokens, { it.id }) { t -> TokenRow(t, onDisconnect = { actions.askDisconnect(t) }) }
                }
            }
        } else if (tokens == null) {
            item { NotReady(state.tokens) }
        }
        item {
            // Payments read from the user's mail by their own assistant: what to paste to it. The steps it follows are the server's (internal/mcp, email.go).
            val prompt = stringResource(R.string.feature_settings_email_prompt)
            SectionHeader(stringResource(R.string.feature_settings_from_email), Modifier.padding(top = 20.dp))
            WalletPanel(Modifier.fillMaxWidth()) {
                CopyRow(stringResource(R.string.feature_settings_copy_prompt), onCopy = { onCopy(prompt, false) }) { Text(prompt) }
            }
        }
        item { WithToken(state, actions::create, onCopy) }
    }
    state.disconnecting?.let { t ->
        AlertDialog(
            onDismissRequest = { actions.askDisconnect(null) },
            text = { Text(stringResource(R.string.feature_settings_disconnect_question, t.name)) },
            confirmButton = { TextButton(onClick = actions::disconnect) { Text(stringResource(R.string.feature_settings_disconnect), color = WalletTheme.colors.danger) } },
            dismissButton = { TextButton(onClick = { actions.askDisconnect(null) }) { Text(stringResource(DesignSystemR.string.designsystem_cancel)) } },
        )
    }
}

private const val CLAUDE_CONNECTORS = "https://claude.ai/customize/connectors"

/** A row that copies what it says; [label] is what TalkBack says a tap copies. */
@Composable
private fun CopyRow(label: String, onCopy: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val copyLabel = stringResource(R.string.feature_settings_copy)
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "$copyLabel: $label", onClick = onCopy).padding(horizontal = PageMargin, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
        LineIcon(WalletIcons.copy, contentDescription = null, tint = WalletTheme.colors.muted, size = 20.dp)
    }
}

/** Something to paste elsewhere as it is, tapped to copy. */
@Composable
private fun Code(name: String, text: String, onCopy: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(name, style = MaterialTheme.typography.titleSmall)
        Column(Modifier.clip(MaterialTheme.shapes.small).background(WalletTheme.colors.sunken)) {
            CopyRow(name, onCopy) { Text(text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** For a client that can't sign in by itself: a token, and it in Claude Code's command and Claude Desktop's config. Closed till it's wanted. */
@Composable
private fun WithToken(state: ClaudeUiState, onCreate: (String) -> Unit, onCopy: (String, Boolean) -> Unit) {
    var open by rememberSaveable { mutableStateOf(state.fresh != null) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "token-open")
    val fresh = state.fresh?.token
    val token = fresh ?: "<your token>"
    val code = "claude mcp add --transport http wallet ${state.address} --header \"Authorization: Bearer $token\""
    val desktop = """
        {
          "mcpServers": {
            "wallet": {
              "command": "npx",
              "args": ["-y", "mcp-remote", "${state.address}", "--header", "Authorization:${'$'}{WALLET_TOKEN}"],
              "env": { "WALLET_TOKEN": "Bearer $token" }
            }
          }
        }
    """.trimIndent()
    WalletPanel(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Row(
            Modifier.fillMaxWidth().toggleable(value = open, role = Role.Button, onValueChange = { open = it }).padding(PageMargin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.feature_settings_with_token), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            LineIcon(WalletIcons.expand, contentDescription = null, size = 20.dp, modifier = Modifier.rotate(turn))
        }
        AnimatedVisibility(
            open,
            enter = expandVertically(WalletMotion.piece()) + fadeIn(WalletMotion.fadeIn()),
            exit = shrinkVertically(WalletMotion.piece()) + fadeOut(WalletMotion.fadeOut()),
        ) {
            Column(Modifier.padding(start = PageMargin, end = PageMargin, bottom = PageMargin), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                NewToken(state.busy, onCreate)
                if (fresh != null) Code(stringResource(R.string.feature_settings_copy_token), fresh) { onCopy(fresh, true) }
                Code("Claude Code", code) { onCopy(code, fresh != null) }
                Code("claude_desktop_config.json", desktop) { onCopy(desktop, fresh != null) }
            }
        }
    }
}

@Composable
private fun NewToken(busy: Boolean, onCreate: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    fun create() {
        onCreate(name)
        name = ""
    }
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FormField(
            value = name,
            onValueChange = { name = it.take(60) },
            label = { Text(stringResource(R.string.feature_settings_token_name)) },
            placeholder = { Text("Claude Desktop") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { create() }),
            modifier = Modifier.weight(1f),
        )
        Button(onClick = ::create, enabled = !busy) { Text(stringResource(R.string.feature_settings_make_token)) }
    }
}

@Composable
private fun TokenRow(token: McpToken, onDisconnect: () -> Unit) {
    val used = token.lastUsedAt?.let { stringResource(R.string.feature_settings_last_used_day, shortDateTime(it, "yMMMd")) }
        ?: stringResource(R.string.feature_settings_not_used)
    WalletListItem(
        headline = { Text(token.name) },
        supporting = { Text(used) },
        trailing = { TextButton(onClick = onDisconnect) { Text(stringResource(R.string.feature_settings_disconnect), color = WalletTheme.colors.danger) } },
    )
}
