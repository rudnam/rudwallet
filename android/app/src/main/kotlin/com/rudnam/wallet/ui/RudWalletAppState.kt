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
import androidx.navigation.toRoute
import com.rudnam.wallet.core.model.ImportSource
import com.rudnam.wallet.core.model.Start
import com.rudnam.wallet.feature.account.navigation.AccountRoute
import com.rudnam.wallet.feature.activity.navigation.ActivityRoute
import com.rudnam.wallet.feature.activity.navigation.DuplicatesRoute
import com.rudnam.wallet.feature.check.navigation.CheckRoute
import com.rudnam.wallet.feature.goals.navigation.GoalRoute
import com.rudnam.wallet.feature.goals.navigation.GoalsRoute
import com.rudnam.wallet.feature.imports.navigation.CardRoute
import com.rudnam.wallet.feature.imports.navigation.ImportReviewRoute
import com.rudnam.wallet.feature.imports.navigation.ImportRoute
import com.rudnam.wallet.feature.insights.navigation.InsightsRoute
import com.rudnam.wallet.feature.insights.navigation.RecurringRoute
import com.rudnam.wallet.feature.insights.navigation.UpcomingRoute
import com.rudnam.wallet.feature.record.navigation.AddRoute
import com.rudnam.wallet.feature.settings.navigation.SettingsRoute
import com.rudnam.wallet.feature.settings.navigation.SettingsSectionRoute
import com.rudnam.wallet.feature.signin.navigation.SignInRoute
import com.rudnam.wallet.feature.start.navigation.PayAppsRoute
import com.rudnam.wallet.feature.start.navigation.StartRoute
import com.rudnam.wallet.feature.wallet.navigation.WalletRoute
import com.rudnam.wallet.navigation.TopLevelDestination
import com.rudnam.wallet.navigation.isFlow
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
        // Adding a record, over the page shown now.
        if (page == "add") {
            navController.navigate(AddRoute) { launchSingleTop = true }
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
        // What's waiting for a check, one card at a time.
        if (page == "review") {
            navController.navigate(CheckRoute) { launchSingleTop = true }
            return
        }
        // Activity, with its filters.
        if (page == "records") {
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

    /** Whether one of those that rise from the bottom is on screen (adding a record, payday). */
    val onFlow: Boolean
        @Composable get() = page?.destination?.isFlow() == true

    private inline fun <reified T : Any> on() = navController.currentBackStackEntry?.destination?.hasRoute<T>() == true

    /** The sign-in page is up (signed out). */
    val onSignIn: Boolean
        get() = on<SignInRoute>()

    /** Only the sign-in page; [deleted]: the account was just deleted, and it says so. */
    fun showSignIn(deleted: Boolean = false) {
        navController.navigate(SignInRoute(deleted)) { popUpTo(0) { inclusive = true } }
    }

    /** What stands between someone and the app, by itself: Back leaves the app, rather than skipping it. */
    fun show(gate: Gate) {
        when (gate) {
            Gate.SignIn -> if (!onSignIn) showSignIn()
            // Signing in from the first screens is on top of them.
            Gate.Start -> if (!on<StartRoute>() && !onSignIn) only(StartRoute())
            Gate.StartInside -> if (!on<StartRoute>() || !navController.currentBackStackEntry!!.toRoute<StartRoute>().inside) only(StartRoute(inside = true))
            Gate.PayApps -> if (!on<PayAppsRoute>()) only(PayAppsRoute)
            Gate.Open -> if (on<SignInRoute>() || on<StartRoute>() || on<PayAppsRoute>()) showWallet()
        }
    }

    private fun only(route: Any) = navController.navigate(route) { popUpTo(0) { inclusive = true } }

    fun showWallet() {
        navController.navigate(WalletRoute) { popUpTo(0) { inclusive = true } }
    }
}

/** Where someone is before the app's own pages: [Open] is past it all. */
enum class Gate {
    /** New on this phone: what they're saving for. */
    Start,
    SignIn,

    /** Signed in, with a wallet that isn't set up. */
    StartInside,

    /** Just signed up: which apps they pay with. */
    PayApps,
    Open,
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
