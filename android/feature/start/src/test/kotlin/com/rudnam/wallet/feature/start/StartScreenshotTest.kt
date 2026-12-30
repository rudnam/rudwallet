package com.rudnam.wallet.feature.start

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.PhoneApp
import java.time.YearMonth
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private object NoStartActions : StartActions {
    override fun choose(kind: GoalKind?) = Unit
    override fun setName(name: String) = Unit
    override fun type(typed: String) = Unit
    override fun next() = Unit
    override fun back() = Unit
    override fun has(place: Place, amount: Long?) = Unit
    override fun setMonthly(amount: Long) = Unit
    override fun setSaved(amount: Long?) = Unit
    override fun setCurrency(code: String) = Unit
    override fun finish(name: String, places: Map<Place, String>) = Unit
    override fun skip() = Unit
}

/** The first screens, into build/outputs/roborazzi (CI's native-screenshots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class StartScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { WalletTheme(darkTheme = dark, content = content) }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/start-$name.png")
    }

    private val state = StartUiState(
        currency = "JPY", kind = GoalKind.Car, typed = "1,200,000", saved = 180_000,
        has = mapOf(Place.Bank to 412_000, Place.PayPay to 8_640, Place.Cash to 12_000, Place.Card to -23_400),
    )

    @Composable
    private fun Step(step: StartStep, s: StartUiState = state) = StartScreen(s.copy(step = step), NoStartActions, {}, YearMonth.of(2026, 11))

    @Test
    fun what() = shot("what") { Step(StartStep.What) }

    @Test
    fun whatDark() = shot("what-dark", dark = true) { Step(StartStep.What, state.copy(inside = true)) }

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun whatJapanese() = shot("what-ja") { Step(StartStep.What) }

    @Test
    fun name() = shot("name") { Step(StartStep.Name, state.copy(kind = GoalKind.Other, name = "A piano")) }

    @Test
    fun amount() = shot("amount") { Step(StartStep.Amount) }

    @Test
    fun amountEmpty() = shot("amount-empty") { Step(StartStep.Amount, state.copy(currency = "USD", typed = "", saved = 0)) }

    @Test
    fun have() = shot("have") { Step(StartStep.Have) }

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun haveJapanese() = shot("have-ja") { Step(StartStep.Have) }

    @Test
    fun plan() = shot("plan") { Step(StartStep.Plan) }

    @Test
    fun planDark() = shot("plan-dark", dark = true) { Step(StartStep.Plan, state.copy(monthly = 205_000)) }

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun planJapanese() = shot("plan-ja") { Step(StartStep.Plan, state.copy(kind = GoalKind.Home, typed = "4,000,000")) }

    @Test
    fun planThere() = shot("plan-there") { Step(StartStep.Plan, state.copy(saved = 1_200_000)) }

    // For the store's listing (android/store).
    @Test
    @Config(qualifiers = "w411dp-h731dp-xxhdpi")
    fun store() = shot("store") {
        Step(StartStep.Plan, StartUiState(currency = "USD", kind = GoalKind.Car, typed = "12,000", saved = 180_000, has = mapOf(Place.Bank to 1_001_780)))
    }

    @Test
    @Config(qualifiers = "ja-w411dp-h731dp-xxhdpi")
    fun storeJapanese() = shot("store-ja") { Step(StartStep.Plan) }

    private val apps = PayAppsUiState(
        listOf(
            PhoneApp("jp.ne.paypay.android.app", "PayPay") to true,
            PhoneApp("com.google.android.apps.walletnfcrel", "Google Wallet") to true,
            PhoneApp("jp.mufg.bk.applisp.app", "三菱UFJ銀行") to false,
            PhoneApp("com.amazon.mShop.android.shopping", "Amazon") to false,
        ),
    )

    @Test
    fun apps() = shot("apps") { PayAppsScreen(apps, { null }, { _, _ -> }, {}, {}) }

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun appsJapanese() = shot("apps-ja") { PayAppsScreen(apps, { null }, { _, _ -> }, {}, {}) }
}
