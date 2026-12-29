package com.rudnam.wallet.feature.signin.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.rudnam.wallet.core.ui.Page
import com.rudnam.wallet.feature.signin.SignInDestination
import kotlinx.serialization.Serializable

/**
 * Signing in, the app's first page when nobody is: the website's #/signin.
 * [deleted]: the account was just deleted, and it says so.
 */
@Serializable
data class SignInRoute(val deleted: Boolean = false)

fun NavGraphBuilder.signInScreen() {
    composable<SignInRoute> { Page { SignInDestination() } }
}
