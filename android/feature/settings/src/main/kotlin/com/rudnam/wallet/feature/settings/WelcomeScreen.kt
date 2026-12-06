package com.rudnam.wallet.feature.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.component.FieldLabel
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.AccountKind
import com.rudnam.wallet.core.model.WalletSettings
import com.rudnam.wallet.core.ui.AccountCard
import com.rudnam.wallet.core.ui.Currencies
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.kindName
import kotlinx.coroutines.launch
import java.util.Locale
import com.rudnam.wallet.core.designsystem.R as DesignSystemR

@Composable
internal fun WelcomeDestination(viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val confirming by viewModel.confirming.collectAsStateWithLifecycle()
    // The page's own snackbar: it shows without the app's tabs.
    val snackbar = remember { SnackbarHostState() }
    SettingsMessages(viewModel, snackbar)
    WelcomeScreen(
        guessed = state.wallet?.settings?.currency,
        phone = remember { Currencies.phone() },
        confirming = confirming,
        onContinue = viewModel::confirmCurrency,
        snackbar = snackbar,
    )
}

/**
 * The first page of a new wallet, before Wallet: which currency the user
 * pays in. It shows one answer, the phone's region's currency (else the
 * server's guess, from the same), with Wallet's own cards in it, so most
 * people only tap Continue; Change opens every currency in a sheet.
 * It can change in Settings until the first record.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WelcomeScreen(
    guessed: String?,
    phone: List<String>,
    confirming: Boolean,
    onContinue: (String) -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    /** Starts with the sheet of every currency open (for its screenshot). */
    choosing: Boolean = false,
) {
    val locale = LocalLocale.current.platformLocale
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var sheetOpen by rememberSaveable { mutableStateOf(choosing) }
    val suggested = phone.firstOrNull() ?: guessed
    val current = chosen ?: suggested
    Scaffold(
        containerColor = WalletTheme.colors.ground,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { current?.let(onContinue) },
                    enabled = current != null && !confirming,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = WalletTheme.colors.action, contentColor = WalletTheme.colors.onAction),
                ) {
                    if (confirming) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = WalletTheme.colors.onAction)
                    } else {
                        Text(stringResource(R.string.feature_settings_welcome_continue), style = MaterialTheme.typography.titleMedium)
                    }
                }
                Text(
                    stringResource(R.string.feature_settings_welcome_later),
                    style = MaterialTheme.typography.bodySmall,
                    color = WalletTheme.colors.muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(32.dp))
            Image(
                painterResource(DesignSystemR.drawable.core_designsystem_logo),
                contentDescription = null,
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)),
            )
            Spacer(Modifier.height(20.dp))
            Text(
                stringResource(R.string.feature_settings_welcome_title),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.feature_settings_welcome_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = WalletTheme.colors.muted,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))
            current?.let { CardsIn(it, locale) }
            Spacer(Modifier.height(32.dp))
            FieldLabel(stringResource(R.string.feature_settings_welcome_question), Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp))
            current?.let {
                CurrencyRow(
                    code = it,
                    locale = locale,
                    why = stringResource(if (chosen == null && it in phone) R.string.feature_settings_welcome_from_region else R.string.feature_settings_welcome_your_choice),
                    onChange = { sheetOpen = true },
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (sheetOpen) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val scope = rememberCoroutineScope()
        var query by rememberSaveable { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { sheetOpen = false },
            sheetState = sheet,
            containerColor = WalletTheme.colors.ground,
        ) {
            Text(
                stringResource(R.string.feature_settings_welcome_choose),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp).semantics { heading() },
            )
            LazyColumn(
                Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                currencyPicker(
                    query = query,
                    onQuery = { query = it },
                    chosen = current,
                    suggested = suggestedCurrencies(phone + listOfNotNull(guessed), current),
                    locale = locale,
                    onChoose = {
                        chosen = it
                        scope.launch { sheet.hide() }.invokeOnCompletion { sheetOpen = false }
                    },
                )
            }
        }
    }
}

/**
 * What Wallet will look like: a bank card behind a cash card, as its card
 * stack draws them, with amounts in [code], so the choice is seen, not read.
 */
@Composable
private fun CardsIn(code: String, locale: Locale) {
    AnimatedContent(
        targetState = code,
        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
        label = "currency preview",
    ) { c ->
        val exponent = runCatching { java.util.Currency.getInstance(c).defaultFractionDigits }.getOrNull()?.coerceIn(0, 3) ?: 2
        val format = remember(c, locale) { MoneyFormat(locale, WalletSettings(c, exponent, autoConfirm = false, defaultAccountId = null)) }
        val major = Math.round(Math.pow(10.0, exponent.toDouble()))
        val bank = Account(0, stringResource(kindName(AccountKind.Bank)), AccountKind.Bank, 0, 182_400 * major, "#3b82c4", false)
        val cash = Account(1, stringResource(kindName(AccountKind.Cash)), AccountKind.Cash, 0, 12_850 * major, "#2f5d50", false)
        Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            AccountCard(bank, format, Modifier.scale(0.92f), front = false)
            AccountCard(cash, format, Modifier.padding(top = 44.dp))
        }
    }
}

/** The currency chosen: its sign large in a tile, its name, why it's suggested, and Change. */
@Composable
private fun CurrencyRow(code: String, locale: Locale, why: String, onChange: () -> Unit) {
    val haptics = rememberHaptics()
    val colors = WalletTheme.colors
    Surface(
        onClick = {
            haptics.select()
            onChange()
        },
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.border),
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(colors.sunken), contentAlignment = Alignment.Center) {
                Text(
                    Currencies.symbol(code, locale)?.takeIf { it.length <= 3 } ?: code,
                    style = if ((Currencies.symbol(code, locale)?.length ?: 3) <= 1) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(Currencies.name(code, locale), style = MaterialTheme.typography.titleMedium)
                Text("$code · $why", style = MaterialTheme.typography.bodySmall, color = colors.muted)
            }
            Text(stringResource(R.string.feature_settings_welcome_change), style = MaterialTheme.typography.labelLarge, color = colors.action)
        }
    }
}
