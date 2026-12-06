package com.rudnam.wallet.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.ui.Currencies
import java.text.Collator
import java.util.Locale
import com.rudnam.wallet.core.ui.R as CoreUiR

/**
 * Choosing a currency (the welcome step, and Settings › Currency): a search
 * field, then [suggested] (the phone's region's first), then every currency,
 * by name in [locale]. Searching lists only the matches, in one list.
 */
internal fun LazyListScope.currencyPicker(
    query: String,
    onQuery: (String) -> Unit,
    chosen: String?,
    suggested: List<String>,
    locale: Locale,
    onChoose: (String) -> Unit,
) {
    item(key = "search") {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.feature_settings_find_currency)) },
            leadingIcon = { LineIcon(WalletIcons.search, contentDescription = null, tint = WalletTheme.colors.muted, size = 18.dp) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) {
                        LineIcon(WalletIcons.close, contentDescription = stringResource(CoreUiR.string.core_ui_clear), size = 18.dp)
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
                    stringResource(R.string.feature_settings_currency_none, query.trim()),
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
        item(key = "suggested-header") { SectionHeader(stringResource(R.string.feature_settings_currency_suggested)) }
        item(key = "suggested") { CurrencyChoices(suggested, chosen, locale, onChoose) }
    }
    item(key = "all-header") { SectionHeader(stringResource(R.string.feature_settings_currency_all)) }
    item(key = "all") {
        CurrencyChoices(byName(Currencies.codes, locale), chosen, locale, onChoose)
    }
}

/** Currencies in the order of their names in [locale], as its language sorts them. */
private fun byName(codes: List<String>, locale: Locale): List<String> {
    val collator = Collator.getInstance(locale)
    return codes.sortedWith(compareBy(collator) { Currencies.name(it, locale) })
}

/** What to suggest: the phone's region's currencies, the current one, then the most used. */
internal fun suggestedCurrencies(phone: List<String>, current: String?): List<String> =
    (phone + listOfNotNull(current) + Currencies.common).distinct().take(6)

/** Currencies in a panel, one chosen: its name, and its code and sign under it. */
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
                        Text(
                            listOfNotNull(code, Currencies.symbol(code, locale)).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = WalletTheme.colors.muted,
                        )
                    }
                }
                if (i < codes.lastIndex) HorizontalDivider(Modifier.padding(start = 56.dp), color = WalletTheme.colors.border)
            }
        }
    }
}
