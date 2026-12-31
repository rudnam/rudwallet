package com.rudnam.wallet.core.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.FormField
import com.rudnam.wallet.core.designsystem.component.Switch
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletSheet
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.PhoneApp

/** The apps it reads out of the box, by package, as the list names them. */
val builtInApps = listOf(
    PhoneApp("com.google.android.apps.walletnfcrel", "Google Wallet"),
    PhoneApp("jp.ne.paypay.android.app", "PayPay"),
    PhoneApp("com.smbc_card.vpass", "Vpass"),
    PhoneApp("com.felicanetworks.mfm.main", "Osaifu-Keitai"),
)

/** An app and its switch. [ownSwitch]: the row does something else, so the switch is tapped (and read out) by itself. */
@Composable
fun AppRow(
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

/** The phone's apps, searchable by name; picking one adds it and closes the sheet. Null [apps] while they're listed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddAppSheet(apps: List<PhoneApp>?, icon: (String) -> ImageBitmap?, onPick: (PhoneApp) -> Unit, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by rememberSaveable { mutableStateOf("") }
    WalletSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.core_ui_app_add), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            FormField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.core_ui_app_find)) },
                leadingIcon = { LineIcon(WalletIcons.search, contentDescription = null, tint = WalletTheme.colors.muted, size = 18.dp) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            LineIcon(WalletIcons.close, contentDescription = stringResource(R.string.core_ui_clear), size = 18.dp)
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
                        stringResource(R.string.core_ui_app_none, query.trim()),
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
fun AppIcon(app: PhoneApp, icon: (String) -> ImageBitmap?) {
    val bitmap = remember(app.packageName) { icon(app.packageName) }
    if (bitmap != null) {
        Image(bitmap, contentDescription = null, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)))
    } else {
        Box(Modifier.size(40.dp).background(WalletTheme.colors.sunken, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            Text(app.label.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = WalletTheme.colors.muted)
        }
    }
}
