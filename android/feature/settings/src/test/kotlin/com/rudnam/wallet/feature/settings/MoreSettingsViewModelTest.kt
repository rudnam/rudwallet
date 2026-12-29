package com.rudnam.wallet.feature.settings

import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.data.repository.Fetched
import com.rudnam.wallet.core.testing.MainDispatcherRule
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.testing.TestPaymentApps
import com.rudnam.wallet.core.testing.TestSettingsRepository
import com.rudnam.wallet.core.testing.TestUserRepository
import com.rudnam.wallet.core.testing.TestWalletRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MoreSettingsViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val wallet = TestWalletRepository().apply { send(SampleWallet.wallet, SampleWallet.budgets, SampleWallet.records) }
    private val settings = TestSettingsRepository()

    @Test
    fun `shops and cards are changed, forgotten and added, and say so`() = runTest {
        val vm = RulesViewModel(wallet, settings)
        val rules = (vm.rules.first { it is Loadable.Ready } as Loadable.Ready).value
        assertEquals(listOf("Doutor", "Ramen Taro"), rules.payees.map { it.payee })

        vm.setShop("doutor", "Doutor", 10)
        vm.forgetShop("ramen taro", "Ramen Taro")
        vm.addShop("  ローソン ", 11)
        vm.addShop("   ", 11) // nothing to add
        vm.setCard("PayPay Card", 3)
        assertEquals(listOf("doutor" to 10L, "ramen taro" to null, "ローソン" to 11L), settings.shops)
        assertEquals(listOf("PayPay Card" to 3L), settings.cards)
        assertEquals(PageMessage.Said(R.string.feature_settings_shop_added, "ローソン"), vm.messages.value[2])

        settings.result = ChangeResult.Refused("not found")
        vm.forgetCard("Old card")
        assertEquals(PageMessage.Refused("not found"), vm.messages.value.last())
    }

    @Test
    fun `offline, the shops seen stay`() = runTest {
        val vm = RulesViewModel(wallet, settings)
        vm.rules.first { it is Loadable.Ready }
        settings.rules = Fetched.Offline
        vm.reload()
        assertTrue(vm.rules.value is Loadable.Ready)
    }

    @Test
    fun `payment notifications' settings keep each other`() = runTest {
        val vm = NotificationsViewModel(wallet, settings, TestPaymentApps())
        vm.wallet.first { it != null }
        vm.setAutoConfirm(false)
        vm.setDefaultAccount(3)
        // The default account (1) stays when auto-confirm changes, and auto-confirm (on) when the account does.
        assertEquals(listOf(false to 1L, true to 3L), settings.notificationSettings)
        assertNull(vm.autoConfirm.value)
    }

    @Test
    fun `apps picked for payment notifications leave the list to pick from, and come back when removed`() = runTest {
        val apps = TestPaymentApps()
        val vm = NotificationsViewModel(wallet, settings, apps)
        backgroundScope.launch { vm.installed.collect {} }
        assertNull(vm.installed.value) // listed only when asked
        vm.findApps()
        val all = vm.installed.first { it != null }!!
        vm.pickApp(all.first { it.label == "GCash" })
        assertEquals(listOf("GCash"), vm.picked.value.map { it.label })
        assertEquals(listOf("Messages", "Maya"), vm.installed.first { it!!.size == 2 }!!.map { it.label })
        // Switched off, it stays in the list.
        vm.setAppOn("com.globe.gcash.android", false)
        assertEquals(setOf("com.globe.gcash.android"), vm.off.value)
        assertEquals(listOf("GCash"), vm.picked.value.map { it.label })
        vm.setAppOn("com.globe.gcash.android", true)
        assertEquals(emptySet<String>(), vm.off.value)
        vm.unpickApp("com.globe.gcash.android")
        assertEquals(emptyList<String>(), vm.picked.value.map { it.label })
        assertEquals(3, vm.installed.first { it!!.size == 3 }!!.size)
    }

    @Test
    fun `teaching an app from a notification sends what was tapped, and removing the app forgets it`() = runTest {
        val vm = NotificationsViewModel(wallet, settings, TestPaymentApps())
        // An emoji before the amount: the phone counts it as two characters, the server as one.
        val n = com.rudnam.wallet.core.model.PaymentNotification(
            7, "GCash", "GCash 💸", "You have paid PHP 250.00 to JOLLIBEE", SampleWallet.at(14, 10, 22),
            com.rudnam.wallet.core.model.NotificationStatus.Ignored, "", teachable = true, packageName = "com.globe.gcash.android",
        )
        vm.startTeaching(n)
        settings.result = ChangeResult.Refused("That isn't an amount.")
        vm.teach(23..28, null, false)
        assertEquals(PageMessage.Refused("That isn't an amount."), vm.teaching.first { it?.busy == false }!!.problem)

        settings.result = ChangeResult.Saved
        vm.teach(23..28, 33..40, false)
        vm.teaching.first { it == null }
        assertEquals(Triple(7L, 22..27, 32..39), settings.taught.last())
        assertEquals(PageMessage.Said(R.string.feature_settings_learned, "GCash"), vm.messages.value.last())
        assertEquals(listOf("com.globe.gcash.android"), vm.layouts.first { it.isNotEmpty() }.map { it.packageName })

        vm.unpickApp("com.globe.gcash.android")
        vm.layouts.first { it.isEmpty() }
    }

    @Test
    fun `on a phone with no apps added, the apps taught before come back`() = runTest {
        val apps = TestPaymentApps()
        settings.layouts += com.rudnam.wallet.core.model.NotificationLayout(1, "com.globe.gcash.android", "GCash", false, true)
        val vm = NotificationsViewModel(wallet, settings, apps)
        assertEquals(listOf("GCash"), vm.picked.first { it.isNotEmpty() }.map { it.label })
    }

    @Test
    fun `a notification is cut into pieces to tap, a word, a number, a mark`() {
        val full = "GCash\n利用金額：1,280円 利用先：ローソン. Paid PHP 250.00 to JOLLIBEE"
        assertEquals(
            listOf("GCash", "利用金額", "：", "1,280", "円", "利用先", "：", "ローソン", ".", "Paid", "PHP", "250.00", "to", "JOLLIBEE"),
            pieces(full).map { it.text },
        )
        assertEquals(listOf(0, 1), pieces(full).map { it.line }.distinct())
        // Tapping next to a selection grows it; tapping an end shrinks it; elsewhere starts again.
        assertEquals(3..3, tapped(null, 3))
        assertEquals(3..4, tapped(3..3, 4))
        assertEquals(4..4, tapped(3..4, 3))
        assertNull(tapped(4..4, 4))
        assertEquals(9..9, tapped(3..4, 9))
    }

    @Test
    fun `a new connection shows its token once, and disconnecting asks first`() = runTest {
        val vm = ClaudeViewModel(TestUserRepository(), settings)
        vm.state.first { it.tokens is Loadable.Ready }
        vm.create("  ")
        val made = vm.state.value.fresh!!
        assertEquals("AI assistant", made.name)
        assertEquals("wallet_secret", made.token)
        assertEquals(listOf(null), (vm.state.value.tokens as Loadable.Ready).value.map { it.token })

        vm.askDisconnect(made)
        assertEquals(made, vm.state.value.disconnecting)
        vm.disconnect()
        assertEquals(listOf(made.id), settings.deletedTokens)
        assertNull(vm.state.value.fresh)
        assertNull(vm.state.value.disconnecting)
    }
}
