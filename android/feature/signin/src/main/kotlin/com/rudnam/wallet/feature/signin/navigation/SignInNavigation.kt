package com.rudnam.wallet.feature.signin.navigation

import androidx.compose.runtime.remember
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.rudnam.wallet.core.ui.Page
import com.rudnam.wallet.feature.signin.SignInDestination
import kotlinx.serialization.Serializable

/**
 * Signing in, the app's first page when nobody is: the website's #/signin.
 * [deleted]: the account was just deleted, and it says so. [signUp]: it opens on making one.
 */
@Serializable
data class SignInRoute(val deleted: Boolean = false, val signUp: Boolean = false)

/** [onBack]: a step back to the first screens; null where there's nowhere to go back to. */
fun NavGraphBuilder.signInScreen(onBack: () -> (() -> Unit)?) {
    composable<SignInRoute> { Page { SignInDestination(remember { onBack() }) } }
}
