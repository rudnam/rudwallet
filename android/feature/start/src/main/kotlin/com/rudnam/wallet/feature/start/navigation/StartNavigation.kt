package com.rudnam.wallet.feature.start.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.rudnam.wallet.core.ui.Page
import com.rudnam.wallet.feature.start.PayAppsDestination
import com.rudnam.wallet.feature.start.StartDestination
import kotlinx.serialization.Serializable

/** What someone new is saving for, and what they have. [inside]: they're signed in already. */
@Serializable
data class StartRoute(val inside: Boolean = false)

/** The apps someone new pays with, once they have an account. */
@Serializable
data object PayAppsRoute

fun NavGraphBuilder.startScreens(onSignIn: () -> Unit, onSignUp: () -> Unit) {
    composable<StartRoute> { Page { StartDestination(onSignIn, onSignUp) } }
    composable<PayAppsRoute> { Page { PayAppsDestination() } }
}
