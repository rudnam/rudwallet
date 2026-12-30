package com.rudnam.wallet.feature.wallet.navigation

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.rudnam.wallet.core.ui.Page
import com.rudnam.wallet.feature.wallet.WalletDestination
import com.rudnam.wallet.feature.wallet.WalletNavigation
import kotlinx.serialization.Serializable

/** Wallet, the app's start: the website's #/home. */
@Serializable
data object WalletRoute

/** [toCheck]: what's waiting for a check, under the tiles (feature:check's, which the app puts there). */
fun NavGraphBuilder.walletScreen(navigation: WalletNavigation, snackbar: SnackbarHostState, toCheck: @Composable () -> (LazyListScope.(first: Boolean, below: Dp) -> Unit)) {
    composable<WalletRoute> {
        Page { WalletDestination(navigation, snackbar, toCheck()) }
    }
}
