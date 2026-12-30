package com.rudnam.wallet.ui

import android.provider.Settings
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.testing.TestNavHostController
import androidx.navigation.toRoute
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.feature.account.navigation.AccountRoute
import com.rudnam.wallet.feature.activity.navigation.ActivityRoute
import com.rudnam.wallet.feature.check.navigation.CheckRoute
import com.rudnam.wallet.feature.goals.navigation.GoalRoute
import com.rudnam.wallet.feature.goals.navigation.GoalsRoute
import com.rudnam.wallet.feature.imports.navigation.CardRoute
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** How the app moves between its pages, and which tab shows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RudWalletAppStateTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var state: RudWalletAppState
    private var tab: TopLevelDestination? = null

    @Before
    fun setUp() {
        compose.setContent {
            val context = LocalContext.current
            val nav = remember { TestNavHostController(context).apply { navigatorProvider.addNavigator(ComposeNavigator()) } }
            state = rememberRudWalletAppState(nav)
            NavHost(nav, startDestination = WalletRoute) {
                composable<WalletRoute> {}
                composable<ActivityRoute> {}
                composable<AccountRoute> {}
                composable<InsightsRoute> {}
                composable<RecurringRoute> {}
                composable<UpcomingRoute> {}
                composable<GoalsRoute> {}
                composable<GoalRoute> {}
                composable<ImportRoute> {}
                composable<CardRoute> {}
                composable<SignInRoute> {}
                composable<SettingsRoute> {}
                composable<SettingsSectionRoute> {}
                composable<StartRoute> {}
                composable<PayAppsRoute> {}
                composable<AddRoute> {}
                composable<CheckRoute> {}
            }
            tab = state.currentTab
        }
    }

    private inline fun <reified T : Any> showing() = state.navController.currentBackStackEntry!!.destination.hasRoute<T>()

    @Test
    fun `the first screens are the only page, without the tabs, until Wallet replaces them`() {
        compose.runOnIdle { state.show(Gate.StartInside) }
        compose.runOnIdle {
            assertTrue(state.navController.currentBackStackEntry!!.toRoute<StartRoute>().inside)
            assertNull(tab)
            // Back leaves the app rather than skipping them.
            assertNull(state.navController.previousBackStackEntry)
            state.show(Gate.StartInside) // asked again (the wallet refreshed): still one page
        }
        compose.runOnIdle {
            assertNull(state.navController.previousBackStackEntry)
            state.show(Gate.PayApps)
        }
        compose.runOnIdle {
            assertTrue(showing<PayAppsRoute>())
            assertNull(state.navController.previousBackStackEntry)
            state.show(Gate.Open)
        }
        compose.runOnIdle { assertEquals(TopLevelDestination.Wallet, tab) }
    }

    @Test
    fun `signing up goes over the first screens, and back leads to them`() {
        compose.runOnIdle { state.show(Gate.Start) }
        compose.runOnIdle { state.navController.navigate(SignInRoute(signUp = true)) }
        compose.runOnIdle {
            state.show(Gate.Start) // still signed out: nothing moves
            assertTrue(state.onSignIn)
            assertTrue(state.navController.popBackStack())
            assertTrue(showing<StartRoute>())
        }
    }

    @Test
    fun `adding a record and the check cards open over the page shown, once`() {
        compose.runOnIdle { state.navigateToTab(TopLevelDestination.Goals) }
        for (path in listOf("add", "review")) {
            compose.runOnIdle { repeat(2) { state.openPath(path) } }
            compose.runOnIdle {
                assertTrue(if (path == "add") showing<AddRoute>() else showing<CheckRoute>())
                assertNull(tab)
                assertTrue(state.navController.popBackStack())
                assertTrue(showing<GoalsRoute>())
            }
        }
    }

    @Test
    fun `once past the first screens, a page that's open stays`() {
        compose.runOnIdle { state.navigateToTab(TopLevelDestination.Insights) }
        compose.runOnIdle { state.show(Gate.Open) }
        compose.runOnIdle { assertEquals(TopLevelDestination.Insights, tab) }
    }

    @Test
    fun `a page opens over Wallet, and home goes back to it`() {
        compose.runOnIdle { state.openPath("account?id=3") }
        compose.runOnIdle {
            // The account's own page, without the tabs (it has its own way back).
            assertNull(tab)
            assertEquals(3L, state.navController.currentBackStackEntry!!.toRoute<AccountRoute>().id)
            state.openPath("home")
        }
        compose.runOnIdle {
            assertEquals(TopLevelDestination.Wallet, tab)
            assertFalse(state.navController.popBackStack()) // Wallet is the start: back leaves the app
        }
    }

    @Test
    fun `tabs replace each other, and a page the app hasn't got opens Wallet`() {
        compose.runOnIdle { state.navigateToTab(TopLevelDestination.Insights) }
        compose.runOnIdle {
            assertEquals(TopLevelDestination.Insights, tab)
            state.navigateToTab(TopLevelDestination.Goals)
        }
        compose.runOnIdle {
            assertEquals(TopLevelDestination.Goals, tab)
            // A link from an older build, say.
            state.openPath("connect?client=claude")
        }
        compose.runOnIdle { assertEquals(TopLevelDestination.Wallet, tab) }
    }

    @Test
    fun `recurring payments open from their website path`() {
        compose.runOnIdle { state.openPath("recurring") }
        compose.runOnIdle {
            assertEquals(RecurringRoute(), state.navController.currentBackStackEntry!!.toRoute<RecurringRoute>())
            assertEquals(null, tab)
            state.openPath("recurring?kind=bill")
        }
        compose.runOnIdle {
            assertEquals("bill", state.navController.currentBackStackEntry!!.toRoute<RecurringRoute>().kind)
            state.openPath("upcoming")
        }
        compose.runOnIdle { assertTrue(showing<UpcomingRoute>()) }
    }

    @Test
    fun `what Home opens has a page of its own`() {
        compose.runOnIdle { state.openPath("goals?new=1") }
        compose.runOnIdle {
            assertEquals(TopLevelDestination.Goals, tab)
            assertTrue(state.navController.currentBackStackEntry!!.toRoute<GoalsRoute>().new)
            state.openPath("goal?id=7")
        }
        compose.runOnIdle {
            assertNull(tab)
            assertEquals(7L, state.navController.currentBackStackEntry!!.toRoute<GoalRoute>().id)
            state.openPath("settings")
        }
        compose.runOnIdle {
            // Settings opens over Home, with its own way back.
            assertNull(tab)
            assertTrue(showing<SettingsRoute>())
            state.openPath("records?search=1")
        }
        compose.runOnIdle { assertTrue(state.navController.currentBackStackEntry!!.toRoute<ActivityRoute>().search) }
    }

    @Test
    fun `pages open one after another, each its own`() {
        compose.runOnIdle { state.openPath("budgets") }
        compose.runOnIdle { state.openPath("settings?section=rules") }
        compose.runOnIdle {
            assertTrue(showing<SettingsSectionRoute>())
            assertTrue(state.navController.popBackStack())
            assertTrue(showing<InsightsRoute>())
            assertTrue(state.navController.currentBackStackEntry!!.toRoute<InsightsRoute>().budgets)
            assertTrue(state.navController.popBackStack())
            assertTrue(showing<WalletRoute>())
        }
    }

    @Test
    fun `insights is native, with its period and account`() {
        compose.runOnIdle { state.navigateToTab(TopLevelDestination.Insights) }
        compose.runOnIdle {
            assertEquals(TopLevelDestination.Insights, tab)
            state.openPath("stats?span=custom&start=2026-10-01&end=2026-10-15&account=3")
        }
        compose.runOnIdle {
            assertEquals(TopLevelDestination.Insights, tab)
            val route = state.navController.currentBackStackEntry!!.toRoute<InsightsRoute>()
            assertEquals(InsightsRoute("custom", "2026-10-01", "2026-10-15", 3), route)
        }
    }

    @Test
    fun `records are native, with their filters`() {
        compose.runOnIdle { state.openPath("records?account=3&category=none") }
        compose.runOnIdle {
            assertEquals(TopLevelDestination.Activity, tab)
            val route = state.navController.currentBackStackEntry!!.toRoute<ActivityRoute>()
            assertEquals(3L, route.account)
            assertEquals(com.rudnam.wallet.core.model.RecordFilter.NO_CATEGORY, route.category)
        }
    }

    @Test
    fun `signing out leaves only the sign-in page`() {
        compose.runOnIdle { state.openPath("records") }
        compose.runOnIdle { state.showSignIn() }
        compose.runOnIdle {
            assertTrue(state.onSignIn)
            assertNull(tab)
            assertFalse(state.navController.popBackStack())
        }
    }

    @Test
    fun `a settings page opens by its section, and an unknown section opens Settings`() {
        compose.runOnIdle { state.openPath("settings?section=accounts") }
        compose.runOnIdle {
            assertEquals(SettingsSectionRoute("accounts"), state.navController.currentBackStackEntry!!.toRoute<SettingsSectionRoute>())
            state.openPath("settings?section=nonsense")
        }
        compose.runOnIdle { assertTrue(showing<SettingsRoute>()) }
    }

    @Test
    fun `importing and a tapped card are native`() {
        compose.runOnIdle { state.openPath("settings?section=import") }
        compose.runOnIdle {
            assertTrue(state.navController.currentBackStackEntry!!.destination.hasRoute<ImportRoute>())
            state.openPath("card")
        }
        compose.runOnIdle {
            assertTrue(state.navController.currentBackStackEntry!!.destination.hasRoute<CardRoute>())
            // Another card tapped while its page is open shows there.
            state.openPath("card")
        }
        compose.runOnIdle {
            assertTrue(state.navController.popBackStack())
            assertTrue(state.navController.currentBackStackEntry!!.destination.hasRoute<ImportRoute>())
        }
    }
}
