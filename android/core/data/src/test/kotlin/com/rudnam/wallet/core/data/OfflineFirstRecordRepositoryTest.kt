package com.rudnam.wallet.core.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.rudnam.wallet.core.data.repository.BulkOutcome
import com.rudnam.wallet.core.data.repository.HabitsCache
import com.rudnam.wallet.core.data.repository.OfflineFirstActivityRepository
import com.rudnam.wallet.core.data.repository.OfflineFirstRecordRepository
import com.rudnam.wallet.core.data.repository.OfflineFirstWalletRepository
import com.rudnam.wallet.core.data.repository.PendingChanges
import com.rudnam.wallet.core.data.repository.SaveResult
import com.rudnam.wallet.core.data.repository.StatsCache
import com.rudnam.wallet.core.data.repository.SyncResult
import com.rudnam.wallet.core.data.sync.OutboxScheduler
import com.rudnam.wallet.core.database.WalletCache
import com.rudnam.wallet.core.database.WalletDatabase
import com.rudnam.wallet.core.model.BulkChange
import com.rudnam.wallet.core.model.BulkResult
import com.rudnam.wallet.core.model.Pending
import com.rudnam.wallet.core.model.RecordInput
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.TransactionStatus
import com.rudnam.wallet.core.network.ApiException
import com.rudnam.wallet.core.network.WalletNetworkDataSource
import com.rudnam.wallet.core.network.model.NetworkAccount
import com.rudnam.wallet.core.network.model.NetworkDownloads
import com.rudnam.wallet.core.network.model.NetworkGoalInput
import com.rudnam.wallet.core.network.model.NetworkNotifications
import com.rudnam.wallet.core.network.model.NetworkPlan
import com.rudnam.wallet.core.network.model.NetworkPlanInput
import com.rudnam.wallet.core.network.model.NetworkRecordInput
import com.rudnam.wallet.core.network.model.NetworkSettings
import com.rudnam.wallet.core.network.model.NetworkTag
import com.rudnam.wallet.core.network.model.NetworkTransaction
import com.rudnam.wallet.core.network.model.NetworkWallet
import com.rudnam.wallet.core.network.model.NetworkWorth
import com.rudnam.wallet.core.testing.TestUserPreferences
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Records added with and without a connection, sent later, refused, changed and deleted on the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineFirstRecordRepositoryTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), WalletDatabase::class.java)
        .allowMainThreadQueries().build()

    @After
    fun close() = db.close()

    private class FakeNetwork : WalletNetworkDataSource by unusedNetwork() {
        var offline = false
        var refuse: String? = null
        val created = mutableListOf<NetworkRecordInput>()
        val updated = mutableListOf<Pair<Long, NetworkRecordInput>>()
        val deleted = mutableListOf<Long>()
        val bulks = mutableListOf<com.rudnam.wallet.core.network.model.NetworkBulkChange>()
        var records = emptyList<NetworkTransaction>()
        private var nextId = 100L

        private fun check() {
            if (offline) throw IOException("offline")
            refuse?.let { throw ApiException(400, it) }
        }

        override suspend fun worth(zone: String): NetworkWorth = error("unused")
        override suspend fun plan(zone: String): NetworkPlan = error("unused")
        override suspend fun setPlan(input: NetworkPlanInput) = error("unused")
        override suspend fun createGoal(input: NetworkGoalInput) = error("unused")
        override suspend fun updateGoal(id: Long, input: NetworkGoalInput) = error("unused")
        override suspend fun deleteGoal(id: Long) = error("unused")
        override suspend fun addToGoal(id: Long, amount: Long) = error("unused")
        override suspend fun deleteDeposit(goalId: Long, id: Long) = error("unused")

        override suspend fun wallet() = NetworkWallet(NetworkSettings("JPY"), listOf(NetworkAccount(1, "Cash", "cash", balance = 10_000), NetworkAccount(2, "Bank", "bank", balance = 50_000)), emptyList())
        override suspend fun transactions(from: Instant, to: Instant) = check().let { records }
        override suspend fun budgets() = emptyList<com.rudnam.wallet.core.network.model.NetworkBudget>()
        override suspend fun notifications() = NetworkNotifications()
        override suspend fun templates() = com.rudnam.wallet.core.network.model.NetworkTemplates()
        override suspend fun teach(input: com.rudnam.wallet.core.network.model.NetworkTeach) = Unit
        override suspend fun deleteTemplate(id: Long) = Unit
        override suspend fun recurring(zone: String) = error("not used")
        override suspend fun createRecurring(input: com.rudnam.wallet.core.network.model.NetworkRecurringInput) = Unit
        override suspend fun updateRecurring(id: Long, input: com.rudnam.wallet.core.network.model.NetworkRecurringInput) = Unit
        override suspend fun deleteRecurring(id: Long) = Unit
        override suspend fun dismissRecurring(key: String) = Unit
        override suspend fun upcoming(zone: String) = error("not used")
        override suspend fun createOneOff(input: com.rudnam.wallet.core.network.model.NetworkOneOffInput) = Unit
        override suspend fun updateOneOff(id: Long, input: com.rudnam.wallet.core.network.model.NetworkOneOffInput) = Unit
        override suspend fun deleteOneOff(id: Long) = Unit
        override suspend fun downloads(since: Int?) = NetworkDownloads()
        override suspend fun confirmedSince(from: Instant) = emptyList<NetworkTransaction>()
        override suspend fun search(
            from: Instant?, to: Instant?, accountId: Long?, categoryId: String?, query: String?, tag: String?, status: String?,
            withSubcategories: Boolean,
        ) = emptyList<NetworkTransaction>()
        override suspend fun bulk(change: com.rudnam.wallet.core.network.model.NetworkBulkChange): com.rudnam.wallet.core.network.model.NetworkBulkResult {
            check()
            bulks += change
            return com.rudnam.wallet.core.network.model.NetworkBulkResult(change.ids.size, 0)
        }
        override suspend fun investments(accountId: Long, zone: String): com.rudnam.wallet.core.network.model.NetworkInvestments = error("not used")
        override suspend fun searchFunds(query: String) = emptyList<com.rudnam.wallet.core.network.model.NetworkMarketFund>()
        override suspend fun createFund(accountId: Long, input: com.rudnam.wallet.core.network.model.NetworkFundInput): com.rudnam.wallet.core.network.model.NetworkFund = error("not used")
        override suspend fun updateFund(id: Long, input: com.rudnam.wallet.core.network.model.NetworkFundInput) = Unit
        override suspend fun setFundValue(id: Long, value: Long) = Unit
        override suspend fun deleteFund(id: Long) = Unit
        override suspend fun reconcile(accountId: Long, balance: Long) = com.rudnam.wallet.core.network.model.NetworkReconcileResult()
        override suspend fun setAccountOrder(ids: List<Long>) = Unit
        override suspend fun tags() = listOf(NetworkTag("trip", 3))
        override suspend fun widgetSummary(from: Instant, to: Instant) = com.rudnam.wallet.core.network.model.NetworkWidgetSummary()
        override suspend fun sendNotifications(notifications: List<com.rudnam.wallet.core.network.model.NetworkIncomingNotification>): com.rudnam.wallet.core.network.model.NetworkNotifications {
            sentNotifications += notifications
            return com.rudnam.wallet.core.network.model.NetworkNotifications()
        }
        val sentNotifications = mutableListOf<com.rudnam.wallet.core.network.model.NetworkIncomingNotification>()
        override suspend fun authOptions() = com.rudnam.wallet.core.network.model.NetworkAuthOptions()
        override suspend fun login(email: String, password: String) = com.rudnam.wallet.core.network.model.NetworkMe(email, token = "t")
        override suspend fun signup(email: String, password: String) = com.rudnam.wallet.core.network.model.NetworkMe(email, token = "t")
        override suspend fun forgotPassword(email: String) = Unit
        override suspend fun appToken(code: String, verifier: String) = com.rudnam.wallet.core.network.model.NetworkMe("g@example.com", token = "t")
        override suspend fun resendConfirmation() = Unit
        override suspend fun previewImport(source: String, csv: String, tzOffset: Int) = com.rudnam.wallet.core.network.model.NetworkImportPreview()
        override suspend fun import(source: String, body: com.rudnam.wallet.core.network.model.NetworkFileImport, tzOffset: Int) = com.rudnam.wallet.core.network.model.NetworkImportResult()
        override suspend fun previewImport(source: String, body: com.rudnam.wallet.core.network.model.NetworkFileImport, tzOffset: Int) = com.rudnam.wallet.core.network.model.NetworkImportPreview()
        override suspend fun imports() = com.rudnam.wallet.core.network.model.NetworkImportBatches()
        override suspend fun undoImport(id: Long) = com.rudnam.wallet.core.network.model.NetworkUndoneImport()
        override suspend fun previewICCard(body: com.rudnam.wallet.core.network.model.NetworkICCardImport) = com.rudnam.wallet.core.network.model.NetworkImportPreview()
        override suspend fun importICCard(body: com.rudnam.wallet.core.network.model.NetworkICCardImport) = com.rudnam.wallet.core.network.model.NetworkImportResult()
        override suspend fun rules() = com.rudnam.wallet.core.network.model.NetworkRules()
        override suspend fun setPayeeRule(payee: String, categoryId: Long) = Unit
        override suspend fun deletePayeeRule(payee: String) = Unit
        override suspend fun setCardRule(source: String, accountId: Long) = Unit
        override suspend fun deleteCardRule(source: String) = Unit
        override suspend fun mcpTokens() = emptyList<com.rudnam.wallet.core.network.model.NetworkMcpToken>()
        override suspend fun createMcpToken(name: String) = error("not used")
        override suspend fun deleteMcpToken(id: Long) = Unit
        override suspend fun me() = com.rudnam.wallet.core.network.model.NetworkMe("francis@example.com")
        override suspend fun logout() = Unit
        override suspend fun deleteMe(confirm: com.rudnam.wallet.core.network.model.NetworkDeleteMe) = Unit
        override suspend fun updateSettings(input: com.rudnam.wallet.core.network.model.NetworkSettingsInput) = Unit
        override suspend fun createAccount(input: com.rudnam.wallet.core.network.model.NetworkAccountInput) = Unit
        override suspend fun updateAccount(id: Long, input: com.rudnam.wallet.core.network.model.NetworkAccountInput) = Unit
        override suspend fun deleteAccount(id: Long) = Unit
        override suspend fun missingCategories() = emptyList<com.rudnam.wallet.core.network.model.NetworkCategory>()
        override suspend fun regroupOffer() = emptyList<com.rudnam.wallet.core.network.model.NetworkCategory>()
        override suspend fun regroup(input: com.rudnam.wallet.core.network.model.NetworkRegroupInput) = Unit
        override suspend fun refreshOffer() = emptyList<com.rudnam.wallet.core.network.model.NetworkCategory>()
        override suspend fun refresh(input: com.rudnam.wallet.core.network.model.NetworkRegroupInput) = Unit
        override suspend fun createCategory(input: com.rudnam.wallet.core.network.model.NetworkCategoryInput) = Unit
        override suspend fun updateCategory(id: Long, input: com.rudnam.wallet.core.network.model.NetworkCategoryInput) = Unit
        override suspend fun deleteCategory(id: Long) = Unit
        override suspend fun createBudget(input: com.rudnam.wallet.core.network.model.NetworkBudgetInput) = error("not used")
        override suspend fun updateBudget(id: Long, input: com.rudnam.wallet.core.network.model.NetworkBudgetInput) = error("not used")
        override suspend fun deleteBudget(id: Long) = Unit
        override suspend fun stats(from: Instant, to: Instant, zone: String, accountId: Long?) = com.rudnam.wallet.core.network.model.NetworkStats()
        override suspend fun deleteRecord(id: Long) {
            check()
            deleted += id
        }
        override suspend fun restoreRecords(ids: List<Long>) = check()
        override suspend fun setAside() = com.rudnam.wallet.core.network.model.NetworkSetAsideList()

        override suspend fun createRecord(input: NetworkRecordInput): NetworkTransaction {
            check()
            created += input
            return input.saved(nextId++)
        }

        override suspend fun updateRecord(id: Long, input: NetworkRecordInput): NetworkTransaction {
            check()
            updated += id to input
            return input.saved(id)
        }

        private fun NetworkRecordInput.saved(id: Long) = NetworkTransaction(
            id, kind, amount, accountId, toAccountId, categoryId, occurredAt, payee, note, status, "manual", "", null, occurredAt, tags,
        )
    }

    private val at = Instant.parse("2026-11-14T00:30:00Z")

    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

    private var changes: PendingChanges? = null

    // One for the test, as Hilt gives one to the app.
    private fun changes(io: kotlinx.coroutines.CoroutineDispatcher) = changes ?: PendingChanges(
        db.changeDao(), db.transactionDao(), json, Clock.fixed(at, ZoneOffset.UTC), object : OutboxScheduler { override fun schedule() {} }, io,
    ).also { changes = it }
    private fun expense(amount: Long, payee: String) =
        RecordInput(TransactionKind.Expense, amount, 1, null, null, at, payee, "", TransactionStatus.Confirmed, emptyList())

    @Test
    fun `offline, a record waits on the phone, counts in the balance, and is sent once`() = runTest {
        val network = FakeNetwork()
        val io = StandardTestDispatcher(testScheduler)
        var scheduled = 0
        val records = OfflineFirstRecordRepository(
            network, db.transactionDao(), db.outboxDao(), TestUserPreferences().repository,
            object : OutboxScheduler { override fun schedule() { scheduled++ } }, Clock.fixed(at, ZoneOffset.UTC), HabitsCache(), changes(io), db.walletDao(), db.answerDao(), Json, io,
        )
        val wallet = OfflineFirstWalletRepository(network, db.walletDao(), db.transactionDao(), db.budgetDao(), db.outboxDao(), WalletCache(db), StatsCache(), HabitsCache(), changes(io), io)
        val month = Instant.parse("2026-11-01T00:00:00Z") to Instant.parse("2026-12-01T00:00:00Z")
        wallet.refresh(month.first, month.second)

        // Online: saved at once.
        assertTrue(records.add(expense(500, "Bakery")) is SaveResult.Saved)

        // Offline: kept, shown as waiting, and counted in Cash's balance.
        network.offline = true
        assertEquals(SaveResult.Queued, records.add(expense(1_200, "Ramen")))
        assertEquals(1, scheduled)
        val waiting = wallet.transactions(month.first, month.second).first().single { it.pending != null }
        assertEquals(Pending.Waiting, waiting.pending)
        assertTrue(waiting.id < 0)
        assertEquals(10_000L - 1_200, wallet.wallet.first()!!.account(1)!!.balance)

        // Changed on the phone before it went: what's sent is the change.
        assertEquals(SaveResult.Queued, records.update(waiting.id, expense(1_300, "Ramen Taro")))
        assertEquals(SyncResult.Offline, records.sendPending())

        network.offline = false
        assertEquals(SyncResult.Done, records.sendPending())
        assertEquals(listOf(500L, 1_300L), network.created.map { it.amount })
        // The same client_id each time it's tried, so the server adds it once.
        assertTrue(network.created[1].clientId != null)
        val list = wallet.transactions(month.first, month.second).first()
        assertTrue(list.none { it.pending != null })
        assertTrue(list.any { it.payee == "Ramen Taro" })
    }

    @Test
    fun `a buy made offline keeps its fund, and so does changing its amount`() = runTest {
        val network = FakeNetwork().apply { offline = true }
        val io = StandardTestDispatcher(testScheduler)
        val records = OfflineFirstRecordRepository(
            network, db.transactionDao(), db.outboxDao(), TestUserPreferences().repository,
            object : OutboxScheduler { override fun schedule() {} }, Clock.fixed(at, ZoneOffset.UTC), HabitsCache(), changes(io), db.walletDao(), db.answerDao(), Json, io,
        )
        val buy = RecordInput(TransactionKind.Transfer, 10_000, 1, 2, null, at, "", "", TransactionStatus.Confirmed, emptyList(), fundId = 61, units = 2_251)
        records.add(buy)
        val waiting = db.outboxDao().all().single()
        records.update(-waiting.localId, buy.copy(amount = 12_000, units = 2_700))
        assertEquals(61L to 2_700L, records.get(-waiting.localId)!!.let { it.fundId to it.units })

        network.offline = false
        records.sendPending()
        val sent = network.created.single()
        assertEquals(12_000L, sent.amount)
        assertEquals("61" to 2_700L, sent.fundId.toString() to sent.units)
    }

    @Test
    fun `a refused record waits for the user, who can delete it`() = runTest {
        val network = FakeNetwork().apply { offline = true }
        val io = StandardTestDispatcher(testScheduler)
        val records = OfflineFirstRecordRepository(
            network, db.transactionDao(), db.outboxDao(), TestUserPreferences().repository,
            object : OutboxScheduler { override fun schedule() {} }, Clock.fixed(at, ZoneOffset.UTC), HabitsCache(), changes(io), db.walletDao(), db.answerDao(), Json, io,
        )
        records.add(expense(800, "Shop"))
        network.offline = false
        network.refuse = "account not found"
        assertEquals(SyncResult.Done, records.sendPending())
        val refused = db.outboxDao().all().single()
        assertEquals("account not found", refused.error)
        assertEquals(Pending.Refused("account not found"), records.get(-refused.localId)!!.pending)

        assertEquals(SaveResult.Done, records.delete(-refused.localId))
        assertTrue(db.outboxDao().all().isEmpty())
        assertEquals(listOf("trip"), records.refreshHabits().tags)
    }

    private fun server(id: Long, amount: Long, status: String = "confirmed") = NetworkTransaction(
        id, "expense", amount, 1, null, null, at.toString(), "Shop $id", "", status, "manual", "", null, at.toString(), emptyList(),
    )

    @Test
    fun `offline, changes and deletes wait on the phone, show at once, and go in order`() = runTest {
        val network = FakeNetwork().apply { records = listOf(server(7, 1_000), server(8, 300, status = "review")) }
        val io = StandardTestDispatcher(testScheduler)
        val records = OfflineFirstRecordRepository(
            network, db.transactionDao(), db.outboxDao(), TestUserPreferences().repository,
            object : OutboxScheduler { override fun schedule() {} }, Clock.fixed(at, ZoneOffset.UTC), HabitsCache(), changes(io), db.walletDao(), db.answerDao(), Json, io,
        )
        val wallet = OfflineFirstWalletRepository(network, db.walletDao(), db.transactionDao(), db.budgetDao(), db.outboxDao(), WalletCache(db), StatsCache(), HabitsCache(), changes(io), io)
        val activity = OfflineFirstActivityRepository(network, db.transactionDao(), db.walletDao(), changes(io), io)
        val month = Instant.parse("2026-11-01T00:00:00Z") to Instant.parse("2026-12-01T00:00:00Z")
        wallet.refresh(month.first, month.second)
        suspend fun shown(id: Long) = wallet.transactions(month.first, month.second).first().singleOrNull { it.id == id }

        // Offline: changed on the phone at once, counted in the balance, and changed again before it went.
        network.offline = true
        assertEquals(SaveResult.Queued, records.update(7, expense(1_500, "Shop 7")))
        assertEquals(SaveResult.Queued, records.update(7, expense(1_600, "Shop 7")))
        assertEquals(1_600L, shown(7)!!.amount)
        assertEquals(Pending.Waiting, shown(7)!!.pending)
        assertEquals(10_000L - 600, wallet.wallet.first()!!.account(1)!!.balance)
        assertEquals(1, db.changeDao().all().size)

        // Deleted, then brought back with Undo: nothing to send.
        assertEquals(SaveResult.Done, records.delete(8))
        assertEquals(null, shown(8))
        assertTrue(activity.toReview.first().isEmpty())
        assertEquals(SaveResult.Done, records.restore(8))
        assertEquals(listOf(8L), activity.toReview.first().map { it.id })

        // Many at once: a tag.
        assertEquals(BulkOutcome.Done(BulkResult(1, 0)), activity.bulk(BulkChange.AddTag(listOf(7), "trip")))
        assertEquals(listOf("trip"), shown(7)!!.tags)

        // Back online, a refresh from the server (which hasn't had them yet) doesn't undo them.
        network.offline = false
        wallet.refresh(month.first, month.second)
        assertEquals(1_600L, shown(7)!!.amount)
        assertEquals(10_000L - 600, wallet.wallet.first()!!.account(1)!!.balance)

        assertEquals(SyncResult.Done, records.sendPending())
        assertEquals(listOf(7L to 1_600L), network.updated.map { it.first to it.second.amount })
        assertEquals(listOf("tag"), network.bulks.map { it.action })
        assertTrue(network.deleted.isEmpty())
        assertTrue(db.changeDao().all().isEmpty())
        assertEquals(1_600L, shown(7)!!.amount)
        assertEquals(listOf("trip"), shown(7)!!.tags)
        assertEquals(null, shown(7)!!.pending)

        // A change the server refuses waits for the user.
        network.offline = true
        assertEquals(SaveResult.Queued, records.update(7, expense(1_700, "Shop 7")))
        network.offline = false
        network.refuse = "no such category"
        assertEquals(SyncResult.Done, records.sendPending())
        assertEquals(Pending.Refused("no such category"), records.get(7)!!.pending)
        // Deleting it then goes, once there's nothing to refuse.
        network.refuse = null
        assertEquals(SaveResult.Done, records.delete(7))
        assertEquals(SyncResult.Done, records.sendPending())
        assertEquals(listOf(7L), network.deleted)
        assertEquals(null, shown(7))
    }
}
