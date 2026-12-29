package com.rudnam.wallet.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.rudnam.wallet.core.model.ImportSource
import com.rudnam.wallet.feature.account.navigation.AccountRoute
import com.rudnam.wallet.feature.activity.navigation.ActivityRoute
import com.rudnam.wallet.feature.activity.navigation.DuplicatesRoute
import com.rudnam.wallet.feature.goals.navigation.GoalRoute
import com.rudnam.wallet.feature.goals.navigation.GoalsRoute
import com.rudnam.wallet.feature.imports.navigation.CardRoute
import com.rudnam.wallet.feature.imports.navigation.ImportReviewRoute
import com.rudnam.wallet.feature.imports.navigation.ImportRoute
import com.rudnam.wallet.feature.insights.navigation.InsightsRoute
import com.rudnam.wallet.feature.insights.navigation.RecurringRoute
import com.rudnam.wallet.feature.insights.navigation.UpcomingRoute
import com.rudnam.wallet.feature.record.navigation.RecordRoute
import com.rudnam.wallet.feature.settings.navigation.SettingsRoute
import com.rudnam.wallet.feature.settings.navigation.SettingsSectionRoute
import com.rudnam.wallet.feature.settings.navigation.WelcomeRoute
import com.rudnam.wallet.feature.signin.navigation.SignInRoute
import com.rudnam.wallet.feature.wallet.navigation.WalletRoute
import com.rudnam.wallet.navigation.TopLevelDestination
import java.net.URLDecoder

/** The app's navigation, in one place the app's UI reads. */
@Stable
class RudWalletAppState(val navController: NavHostController) {
    /** The page on screen: the top entry that isn't a dialog (a sheet over a page leaves the page showing). */
    private val page: NavBackStackEntry?
        @Composable get() = navController.visibleEntries.collectAsState().value.lastOrNull { it.destination.navigatorName != "dialog" }

    /** The tab whose page is shown now: the tabs show only there. A page under a tab has its own way back. */
    val currentTab: TopLevelDestination?
        @Composable get() {
            val destination = page?.destination ?: return null
            return TopLevelDestination.entries.firstOrNull { destination.hasRoute(it.route::class) }
        }

    fun navigateToTab(tab: TopLevelDestination) {
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    /**
     * Opens a page by the website's path for it (the widgets' links, and
     * pages that link to each other): "home", "records?account=3",
     * "settings?section=rules". A page the app hasn't got opens Wallet.
     */
    fun openPath(path: String) {
        val page = path.substringBefore('?').ifEmpty { "home" }
        // The record sheet, over the page shown now.
        if (page == "add") {
            navController.navigate(RecordRoute())
            return
        }
        // Home is Wallet, where the app starts: back to it, whatever was opened over it.
        if (page == "home") {
            if (!navController.popBackStack(WalletRoute, inclusive = false)) showWallet()
            return
        }
        // An account, opened from its card.
        if (page == "account") {
            PathParams.id(path)?.let { navController.navigate(AccountRoute(it)) }
            return
        }
        // Activity (records, and review, which opens the same page), with its filters.
        if (page == "records" || page == "review") {
            if (path == page) navigateToTab(TopLevelDestination.Activity) else navController.navigate(ActivityRoute.fromPath(path))
            return
        }
        // The possible duplicates set aside automatically.
        if (page == "duplicates") {
            navController.navigate(DuplicatesRoute)
            return
        }
        // Insights with a period or an account chosen, or at its budgets, to change them.
        if (page == "stats" && path != page) {
            navController.navigate(InsightsRoute.fromPath(path))
            return
        }
        if (page == "budgets") {
            navController.navigate(InsightsRoute(budgets = true))
            return
        }
        if (page == "recurring") {
            navController.navigate(PathParams.get(path, "kind")?.let { RecurringRoute(it) } ?: RecurringRoute())
            return
        }
        if (page == "upcoming") {
            navController.navigate(UpcomingRoute)
            return
        }
        // Goals with the sheet for a new one open, or one goal.
        if (page == "goals" && PathParams.get(path, "new") == "1") {
            navController.navigate(GoalsRoute(new = true))
            return
        }
        if (page == "goal") {
            PathParams.id(path)?.let { navController.navigate(GoalRoute(it)) }
            return
        }
        // Importing records, and a transit IC card's page.
        if (page == "settings" && PathParams.get(path, "section") == "import") {
            navController.navigate(ImportRoute)
            return
        }
        // A file shared to the app, or rows pasted: read by whichever import's file it is.
        if (page == "import-file") {
            PathParams.get(path, "uri")?.let { navController.navigate(ImportReviewRoute(ImportSource.Bank.key, URLDecoder.decode(it, "UTF-8"))) }
            return
        }
        if (page == "card") {
            // A card tapped while its page is open shows there.
            if (navController.currentBackStackEntry?.destination?.hasRoute<CardRoute>() != true) navController.navigate(CardRoute)
            return
        }
        // A settings page.
        if (page == "settings") {
            val section = PathParams.get(path, "section")
            if (section in SettingsSectionRoute.NATIVE) {
                navController.navigate(SettingsSectionRoute(section!!))
                return
            }
            navController.navigate(SettingsRoute)
            return
        }
        // Another tab's own page, as the tab itself shows it.
        TopLevelDestination.entries.firstOrNull { it.page == page }?.let {
            navigateToTab(it)
            return
        }
        // Nothing the app has (a link from an older build, say): Wallet.
        openPath("home")
    }

    /** The sign-in page is up (signed out). */
    val onSignIn: Boolean
        get() = navController.currentBackStackEntry?.destination?.hasRoute<SignInRoute>() == true

    /** Only the sign-in page; [deleted]: the account was just deleted, and it says so. */
    fun showSignIn(deleted: Boolean = false) {
        navController.navigate(SignInRoute(deleted)) { popUpTo(0) { inclusive = true } }
    }

    /** The welcome step is up (a new wallet's currency isn't chosen yet). */
    val onWelcome: Boolean
        get() = navController.currentBackStackEntry?.destination?.hasRoute<WelcomeRoute>() == true

    /** Only the welcome step: Back leaves the app, rather than skipping it. */
    fun showWelcome() {
        if (!onWelcome) navController.navigate(WelcomeRoute) { popUpTo(0) { inclusive = true } }
    }

    fun showWallet() {
        navController.navigate(WalletRoute) { popUpTo(0) { inclusive = true } }
    }
}

/** Reading a website path's parameters. */
internal object PathParams {
    fun id(path: String): Long? = get(path, "id")?.toLongOrNull()

    fun get(path: String, name: String): String? =
        path.substringAfter('?', "").split('&').firstOrNull { it.startsWith("$name=") }?.substringAfter('=')
}

@Composable
fun rememberRudWalletAppState(navController: NavHostController = rememberNavController()) =
    remember(navController) { RudWalletAppState(navController) }
