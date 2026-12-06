package com.rudnam.wallet.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.ui.Currencies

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
 * pays in. It starts on the phone's region's currency (else the server's
 * guess, from the same), so most people only tap Continue; the rest search.
 * It can change in Settings until the first record.
 */
@Composable
internal fun WelcomeScreen(
    guessed: String?,
    phone: List<String>,
    confirming: Boolean,
    onContinue: (String) -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val locale = LocalLocale.current.platformLocale
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val current = chosen ?: phone.firstOrNull() ?: guessed
    Scaffold(
        containerColor = WalletTheme.colors.ground,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Button(
                    onClick = { current?.let(onContinue) },
                    enabled = current != null && !confirming,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = WalletTheme.colors.action, contentColor = WalletTheme.colors.onAction),
                ) {
                    if (confirming) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = WalletTheme.colors.onAction)
                    } else {
                        Text(
                            current?.let { stringResource(R.string.feature_settings_welcome_continue_with, Currencies.name(it, locale)) }
                                ?: stringResource(R.string.feature_settings_welcome_continue),
                        )
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "intro") {
                Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.feature_settings_welcome_title),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(stringResource(R.string.feature_settings_welcome_question), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.feature_settings_welcome_detail),
                        style = MaterialTheme.typography.bodyMedium,
                        color = WalletTheme.colors.muted,
                    )
                }
            }
            currencyPicker(
                query = query,
                onQuery = { query = it },
                chosen = current,
                suggested = suggestedCurrencies(phone + listOfNotNull(guessed), current),
                locale = locale,
                onChoose = { chosen = it },
            )
        }
    }
}
