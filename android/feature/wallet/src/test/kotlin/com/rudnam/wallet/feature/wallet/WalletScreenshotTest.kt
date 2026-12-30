package com.rudnam.wallet.feature.wallet

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.AppUpdate
import com.rudnam.wallet.core.model.MonthEnd
import com.rudnam.wallet.core.model.Payday
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.Worth
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.ui.LocalToggleHideAmounts
import java.time.YearMonth
import java.util.TimeZone
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Wallet drawn on the JVM at phone size, light and dark, in English and
 * Japanese, into build/outputs/roborazzi. CI keeps them as the
 * native-screenshots artifact, to look at without a phone.
 *
 *   ./gradlew testDebugUnitTest -Proborazzi.test.record=true
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class WalletScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun tokyo() = TimeZone.setDefault(TimeZone.getTimeZone(SampleWallet.zone))

    private val navigation = object : WalletNavigation {
        override fun openPage(path: String) {}
        override fun openRecord(record: Transaction) {}
        override fun addRecord() {}
        override fun openPayday() {}
        override fun openMonthEnd() {}
    }

    private fun ready(update: AppUpdate? = null, empty: Boolean = false, accessLost: Boolean = false, world: Boolean = false, japanese: Boolean = false, short: Boolean = false, payday: Payday? = null, monthEnd: MonthEnd? = null) = WalletUiState.Ready(
        wallet = sample(world, japanese),
        accounts = sample(world, japanese).activeAccounts,
        month = monthSoFar(if (empty) emptyList() else SampleWallet.records, if (empty) emptyList() else SampleWallet.budgets, YearMonth.of(2026, 11), if (empty) null else SampleWallet.sixMonths),
        latest = if (empty) emptyList() else (if (world) SampleWallet.World.records else SampleWallet.records).filter { it.confirmed }.take(6),
        update = update,
        refreshing = false,
        notificationAccessLost = accessLost,
        // This month's card bill in a few days, and a subscription.
        worth = if (empty) Worth(emptyList(), emptyList()) else if (world) SampleWallet.World.worth else SampleWallet.worth,
        plan = when {
            empty -> SampleWallet.plan.copy(goals = emptyList())
            world -> SampleWallet.World.plan
            japanese -> SampleWallet.InJapanese.plan
            else -> SampleWallet.plan
        },
        upcoming = if (empty) null else (if (world) SampleWallet.World.upcoming else SampleWallet.upcoming).let { if (short) it.copy(soon = it.soon.copy(short = true, shortAccountId = 2)) else it },
        payday = payday,
        monthEnd = monthEnd,
    )

    private fun sample(world: Boolean, japanese: Boolean) = when {
        world -> SampleWallet.World.wallet
        japanese -> SampleWallet.InJapanese.wallet
        else -> SampleWallet.wallet
    }

    private fun shot(name: String, state: WalletUiState, dark: Boolean = false) {
        compose.setContent {
            WalletTheme(darkTheme = dark) {
                CompositionLocalProvider(LocalToggleHideAmounts provides {}) {
                    WalletScreen(state, navigation, onRefresh = {}, onUpdateLater = {})
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/wallet-$name.png")
    }


    // The store listing's screenshots (android/store): 9:16, the English one in
    // dollars (SampleWallet.World), the Japanese one in yen.
    @Test
    @Config(qualifiers = "w411dp-h731dp-xxhdpi")
    fun store() = shot("store", ready(world = true))

    @Test
    @Config(qualifiers = "ja-w411dp-h731dp-xxhdpi")
    fun storeJapanese() = shot("store-ja", ready(japanese = true))

    @Test
    fun light() = shot("light", ready())

    @Test
    fun dark() = shot("dark", ready(), dark = true)

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun japanese() = shot("ja", ready(japanese = true))

    /** The whole page, every card and record, on a very tall phone. */
    @Test
    @Config(qualifiers = "w411dp-h2400dp-xxhdpi")
    fun whole() = shot("whole", ready())

    /** An account that won't cover what's coming. */
    @Test
    fun runningShort() = shot("short", ready(short = true))

    @Test
    @Config(qualifiers = "w411dp-h1400dp-xxhdpi")
    fun newUser() = shot(
        "new",
        ready(update = AppUpdate(42, "2.1.42", ""), empty = true),
    )

    /** Notification access went off after payments had been read from notifications. */
    @Test
    fun notificationsOff() = shot("notifications-off", ready(accessLost = true))

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun notificationsOffJapanese() = shot("notifications-off-ja", ready(accessLost = true))

    @Test
    fun notificationsOffDark() = shot("notifications-off-dark", ready(accessLost = true), dark = true)

    /** Pay came in: it asks to be shared out. */
    @Test
    fun payday() = shot("payday", ready(payday = SampleWallet.payday))

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun paydayJapanese() = shot("payday-ja", ready(payday = SampleWallet.payday, japanese = true))

    /** Shared out: what's left of it, until the next. */
    @Test
    fun following() = shot("following", ready(payday = SampleWallet.payday.copy(shared = true, ask = false, follow = true)))

    /** A month that's over, to look back at. */
    @Test
    fun monthEnd() = shot("month-end", ready(monthEnd = SampleWallet.monthEnd), dark = true)

    @Test
    fun unavailable() = shot("unavailable", WalletUiState.Unavailable)
}
