package com.rudnam.wallet.feature.goals

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.designsystem.component.SheetContent
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Goal
import com.rudnam.wallet.core.model.GoalFollows
import com.rudnam.wallet.core.model.GoalInput
import com.rudnam.wallet.core.model.Plan
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.testing.SampleWallet
import java.time.YearMonth
import java.util.TimeZone
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Goals at phone size, into build/outputs/roborazzi (CI's native-screenshots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class GoalsScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun tokyo() = TimeZone.setDefault(TimeZone.getTimeZone(SampleWallet.zone))

    private val november = YearMonth.of(2026, 11)
    private val navigation = object : GoalsNavigation {
        override fun back() {}
        override fun openGoal(id: Long) {}
    }
    private val actions = object : GoalsActions {
        override fun refresh() {}
        override suspend fun save(id: Long?, input: GoalInput) = ChangeResult.Offline
        override suspend fun delete(goal: Goal) = ChangeResult.Offline
        override suspend fun addMoney(goal: Goal, amount: Long) = ChangeResult.Offline
        override suspend fun setPlan(monthly: Long?, growth: Int, birthYear: Int?) = ChangeResult.Offline
        override fun setMonthly(goal: Goal, amount: Long) {}
        override fun markDone(goal: Goal) {}
        override fun deleteMoney(goal: Goal, deposit: Goal.Deposit) {}
    }

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { WalletTheme(darkTheme = dark) { content() } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun goals(name: String, wallet: Wallet = SampleWallet.wallet, plan: Plan? = SampleWallet.plan, problem: GoalsProblem? = null, dark: Boolean = false) =
        shot(name, dark) { GoalsScreen(GoalsUiState.Ready(wallet, plan, november, problem), actions, navigation) }

    private fun goal(name: String, goal: Goal, wallet: Wallet = SampleWallet.wallet, plan: Plan = SampleWallet.plan, dark: Boolean = false) = shot(name, dark) {
        val with = plan.copy(goals = plan.goals.map { if (it.id == goal.id) goal else it })
        GoalScreen(goal.id, GoalsUiState.Ready(wallet, with, november), actions, navigation, SampleWallet.now)
    }

    private val trip = SampleWallet.plan.goals[0]
    private val home = SampleWallet.plan.goals[2]

    @Test
    fun `Goals, light`() = goals("goals")

    @Test
    fun `Goals, dark`() = goals("goals-dark", dark = true)

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun `Goals, in Japanese`() = goals("goals-ja", SampleWallet.InJapanese.wallet, SampleWallet.InJapanese.plan)

    @Test
    fun `Goals before the first one`() = goals("goals-first", plan = SampleWallet.plan.copy(goals = emptyList()))

    @Test
    fun `Goals that couldn't be asked for`() = goals("goals-offline", plan = null, problem = GoalsProblem.Offline)

    @Test
    fun `a goal set aside for`() = goal("goal", trip)

    @Test
    fun `a goal, dark`() = goal("goal-dark", trip, dark = true)

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun `a goal, in Japanese`() = goal("goal-ja", SampleWallet.InJapanese.plan.goals[0], SampleWallet.InJapanese.wallet, SampleWallet.InJapanese.plan)

    @Test
    fun `a goal that follows net worth`() = goal("goal-worth", home)

    @Test
    fun `a goal reached`() = goal("goal-reached", trip.copy(saved = trip.amount, ready = null))

    private fun sheet(name: String, title: String, goal: Goal? = null) = shot(name) {
        Surface(Modifier.fillMaxSize(), color = WalletTheme.colors.surface, contentColor = WalletTheme.colors.text) {
            SheetContent(title, Modifier.padding(top = 24.dp)) { GoalForm(goal, SampleWallet.wallet, actions, {}, {}, {}) }
        }
    }

    private fun plan(name: String, dark: Boolean = false, wallet: Wallet = SampleWallet.wallet, plan: Plan = SampleWallet.plan, title: String = "Saving each month") = shot(name, dark) {
        Surface(Modifier.fillMaxSize(), color = WalletTheme.colors.surface, contentColor = WalletTheme.colors.text) {
            SheetContent(title, Modifier.padding(top = 24.dp)) { PlanForm(plan, wallet.settings, november, actions, {}) }
        }
    }

    @Test
    fun `the plan`() = plan("goals-plan")

    @Test
    fun `the plan, dark`() = plan("goals-plan-dark", dark = true)

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun `the plan, in Japanese`() = plan("goals-plan-ja", wallet = SampleWallet.InJapanese.wallet, plan = SampleWallet.InJapanese.plan, title = "毎月の貯金額")

    @Test
    fun `another amount than the usual can go back to it`() {
        plan("goals-plan")
        compose.onNodeWithContentDescription("Saved each month (JPY)").performTextReplacement("75000")
        compose.onNodeWithText("Use your usual, ¥60,000").performClick()
        compose.onNodeWithText("Your usual").assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h1000dp-xxhdpi")
    fun `a new goal`() = sheet("goal-new", "New goal")

    @Test
    @Config(qualifiers = "w411dp-h1000dp-xxhdpi")
    fun `changing a goal that follows an account`() = sheet("goal-edit", "Edit goal", home.copy(follows = GoalFollows.Account, accountId = 2, monthly = 30_000))

    @Test
    @Config(qualifiers = "w411dp-h1000dp-xxhdpi")
    fun `a new goal without its name and amount says which`() {
        sheet("goal-new", "New goal")
        compose.onNodeWithText("Add goal").performClick()
        compose.onNodeWithText("Enter a name.").assertExists()
        compose.onNodeWithText("Enter the amount as a number.").assertExists()
    }
}
