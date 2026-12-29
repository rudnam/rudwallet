package com.rudnam.wallet.notify

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.rudnam.wallet.core.model.PaymentAsk
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.testing.TestWalletRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A payment the app couldn't file asks where it goes, and a tap on a category files it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class CategoryAskTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val wallet = TestWalletRepository().apply { send(SampleWallet.wallet, emptyList(), emptyList()) }
    private val asks = CategoryAsk(context, wallet)
    private val payment = PaymentAsk(7, "Amazon", TransactionKind.Expense, 1_280, 5, listOf(11, 10, 12))

    @Before
    fun setUp() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    private val shown get() = shadowOf(manager).allNotifications
    private val Notification.title get() = extras.getString(Notification.EXTRA_TITLE)

    @Test
    fun `it says what was paid where, with three categories to tap`() = runTest {
        asks.ask(payment)
        val n = shown.single()
        assertEquals("¥1,280 at Amazon", n.title)
        assertEquals("PayPay Card", n.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(listOf("Groceries", "Food & Drinks", "Transport"), n.actions.map { it.title.toString() })
        assertEquals("${context.packageName}://open/review", shadowOf(n.contentIntent).savedIntent.dataString)
    }

    @Test
    fun `a category tapped says where it went, and sends just that one`() = runTest {
        asks.ask(payment)
        val taps = shown.single().actions.map { shadowOf(it.actionIntent).savedIntent }
        assertEquals("each button its own", 3, taps.map { it.dataString }.toSet().size)
        CategoryReceiver().onReceive(context, taps[1])
        assertEquals("¥1,280 under Food & Drinks", shown.single().title)
        assertNull(shown.single().actions)
        val work = WorkManager.getInstance(context).getWorkInfosForUniqueWork("payment-category-7").get()
        assertEquals(1, work.size)
    }

    @Test
    fun `answered in the app, it goes, and other payments' stay`() = runTest {
        asks.ask(payment)
        asks.ask(payment.copy(transactionId = 8, payee = "Lawson"))
        asks.answered(7)
        assertEquals(listOf("¥1,280 at Lawson"), shown.map { it.title })
        asks.allAnswered()
        assertEquals(0, shown.size)
    }

    @Test
    fun `nothing is asked without an amount, or a category that's still there`() = runTest {
        asks.ask(payment.copy(amount = 0))
        asks.ask(payment.copy(categoryIds = listOf(999)))
        assertEquals(0, shown.size)
    }
}
