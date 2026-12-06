package com.rudnam.wallet.feature.settings.navigation

import androidx.compose.material3.SnackbarHostState
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.rudnam.wallet.core.ui.Page
import com.rudnam.wallet.feature.settings.AccountsDestination
import com.rudnam.wallet.feature.settings.AppearanceDestination
import com.rudnam.wallet.feature.settings.CategoriesDestination
import com.rudnam.wallet.feature.settings.ClaudeDestination
import com.rudnam.wallet.feature.settings.CurrencyDestination
import com.rudnam.wallet.feature.settings.LanguageDestination
import com.rudnam.wallet.feature.settings.NotificationsDestination
import com.rudnam.wallet.feature.settings.RulesDestination
import com.rudnam.wallet.feature.settings.SettingsDestination
import com.rudnam.wallet.feature.settings.SettingsNavigation
import com.rudnam.wallet.feature.settings.WelcomeDestination
import com.rudnam.wallet.feature.settings.WidgetsDestination
import kotlinx.serialization.Serializable

/** Settings, the fourth tab: the website's #/settings. */
@Serializable data object SettingsRoute

/** A new wallet's first page, before Wallet: choosing its currency (the app opens it while the server says it isn't chosen). */
@Serializable data object WelcomeRoute

/**
 * A settings page drawn natively, by the website's ?section=…: accounts,
 * categories, general (the currency), appearance, language, rules (shops
 * and cards), notifications, widgets, claude. Import is still a web page.
 */
@Serializable
data class SettingsSectionRoute(val section: String) {
    companion object {
        val NATIVE = setOf("accounts", "categories", "general", "appearance", "language", "rules", "notifications", "widgets", "claude")
    }
}

fun NavGraphBuilder.settingsScreen(navigation: SettingsNavigation, snackbar: SnackbarHostState) {
    composable<SettingsRoute> { Page { SettingsDestination(navigation, snackbar) } }
    composable<WelcomeRoute> { Page { WelcomeDestination() } }
    composable<SettingsSectionRoute> { entry ->
        Page {
            when (entry.arguments?.getString("section")) {
                "accounts" -> AccountsDestination(navigation, snackbar)
                "categories" -> CategoriesDestination(navigation, snackbar)
                "general" -> CurrencyDestination(navigation, snackbar)
                "appearance" -> AppearanceDestination(navigation)
                "language" -> LanguageDestination(navigation)
                "rules" -> RulesDestination(navigation, snackbar)
                "notifications" -> NotificationsDestination(navigation, snackbar)
                "widgets" -> WidgetsDestination(navigation)
                "claude" -> ClaudeDestination(navigation, snackbar)
            }
        }
    }
}
