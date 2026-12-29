package com.rudnam.wallet.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.FormField
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.WalletSheet
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Choosing a currency (the first screens, and Settings › Currency): a search
 * field, then [suggested] (the phone's region's first), then every currency,
 * by name in [locale]. Searching lists only the matches, in one list.
 */
fun LazyListScope.currencyPicker(
    query: String,
    onQuery: (String) -> Unit,
    chosen: String?,
    suggested: List<String>,
    locale: Locale,
    onChoose: (String) -> Unit,
) {
    item(key = "search") {
        FormField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.core_ui_find_currency)) },
            leadingIcon = { LineIcon(WalletIcons.search, contentDescription = null, tint = WalletTheme.colors.muted, size = 18.dp) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) {
                        LineIcon(WalletIcons.close, contentDescription = stringResource(R.string.core_ui_clear), size = 18.dp)
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        )
    }
    if (query.isNotBlank()) {
        val found = byName(Currencies.codes.filter { Currencies.matches(it, query, locale) }, locale)
        if (found.isEmpty()) {
            item(key = "none") {
                Text(
                    stringResource(R.string.core_ui_currency_none, query.trim()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = WalletTheme.colors.muted,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        } else {
            item(key = "found") { CurrencyChoices(found, chosen, locale, onChoose) }
        }
        return
    }
    if (suggested.isNotEmpty()) {
        item(key = "suggested") {
            SectionHeader(stringResource(R.string.core_ui_currency_suggested), Modifier.padding(top = 12.dp))
            CurrencyChoices(suggested, chosen, locale, onChoose)
        }
    }
    item(key = "all") {
        SectionHeader(stringResource(R.string.core_ui_currency_all), Modifier.padding(top = 12.dp))
        CurrencyChoices(byName(Currencies.codes, locale), chosen, locale, onChoose)
    }
}

/** Currencies in the order of their names in [locale], as its language sorts them. */
private fun byName(codes: List<String>, locale: Locale): List<String> {
    val collator = Collator.getInstance(locale)
    return codes.sortedWith(compareBy(collator) { Currencies.name(it, locale) })
}

/** What to suggest: the phone's region's currencies, the current one, then the most used. */
fun suggestedCurrencies(phone: List<String>, current: String?): List<String> =
    (phone + listOfNotNull(current) + Currencies.common).distinct().take(6)

/** Currencies in a panel, one chosen: its name, its code under it and its sign at the end. */
@Composable
private fun CurrencyChoices(codes: List<String>, chosen: String?, locale: Locale, onChoose: (String) -> Unit) {
    val haptics = rememberHaptics()
    WalletPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.selectableGroup()) {
            codes.forEachIndexed { i, code ->
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(selected = code == chosen, role = Role.RadioButton, onClick = {
                            if (code != chosen) haptics.select()
                            onChoose(code)
                        })
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = code == chosen, onClick = null)
                    Column(Modifier.weight(1f)) {
                        Text(Currencies.name(code, locale))
                        Text(code, style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted)
                    }
                    Currencies.symbol(code, locale)?.let { Text(it, color = WalletTheme.colors.muted) }
                }
                if (i < codes.lastIndex) RowDivider()
            }
        }
    }
}

/** Every currency in a sheet; one tapped is chosen, and the sheet closes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurrencySheet(chosen: String?, suggested: List<String>, onChoose: (String) -> Unit, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val locale = LocalLocale.current.platformLocale
    var query by rememberSaveable { mutableStateOf("") }
    WalletSheet(onDismiss, sheet) {
        Text(stringResource(R.string.core_ui_currency), Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            currencyPicker(query, { query = it }, chosen, suggested, locale) { code ->
                scope.launch { sheet.hide() }.invokeOnCompletion {
                    onDismiss()
                    onChoose(code)
                }
            }
        }
    }
}
