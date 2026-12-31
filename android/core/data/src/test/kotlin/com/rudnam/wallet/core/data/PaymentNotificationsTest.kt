package com.rudnam.wallet.core.data

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.rudnam.wallet.core.data.notify.PaymentAsker
import com.rudnam.wallet.core.data.notify.PaymentNotificationOutbox
import com.rudnam.wallet.core.data.notify.paidAt
import com.rudnam.wallet.core.datastore.SessionStore
import com.rudnam.wallet.core.model.PaymentAsk
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.network.WalletNetworkDataSource
import com.rudnam.wallet.core.network.model.NetworkAsk
import com.rudnam.wallet.core.network.model.NetworkIncomingNotification
import com.rudnam.wallet.core.network.model.NetworkNotification
import com.rudnam.wallet.core.network.model.NetworkNotifications
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaymentNotificationsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val now = Instant.parse("2026-11-14T00:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)

    private val asked = mutableListOf<PaymentAsk>()
    private val asker = object : PaymentAsker {
        override suspend fun ask(payment: PaymentAsk) { asked += payment }
    }

    private class Session(token: String?) : SessionStore {
        override val token = MutableStateFlow(token)
        override fun currentToken() = token.value
        override fun save(token: String) { this.token.value = token }
        override fun clear() { token.value = null }
        override fun keepGoogleVerifier(verifier: String) = Unit
        override fun takeGoogleVerifier(): String? = null
    }

    /** A server that takes notifications (or is out of reach), and nothing else. */
    private class Server : WalletNetworkDataSource by unusedNetwork() {
        val got = mutableListOf<List<NetworkIncomingNotification>>()
        var offline = false
        var ask: NetworkAsk? = null
        override suspend fun sendNotifications(notifications: List<NetworkIncomingNotification>): NetworkNotifications {
            if (offline) throw IOException("offline")
            got += notifications
            return NetworkNotifications(notifications.mapIndexed { i, n -> NetworkNotification(i + 1L, ask = ask.takeIf { "?" in n.text }) })
        }
    }

    @Test
    fun `Osaifu-Keitai's go by when each was posted, others by the time they carry`() {
        assertEquals(20L, paidAt("com.felicanetworks.mfm.main", 10, 20))
        assertEquals(10L, paidAt("jp.ne.paypay.android.app", 10, 20))
        assertEquals(20L, paidAt("jp.ne.paypay.android.app", 0, 20))
    }

    @Test
    fun `kept until sent, an update replaces one waiting, and old ones go`() = runTest {
        val server = Server()
        val outbox = PaymentNotificationOutbox(context, server, Session("t"), clock, asker)
        val day = 24 * 60 * 60 * 1000L
        outbox.add("jp.ne.paypay.android.app", now.toEpochMilli() - 8 * day, "PayPay", "old")
        assertEquals(listOf("old"), outbox.waiting.map { it.text })
        // Adding drops what's over a week old; an update of one waiting replaces it.
        outbox.add("jp.ne.paypay.android.app", now.toEpochMilli(), "PayPay", "¥480")
        outbox.add("jp.ne.paypay.android.app", now.toEpochMilli(), "PayPay", "ドトール ¥480")
        outbox.add("com.google.android.apps.walletnfcrel", now.toEpochMilli() + 1, "Visa", "¥1,280")
        assertEquals(listOf("ドトール ¥480", "¥1,280"), outbox.waiting.map { it.text })

        server.offline = true
        assertEquals(PaymentNotificationOutbox.Sent.Offline, outbox.send())
        assertEquals(2, outbox.waiting.size)
        server.offline = false
        assertEquals(PaymentNotificationOutbox.Sent.Done, outbox.send())
        assertEquals(0, outbox.waiting.size)
        assertEquals(2, server.got.single().size)
    }

    @Test
    fun `asks where a payment goes while it's fresh`() = runTest {
        val server = Server().apply { ask = NetworkAsk(7, "Amazon", "expense", 1280, 5, listOf(10, 11, 13)) }
        val outbox = PaymentNotificationOutbox(context, server, Session("t"), clock, asker)
        val hour = 60 * 60 * 1000L
        outbox.add("jp.ne.paypay.android.app", now.toEpochMilli() - 5 * hour, "PayPay", "offline all morning?")
        outbox.add("jp.ne.paypay.android.app", now.toEpochMilli() - hour, "PayPay", "filed by itself")
        outbox.send()
        assertEquals(emptyList<PaymentAsk>(), asked)
        outbox.add("jp.ne.paypay.android.app", now.toEpochMilli(), "PayPay", "Amazon ¥1,280?")
        outbox.send()
        assertEquals(PaymentAsk(7, "Amazon", TransactionKind.Expense, 1280, 5, listOf(10, 11, 13)), asked.single())
    }

    @Test
    fun `signed out, they wait`() = runTest {
        val outbox = PaymentNotificationOutbox(context, Server(), Session(null), clock, asker)
        outbox.add("jp.ne.paypay.android.app", now.toEpochMilli(), "PayPay", "¥480")
        assertEquals(PaymentNotificationOutbox.Sent.SignedOut, outbox.send())
        assertEquals(1, outbox.waiting.size)
    }

    @Test
    fun `what the Java listener left is read as it was`() {
        context.getSharedPreferences("payment-notifications", Context.MODE_PRIVATE).edit {
            putString("queue", """[{"package":"jp.ne.paypay.android.app","when":1763078400000,"title":"PayPay","text":"¥480"}]""")
        }
        val outbox = PaymentNotificationOutbox(context, Server(), Session("t"), clock, asker)
        assertEquals(NetworkIncomingNotification("jp.ne.paypay.android.app", 1763078400000, "PayPay", "¥480"), outbox.waiting.single())
    }
}
