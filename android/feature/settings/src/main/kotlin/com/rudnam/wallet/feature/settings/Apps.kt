package com.rudnam.wallet.feature.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.data.notify.PhoneApp
import com.rudnam.wallet.core.data.notify.amountIn
import com.rudnam.wallet.core.designsystem.component.Button
import com.rudnam.wallet.core.designsystem.component.OutlinedButton
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.ui.serverText
import com.rudnam.wallet.core.ui.R as CoreUiR

/** The apps RudWallet reads out of the box, by package, as the list names them. */
internal val builtInApps = listOf(
    PhoneApp("com.google.android.apps.walletnfcrel", "Google Wallet"),
    PhoneApp("jp.ne.paypay.android.app", "PayPay"),
    PhoneApp("com.smbc_card.vpass", "Vpass"),
)

/**
 * Payment notifications › Apps: the apps whose notifications are read, the
 * built-in ones and those the user added alike, each with its switch, and
 * Add an app. Tapping an added app opens [AppSheet].
 */
@Composable
internal fun Apps(
    builtIn: List<PhoneApp>,
    picked: List<PhoneApp>,
    learned: Set<String>,
    off: Set<String>,
    icon: (String) -> ImageBitmap?,
    onSwitch: (PhoneApp, Boolean) -> Unit,
    onOpen: (PhoneApp) -> Unit,
    onAdd: () -> Unit,
) {
    WalletPanel(Modifier.fillMaxWidth()) {
        for (app in builtIn) {
            val on = app.packageName !in off
            AppRow(app, icon, on, onSwitch, Modifier.toggleable(on, role = Role.Switch) { onSwitch(app, it) }, ownSwitch = false)
            RowDivider()
        }
        for (app in picked) {
            val on = app.packageName !in off
            val learning = on && app.packageName !in learned
            AppRow(app, icon, on, onSwitch, Modifier.clickable { onOpen(app) }, ownSwitch = true, status = if (learning) stringResource(R.string.feature_settings_app_learning) else null)
            RowDivider()
        }
        WalletListItem(
            modifier = Modifier.clickable(onClick = onAdd),
            headline = { Text(stringResource(R.string.feature_settings_app_add)) },
            leading = {
                Box(Modifier.size(40.dp).background(WalletTheme.colors.sunken, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                    LineIcon(WalletIcons.plus, contentDescription = null, size = 20.dp)
                }
            },
        )
    }
}

/** An app and its switch. [ownSwitch]: the row does something else, so the switch is tapped (and read out) by itself. */
@Composable
private fun AppRow(
    app: PhoneApp,
    icon: (String) -> ImageBitmap?,
    on: Boolean,
    onSwitch: (PhoneApp, Boolean) -> Unit,
    modifier: Modifier,
    ownSwitch: Boolean,
    status: String? = null,
) {
    WalletListItem(
        modifier = modifier,
        headline = { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supporting = status?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        leading = { AppIcon(app, icon) },
        trailing = {
            if (ownSwitch) {
                Switch(checked = on, onCheckedChange = { onSwitch(app, it) }, modifier = Modifier.semantics { contentDescription = app.label })
            } else {
                Switch(checked = on, onCheckedChange = null)
            }
        },
    )
}

/** An added app: how it's read, and stopping that or forgetting what it learned. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppSheet(app: PhoneApp, learned: Boolean, icon: (String) -> ImageBitmap?, onForget: () -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = WalletTheme.colors.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppIcon(app, icon)
                Text(app.label, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            }
            if (!learned) {
                Text(
                    stringResource(R.string.feature_settings_app_learning_help),
                    style = MaterialTheme.typography.bodyMedium,
                    color = WalletTheme.colors.muted,
                )
            }
            if (learned) OutlinedButton(onClick = onForget) { Text(stringResource(R.string.feature_settings_app_forget)) }
            OutlinedButton(onClick = onRemove) { Text(stringResource(R.string.feature_settings_app_remove, app.label)) }
        }
    }
}

/** The phone's apps, searchable by name; picking one adds it and closes the sheet. Null [apps] while they're listed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddAppSheet(apps: List<PhoneApp>?, icon: (String) -> ImageBitmap?, onPick: (PhoneApp) -> Unit, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = WalletTheme.colors.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.feature_settings_app_add), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.feature_settings_app_find)) },
                leadingIcon = { LineIcon(WalletIcons.search, contentDescription = null, tint = WalletTheme.colors.muted, size = 18.dp) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            LineIcon(WalletIcons.close, contentDescription = stringResource(CoreUiR.string.core_ui_clear), size = 18.dp)
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
            if (apps == null) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) }
            } else {
                val shown = remember(apps, query) { apps.filter { it.label.contains(query.trim(), ignoreCase = true) } }
                if (shown.isEmpty()) {
                    Text(
                        stringResource(R.string.feature_settings_app_none, query.trim()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = WalletTheme.colors.muted,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
                    items(shown, key = { it.packageName }) { app ->
                        WalletListItem(
                            modifier = Modifier.clickable { onPick(app) },
                            headline = { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leading = { AppIcon(app, icon) },
                        )
                    }
                }
            }
        }
    }
}

/** The app's own icon, or its first letter on a tile where the phone has none. */
@Composable
private fun AppIcon(app: PhoneApp, icon: (String) -> ImageBitmap?) {
    val bitmap = remember(app.packageName) { icon(app.packageName) }
    if (bitmap != null) {
        Image(bitmap, contentDescription = null, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)))
    } else {
        Box(Modifier.size(40.dp).background(WalletTheme.colors.sunken, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            Text(app.label.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = WalletTheme.colors.muted)
        }
    }
}

// ---------- Teach RudWallet this ----------

/** A piece of a notification the user can tap: a word, a number, a mark. [range] is where it is in the title and text joined by "\n". */
internal data class Piece(val text: String, val range: IntRange, val line: Int)

/**
 * A notification's title and text cut into pieces to tap: at spaces, at
 * punctuation, and where the script changes (so "利用先：ローソン" is
 * 利用先, ：, ローソン), a number keeping its commas and points.
 */
internal fun pieces(full: String): List<Piece> {
    fun kind(i: Int): Int {
        val c = full[i]
        return when {
            c.isWhitespace() -> 0
            c.isDigit() -> 1
            (c == ',' || c == '.' || c == '\'') && i > 0 && full[i - 1].isDigit() && i + 1 < full.length && full[i + 1].isDigit() -> 1
            Character.UnicodeScript.of(c.code) == Character.UnicodeScript.HAN -> 2
            Character.UnicodeScript.of(c.code) == Character.UnicodeScript.HIRAGANA -> 3
            Character.UnicodeScript.of(c.code) == Character.UnicodeScript.KATAKANA || c == 'ー' -> 4
            c.isLetter() || c == '&' || c == '\'' || c == '’' || c == '-' -> 5
            else -> 6 + i // each mark on its own
        }
    }
    val out = mutableListOf<Piece>()
    var line = 0
    var i = 0
    while (i < full.length) {
        if (full[i] == '\n') line++
        val k = kind(i)
        var j = i + 1
        while (k in 1..5 && j < full.length && kind(j) == k) j++
        if (k != 0) out += Piece(full.substring(i, j), i..<j, line)
        i = j
    }
    return out
}

/**
 * Teach RudWallet this: three questions, one at a time. Tap the amount
 * (offered already where one is found), tap the shop's name (or skip), paid
 * or received. The notification is shown as it reads, each word tappable.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun TeachSheet(teaching: Teaching, onTeach: (amount: IntRange, shop: IntRange?, moneyIn: Boolean) -> Unit, onDismiss: () -> Unit, step0: Int = 0) {
    val n = teaching.notification
    val full = n.title + "\n" + n.text
    val all = remember(full) { pieces(full) }
    val guess = remember(full) { amountIn(full)?.let { a -> all.indices.filter { all[it].range.first <= a.last && a.first <= all[it].range.last } } }
    var step by rememberSaveable { mutableStateOf(step0) }
    // Selections as piece indices, first to last.
    var amount by rememberSaveable(stateSaver = rangeSaver) { mutableStateOf(guess?.let { it.first()..it.last() }) }
    var shop by rememberSaveable(stateSaver = rangeSaver) { mutableStateOf<IntRange?>(null) }
    var moneyIn by rememberSaveable { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun range(r: IntRange) = all[r.first].range.first..all[r.last].range.last

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = WalletTheme.colors.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.feature_settings_teach_step, step + 1), style = MaterialTheme.typography.labelMedium, color = WalletTheme.colors.muted)
            Text(
                stringResource(
                    when (step) {
                        0 -> R.string.feature_settings_teach_amount
                        1 -> R.string.feature_settings_teach_shop
                        else -> R.string.feature_settings_teach_way
                    },
                ),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            if (step == 1) Text(stringResource(R.string.feature_settings_teach_shop_help), style = MaterialTheme.typography.bodyMedium, color = WalletTheme.colors.muted)

            // The notification, as a card that reads like it: its title, then its text.
            Column(Modifier.fillMaxWidth().background(WalletTheme.colors.sunken, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for ((line, ps) in all.withIndex().groupBy { it.value.line }) {
                    // A mark stays with the piece before it ("AM." doesn't wrap as "AM" and ".").
                    val units = mutableListOf<MutableList<IndexedValue<Piece>>>()
                    for (ip in ps) {
                        val p = ip.value
                        val glued = units.isNotEmpty() && p.text.length == 1 && !p.text[0].isLetterOrDigit() && full[p.range.first - 1] != ' '
                        if (glued) units.last() += ip else units += mutableListOf(ip)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        for (unit in units) Row {
                        for ((i, p) in unit) {
                            val inAmount = amount?.contains(i) == true
                            val inShop = shop?.contains(i) == true
                            val tint = when {
                                inAmount -> WalletTheme.colors.action
                                inShop -> WalletTheme.colors.positive
                                else -> null
                            }
                            Text(
                                p.text,
                                style = if (line == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                                fontWeight = if (tint != null || line == 0) FontWeight.SemiBold else null,
                                color = tint ?: WalletTheme.colors.text,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(tint?.copy(alpha = 0.16f) ?: androidx.compose.ui.graphics.Color.Transparent)
                                    .let { m ->
                                        if (step == 2) {
                                            m
                                        } else {
                                            m.semantics { selected = if (step == 0) inAmount else inShop }
                                                .clickable(role = Role.Checkbox) {
                                                    if (step == 0) {
                                                        amount = i..i
                                                        if (shop?.contains(i) == true) shop = null
                                                    } else if (amount?.contains(i) != true) {
                                                        shop = tapped(shop, i)
                                                    }
                                                }
                                        }
                                    }
                                    .padding(horizontal = 1.dp, vertical = 2.dp),
                            )
                        }
                        }
                    }
                }
            }

            if (step == 2) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(selected = !moneyIn, onClick = { moneyIn = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                        Text(stringResource(R.string.feature_settings_teach_paid))
                    }
                    SegmentedButton(selected = moneyIn, onClick = { moneyIn = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                        Text(stringResource(R.string.feature_settings_teach_received))
                    }
                }
            }

            teaching.problem?.let {
                Text(
                    when (it) {
                        is PageMessage.Refused -> serverText(it.message)
                        PageMessage.Offline -> stringResource(R.string.feature_settings_offline)
                        is PageMessage.Said -> stringResource(it.text, it.arg)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = WalletTheme.colors.attention,
                )
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (step > 0) TextButton(onClick = { step-- }) { Text(stringResource(CoreUiR.string.core_ui_back)) }
                Spacer(Modifier.weight(1f))
                val label = when {
                    step == 2 -> R.string.feature_settings_teach_save
                    step == 1 && shop == null -> R.string.feature_settings_teach_skip
                    else -> R.string.feature_settings_teach_next
                }
                Button(
                    onClick = {
                        if (step < 2) {
                            step++
                        } else {
                            amount?.let { onTeach(range(it), shop?.let(::range), moneyIn) }
                        }
                    },
                    enabled = amount != null && !teaching.busy,
                ) {
                    if (teaching.busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = WalletTheme.colors.onAction) else Text(stringResource(label))
                }
            }
        }
    }
}

/** Keeps a selection (or none) across the screen turning, as its first and last. */
private val rangeSaver = Saver<IntRange?, IntArray>(
    save = { r -> r?.let { intArrayOf(it.first, it.last) } ?: intArrayOf() },
    restore = { a -> if (a.size == 2) a[0]..a[1] else null },
)

/**
 * A selection of pieces after tapping piece [i]: the first tap selects it;
 * one next to the selection adds it, or takes off an end; any other starts
 * again from it.
 */
internal fun tapped(sel: IntRange?, i: Int): IntRange? = when {
    sel == null -> i..i
    sel.first == i && sel.last == i -> null
    i == sel.first -> (i + 1)..sel.last
    i == sel.last -> sel.first..(i - 1)
    i == sel.first - 1 -> i..sel.last
    i == sel.last + 1 -> sel.first..i
    else -> i..i
}
