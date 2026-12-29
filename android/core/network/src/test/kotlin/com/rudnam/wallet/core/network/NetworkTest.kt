package com.rudnam.wallet.core.network

import com.rudnam.wallet.core.model.RecordInput
import com.rudnam.wallet.core.network.model.NetworkRecordInput
import com.rudnam.wallet.core.network.model.asNetwork
import org.junit.Assert.assertTrue
import androidx.core.os.LocaleListCompat
import com.rudnam.wallet.core.datastore.SessionStore
import com.rudnam.wallet.core.model.AccountKind
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.TransactionStatus
import com.rudnam.wallet.core.network.model.NetworkTransaction
import com.rudnam.wallet.core.network.model.NetworkWallet
import com.rudnam.wallet.core.network.model.asModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import com.rudnam.wallet.core.network.model.NetworkPlan
import com.rudnam.wallet.core.network.model.NetworkPlanInput
import java.time.Instant
import java.time.YearMonth

class NetworkTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }
    private val server = MockWebServer()

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    @Test
    fun `the wallet and records read as the server writes them, extra fields and all`() {
        val wallet = json.decodeFromString<NetworkWallet>(
            """{"settings":{"currency":"JPY","currency_exponent":0,"auto_confirm":true,"default_account_id":null,"new_field":1},
               "accounts":[{"id":1,"name":"Cash","kind":"cash","initial_balance":0,"balance":26450,"color":"#4f8a4c","archived":false}],
               "categories":[
                 {"id":10,"name":"Food & Drinks","kind":"expense","icon":"food","color":"#d9534f","parent_id":null},
                 {"id":11,"name":"Groceries","kind":"expense","icon":"grocery","color":"#e8833a","parent_id":10}
               ],"review_count":2}""",
        ).asModel()
        assertEquals(AccountKind.Cash, wallet.accounts.single().kind)
        assertNull(wallet.category(10)?.parentId)
        assertEquals(10L, wallet.category(11)?.parentId)
        assertEquals(listOf(11L), wallet.subcategories(10).map { it.id })
        assertEquals(2, wallet.reviewCount)

        val record = json.decodeFromString<NetworkTransaction>(
            """{"id":7,"kind":"expense","amount":480,"account_id":3,"to_account_id":null,"category_id":null,
               "occurred_at":"2026-11-14T08:10:00.123456+09:00","payee":"Doutor","note":"","status":"review",
               "source":"notification","source_label":"","duplicate_of_id":null,"created_at":"2026-11-13T23:10:01Z","tags":["coffee"]}""",
        ).asModel()
        assertEquals(Instant.parse("2026-11-13T23:10:00.123456Z"), record.occurredAt)
        assertEquals(TransactionKind.Expense, record.kind)
        assertEquals(TransactionStatus.Review, record.status)
        assertNull(record.categoryId)
        assertEquals(listOf("coffee"), record.tags)
    }

    @Test
    fun `goals and the years ahead read as the server writes them, and a goal is sent back the same`() {
        val plan = json.decodeFromString<NetworkPlan>(
            """{"settings":{"monthly":null,"usual":60000,"growth":300,"birth_year":1998},
               "goals":[
                 {"id":1,"name":"Trip","icon":"travel","amount":180000,"follows":"set_aside","account_id":null,"monthly":15000,"add_day":25,"next_add":"2026-11-25",
                  "spends":true,"done_at":null,"saved":112000,"ready":"2027-03","worth_then":1200000,"deposits":[{"id":3,"amount":15000,"at":"2026-11-01T00:00:00Z"}]},
                 {"id":2,"name":"House","icon":"home","amount":6000000,"follows":"worth","account_id":null,"monthly":0,"add_day":null,"next_add":null,
                  "spends":false,"done_at":null,"saved":1011600,"ready":null,"worth_then":null,"deposits":[]}],
               "past":[{"day":"2026-11-14","value":1011600}],"ahead":[{"month":"2026-11","value":1011600},{"month":"2026-12","value":1074100}]}""",
        ).asModel()
        assertEquals(60_000L, plan.settings.saving)
        val (trip, house) = plan.goals
        assertEquals(YearMonth.of(2027, 3), trip.ready)
        // 68,000 left at 15,000 a month is five months, this month's still to come.
        assertEquals(YearMonth.of(2027, 3), trip.readyAt(15_000, YearMonth.of(2026, 11)))
        assertNull(trip.readyAt(0, YearMonth.of(2026, 11)))
        assertNull(house.ready)
        assertEquals(28, plan.settings.ageIn(YearMonth.of(2026, 11)))
        assertEquals(
            """{"name":"Trip","icon":"travel","amount":180000,"follows":"set_aside","monthly":15000,"add_day":25,"spends":true,"done":false}""",
            json.encodeToString(trip.input.asNetwork()),
        )
        assertEquals("worth", house.input.asNetwork().follows)
        // The usual, and no age, are left out.
        assertEquals("""{"growth":300}""", json.encodeToString(NetworkPlanInput(null, 300, null)))
    }

    @Test
    fun `a buy keeps its fund through the queue, and leaving a fund says so`() {
        val wallet = json.decodeFromString<NetworkWallet>(
            """{"settings":{"currency":"JPY"},"accounts":[{"id":6,"name":"NISA","kind":"investment","balance":101250}],"categories":[],"review_count":0,
               "funds":[{"id":61,"account_id":6,"name":"S&P500","code":"253266","value":101250,"put_in":90000,"units":23410,"opening_units":0,"opening_cost":0}]}""",
        ).asModel()
        assertEquals(AccountKind.Investment, wallet.accounts.single().kind)
        assertEquals(23_410L, wallet.fundsIn(6).single().units)

        val buy = RecordInput(TransactionKind.Transfer, 10_000, 2, 6, null, Instant.parse("2026-12-28T13:01:52Z"), "", "", TransactionStatus.Confirmed, emptyList(), fundId = 61, units = 2_251)
        // Changes wait on the phone as this JSON, and are sent as it's read back.
        val stored = json.encodeToString(buy.asNetwork())
        val sent = json.encodeToString(json.decodeFromString<NetworkRecordInput>(stored))
        assertEquals(stored, sent)
        assertTrue(sent, sent.contains("\"fund_id\":61") && sent.contains("\"units\":2251"))

        // None is told apart from not said, which the server takes as "as it was".
        val none = json.encodeToString(json.decodeFromString<NetworkRecordInput>(json.encodeToString(buy.copy(fundId = null, units = null).asNetwork())))
        assertTrue(none, none.contains("\"fund_id\":null"))
    }

    private class FakeSession(token: String?) : SessionStore {
        override val token = MutableStateFlow(token)
        override fun currentToken() = token.value
        override fun save(token: String) { this.token.value = token }
        override fun clear() { token.value = null }
        override fun keepGoogleVerifier(verifier: String) = Unit
        override fun takeGoogleVerifier(): String? = null
    }

    private fun client(session: SessionStore) = OkHttpClient.Builder()
        .addInterceptor(AuthInterceptor(session) { LocaleListCompat.forLanguageTags("ja") })
        .build()

    @Test
    fun `requests are signed in as the Android app`() {
        server.enqueue(MockResponse(body = "{}"))
        client(FakeSession("t0k3n")).newCall(Request.Builder().url(server.url("/api/wallet")).build()).execute().close()
        val sent = server.takeRequest()
        assertEquals("Bearer t0k3n", sent.headers["Authorization"])
        assertEquals("android", sent.headers["X-Wallet-Client"])
        assertEquals("ja", sent.headers["Accept-Language"])
    }

    @Test
    fun `a 401 ends the session`() {
        val session = FakeSession("old")
        server.enqueue(MockResponse(code = 401))
        assertThrows(SignedOutException::class.java) {
            client(session).newCall(Request.Builder().url(server.url("/api/wallet")).build()).execute()
        }
        assertNull(session.currentToken())
    }

    @Test
    fun `signing in with a wrong password is a refusal, not a session ending`() {
        val session = FakeSession(null)
        server.enqueue(MockResponse(code = 401, body = """{"error":"email or password is incorrect"}"""))
        client(session).newCall(Request.Builder().url(server.url("/api/login")).build()).execute().use { assertEquals(401, it.code) }
    }
}
