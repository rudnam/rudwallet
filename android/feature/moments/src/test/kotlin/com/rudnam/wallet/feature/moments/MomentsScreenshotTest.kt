package com.rudnam.wallet.feature.moments

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.MonthEnd
import com.rudnam.wallet.core.model.Payday
import com.rudnam.wallet.core.model.Plan
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.testing.SampleWallet
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

internal val payday = Payday(
    14, "Acme KK", 280_000, LocalDate.of(2026, 11, 10), LocalDate.of(2026, 12, 10), shared = false, ask = true, follow = true,
    billCount = 6, billTotal = 121_400, goals = listOf(Payday.Share(1, 15_000, 0, 68_000), Payday.Share(2, 8_000, 0, 90_000)), left = 135_600, moved = 0,
)

internal val monthEnd = MonthEnd(
    YearMonth.of(2026, 10), 312_000, 197_800, 60_000, 54_200,
    listOf(MonthEnd.Changed(10, 21_300, 38_900), MonthEnd.Changed(12, 14_600, 8_200), MonthEnd.Changed(13, 4_100, 6_900)), goalId = 1,
)

/** Payday and the end of a month, into build/outputs/roborazzi (CI's native-screenshots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class MomentsScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val now = YearMonth.of(2026, 11)

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { WalletTheme(darkTheme = dark, content = content) }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/moments-$name.png")
    }

    private fun sharing(wallet: Wallet = SampleWallet.wallet, plan: Plan = SampleWallet.plan, change: (Long) -> Long = { it }) =
        PaydayUiState.Ready(wallet, payday, payday.goals.map { s -> PaydayUiState.Part(plan.goals.first { it.id == s.goalId }, change(s.amount), s.needs) }, plan.settings)

    private fun ended(wallet: Wallet = SampleWallet.wallet, plan: Plan = SampleWallet.plan) = MonthEndUiState.Ready(wallet, monthEnd, plan.goals.first(), plan.settings, now)

    @Test
    fun payday() = shot("payday") { PaydayScreen(sharing(), { _, _ -> }, {}, {}, {}, now) }

    @Test
    fun paydayDark() = shot("payday-dark", dark = true) { PaydayScreen(sharing { it * 12 }, { _, _ -> }, {}, {}, {}, now) }

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun paydayJapanese() = shot("payday-ja") { PaydayScreen(sharing(SampleWallet.InJapanese.wallet, SampleWallet.InJapanese.plan), { _, _ -> }, {}, {}, {}, now) }

    @Test
    fun month() = shot("month") { MonthEndScreen(ended(), {}, {}) }

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun monthJapanese() = shot("month-ja") { MonthEndScreen(ended(SampleWallet.InJapanese.wallet, SampleWallet.InJapanese.plan), {}, {}) }

    @Test
    fun goal() = shot("goal") { MonthEndScreen(ended(), {}, {}, startAsking = true) }

    @Test
    fun goalDark() = shot("goal-dark", dark = true) { MonthEndScreen(ended(), {}, {}, startAsking = true) }

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun goalJapanese() = shot("goal-ja") { MonthEndScreen(ended(SampleWallet.InJapanese.wallet, SampleWallet.InJapanese.plan), {}, {}, startAsking = true) }

    @Test
    fun `next asks about the goal, and leaving it closes the month`() {
        var put: Long? = null
        compose.setContent { WalletTheme { MonthEndScreen(ended(), { put = it }, {}) } }
        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("Put ¥54,200 toward Trip to Okinawa?").assertIsDisplayed()
        compose.onNodeWithText("Leave it").performClick()
        assertEquals(0L, put)
    }
}
