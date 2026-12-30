package com.rudnam.wallet.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.feature.insights.navigation.InsightsRoute
import com.rudnam.wallet.feature.signin.navigation.SignInRoute
import com.rudnam.wallet.feature.start.navigation.PayAppsRoute
import com.rudnam.wallet.feature.start.navigation.StartRoute
import com.rudnam.wallet.feature.wallet.navigation.WalletRoute
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The page shown as the session starts and ends, and as links (the widgets) open the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FollowSessionTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var state: RudWalletAppState
    private val links = Channel<String>(Channel.BUFFERED)
    private var gate by mutableStateOf<Gate?>(Gate.SignIn)

    private fun open() = compose.setContent {
        state = rememberRudWalletAppState()
        FollowSession(gate, remember { links.receiveAsFlow() }, state)
        NavHost(state.navController, startDestination = WalletRoute) {
            composable<WalletRoute> {}
            composable<SignInRoute> {}
            composable<StartRoute> {}
            composable<PayAppsRoute> {}
            composable<InsightsRoute> {}
        }
    }

    private inline fun <reified T : Any> showing() = state.navController.currentBackStackEntry!!.destination.hasRoute<T>()

    @Test
    fun `opened from a widget while signed out, the sign-in page stays, and Wallet follows signing in`() {
        links.trySend("home")
        open()
        compose.runOnIdle {
            assertTrue(state.onSignIn)
            gate = Gate.Open
        }
        compose.runOnIdle { assertTrue(showing<WalletRoute>()) }
    }

    @Test
    fun `a widget's page opens once signed in, over Wallet`() {
        open()
        links.trySend("budgets")
        compose.runOnIdle {
            assertTrue(state.onSignIn)
            gate = Gate.Open
        }
        compose.runOnIdle {
            assertTrue(showing<InsightsRoute>())
            assertTrue(state.navController.popBackStack())
            assertTrue(showing<WalletRoute>())
            assertFalse(state.navController.popBackStack())
        }
    }

    @Test
    fun `signed in, a widget's page opens at once`() {
        gate = Gate.Open
        links.trySend("budgets")
        open()
        compose.runOnIdle { assertTrue(showing<InsightsRoute>()) }
    }

    @Test
    fun `someone new sees the first screens, and a link waits till they're past everything asked`() {
        gate = Gate.Start
        links.trySend("budgets")
        open()
        compose.runOnIdle {
            assertTrue(showing<StartRoute>())
            state.navController.navigate(SignInRoute(signUp = true))
        }
        compose.runOnIdle { gate = null } // signed up: what they answered is being sent
        compose.runOnIdle {
            assertTrue(state.onSignIn)
            gate = Gate.PayApps
        }
        compose.runOnIdle {
            assertTrue(showing<PayAppsRoute>())
            gate = Gate.Open
        }
        compose.runOnIdle { assertTrue(showing<InsightsRoute>()) }
    }
}
