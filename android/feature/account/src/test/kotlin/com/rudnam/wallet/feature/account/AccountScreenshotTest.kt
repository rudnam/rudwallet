package com.rudnam.wallet.feature.account

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Fund
import com.rudnam.wallet.core.model.FundInput
import com.rudnam.wallet.core.model.MarketFund
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.ui.FundSaved
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.YearMonth
import java.util.TimeZone

/** The account page at phone size, into build/outputs/roborazzi (CI's native-screenshots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class AccountScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun tokyo() = TimeZone.setDefault(TimeZone.getTimeZone(SampleWallet.zone))

    private val navigation = object : AccountNavigation {
        override fun back() {}
        override fun editAccounts() {}
        override fun openRecord(record: Transaction) {}
    }
    private val nothing = object : AccountActions {
        override fun count() {}
        override fun type(text: String) {}
        override fun save() {}
        override fun cancel() {}
        override suspend fun searchFunds(query: String) = emptyList<MarketFund>()
        override suspend fun addFund(input: FundInput) = FundSaved.Done
        override suspend fun updateFund(fund: Fund, input: FundInput, value: Long?) = FundSaved.Done
        override suspend fun deleteFund(fund: Fund) = FundSaved.Done
    }

    private fun cashAccount() = AccountUiState.Ready(
        wallet = SampleWallet.wallet,
        account = SampleWallet.wallet.account(1)!!,
        month = YearMonth.of(2026, 11),
        out = 3_760,
        into = 0,
        records = SampleWallet.records.filter { it.accountId == 1L },
    )

    private fun investmentAccount() = AccountUiState.Ready(
        wallet = SampleWallet.Investing.wallet,
        account = SampleWallet.Investing.wallet.account(SampleWallet.Investing.ACCOUNT)!!,
        month = YearMonth.of(2026, 11),
        out = 0,
        into = 0,
        records = SampleWallet.Investing.records,
        investments = SampleWallet.Investing.investments,
    )

    private fun shot(name: String, counting: AccountViewModel.CountState? = null, dark: Boolean = false, state: AccountUiState = cashAccount()) {
        compose.setContent { WalletTheme(darkTheme = dark) { AccountScreen(state, counting, navigation, nothing, now = SampleWallet.now) } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/account-$name.png")
    }

    @Test
    fun cash() = shot("cash")

    @Test
    fun dark() = shot("cash-dark", dark = true)

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun japanese() = shot("cash-ja")

    @Test
    fun investment() = shot("investment", state = investmentAccount())

    @Test
    fun investmentDark() = shot("investment-dark", dark = true, state = investmentAccount())

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun investmentInJapanese() = shot("investment-ja", state = investmentAccount())
}
