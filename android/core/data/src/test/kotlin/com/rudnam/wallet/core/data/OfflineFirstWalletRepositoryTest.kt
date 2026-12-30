package com.rudnam.wallet.core.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.data.repository.Fetched
import com.rudnam.wallet.core.data.repository.HabitsCache
import com.rudnam.wallet.core.data.repository.OfflineFirstWalletRepository
import com.rudnam.wallet.core.data.repository.ServerGoalRepository
import com.rudnam.wallet.core.data.repository.ServerInsightsRepository
import com.rudnam.wallet.core.data.repository.ServerInvestmentRepository
import com.rudnam.wallet.core.data.repository.ServerRecurringRepository
import com.rudnam.wallet.core.data.repository.ServerSettingsRepository
import com.rudnam.wallet.core.data.repository.StatsCache
import com.rudnam.wallet.core.data.repository.StatsQuery
import com.rudnam.wallet.core.data.repository.StatsResult
import com.rudnam.wallet.core.data.repository.SyncResult
import com.rudnam.wallet.core.database.WalletCache
import com.rudnam.wallet.core.database.WalletDatabase
import com.rudnam.wallet.core.model.AccountInput
import com.rudnam.wallet.core.model.AccountKind
import com.rudnam.wallet.core.model.BudgetInput
import com.rudnam.wallet.core.model.CategoryInput
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.FundInput
import com.rudnam.wallet.core.model.GoalFollows
import com.rudnam.wallet.core.model.GoalInput
import com.rudnam.wallet.core.network.ApiException
import com.rudnam.wallet.core.network.SignedOutException
import com.rudnam.wallet.core.network.WalletNetworkDataSource
import com.rudnam.wallet.core.network.model.NetworkAccount
import com.rudnam.wallet.core.network.model.NetworkApk
import com.rudnam.wallet.core.network.model.NetworkBudget
import com.rudnam.wallet.core.network.model.NetworkDownloads
import com.rudnam.wallet.core.network.model.NetworkGoal
import com.rudnam.wallet.core.network.model.NetworkGoalInput
import com.rudnam.wallet.core.network.model.NetworkNotifications
import com.rudnam.wallet.core.network.model.NetworkPlan
import com.rudnam.wallet.core.network.model.NetworkPlanInput
import com.rudnam.wallet.core.network.model.NetworkPlanSettings
import com.rudnam.wallet.core.network.model.NetworkSettings
import com.rudnam.wallet.core.network.model.NetworkTransaction
import com.rudnam.wallet.core.network.model.NetworkWallet
import com.rudnam.wallet.core.network.model.NetworkWorth
import com.rudnam.wallet.core.network.model.NetworkWorthPoint
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineFirstWalletRepositoryTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), WalletDatabase::class.java)
        .allowMainThreadQueries().build()

    @After
    fun close() = db.close()

    private class FakeNetwork : WalletNetworkDataSource by unusedNetwork() {
        var failure: Exception? = null
        val funds = mutableListOf(com.rudnam.wallet.core.network.model.NetworkFund(61, 6, "S&P500", "253266", 101_250, 90_000, 23_410))
        var records = listOf(
            NetworkTransaction(1, "expense", 480, 1, occurredAt = "2026-11-14T08:10:00+09:00", payee = "Doutor"),
            NetworkTransaction(2, "income", 280000, 1, occurredAt = "2026-11-10T09:00:00+09:00", payee = "Acme KK"),
        )

        private fun check() = failure?.let { throw it }

        private var goals = listOf<NetworkGoal>()

        override suspend fun worth(zone: String): NetworkWorth {
            check()
            return NetworkWorth(listOf(NetworkWorthPoint("2026-11-14", 25_970)), listOf(NetworkWorthPoint("2026-11-14", 25_970)))
        }

        override suspend fun plan(zone: String): NetworkPlan {
            check()
            return NetworkPlan(NetworkPlanSettings(usual = 60_000), goals)
        }
        override suspend fun setPlan(input: NetworkPlanInput) = error("unused")
        override suspend fun createGoal(input: NetworkGoalInput) {
            check()
            goals = goals + NetworkGoal(goals.size + 1L, input.name, input.icon, input.amount, input.follows, input.accountId, input.monthly, input.addDay)
        }
        override suspend fun updateGoal(id: Long, input: NetworkGoalInput) = error("unused")
        override suspend fun deleteGoal(id: Long) {
            check()
            if (goals.none { it.id == id }) throw ApiException(404, "no such goal")
            goals = goals.filter { it.id != id }
        }
        override suspend fun addToGoal(id: Long, amount: Long) = error("unused")
        override suspend fun deleteDeposit(goalId: Long, id: Long) = error("unused")

        override suspend fun wallet(): NetworkWallet {
            check()
            return NetworkWallet(NetworkSettings(currency), accounts.toList(), categories.toList(), reviewCount = 1, funds = funds.toList())
        }

        override suspend fun transactions(from: Instant, to: Instant): List<NetworkTransaction> {
            check()
            return records
        }

        override suspend fun budgets(): List<NetworkBudget> {
            check()
            return budgetList.toList()
        }

        override suspend fun notifications() = NetworkNotifications()
        override suspend fun templates() = com.rudnam.wallet.core.network.model.NetworkTemplates()
        override suspend fun teach(input: com.rudnam.wallet.core.network.model.NetworkTeach) = Unit
        override suspend fun deleteTemplate(id: Long) = Unit
        var recurring = com.rudnam.wallet.core.network.model.NetworkRecurringOverview(month = com.rudnam.wallet.core.network.model.NetworkRecurringMonth("2026-11-01", paid = 1200))

        override suspend fun recurring(zone: String) = failure?.let { throw it } ?: recurring
        override suspend fun createRecurring(input: com.rudnam.wallet.core.network.model.NetworkRecurringInput) = Unit
        override suspend fun updateRecurring(id: Long, input: com.rudnam.wallet.core.network.model.NetworkRecurringInput) = Unit
        override suspend fun deleteRecurring(id: Long) = Unit
        override suspend fun dismissRecurring(key: String) = Unit
        var upcoming = com.rudnam.wallet.core.network.model.NetworkUpcoming()
        override suspend fun upcoming(zone: String) = failure?.let { throw it } ?: upcoming
        override suspend fun createOneOff(input: com.rudnam.wallet.core.network.model.NetworkOneOffInput) = Unit
        override suspend fun updateOneOff(id: Long, input: com.rudnam.wallet.core.network.model.NetworkOneOffInput) = Unit
        override suspend fun deleteOneOff(id: Long) = Unit

        override suspend fun downloads(since: Int?) = NetworkDownloads(NetworkApk("/download/wallet.apk", 5))

        override suspend fun confirmedSince(from: Instant) = records
        override suspend fun createRecord(input: com.rudnam.wallet.core.network.model.NetworkRecordInput) = error("not used")
        override suspend fun updateRecord(id: Long, input: com.rudnam.wallet.core.network.model.NetworkRecordInput) = error("not used")
        override suspend fun deleteRecord(id: Long) = Unit
        override suspend fun restoreRecords(ids: List<Long>) = Unit
        override suspend fun setAside() = com.rudnam.wallet.core.network.model.NetworkSetAsideList()
        override suspend fun search(
            from: Instant?, to: Instant?, accountId: Long?, categoryId: String?, query: String?, tag: String?, status: String?,
            withSubcategories: Boolean,
        ) = emptyList<NetworkTransaction>()
        override suspend fun bulk(change: com.rudnam.wallet.core.network.model.NetworkBulkChange) =
            com.rudnam.wallet.core.network.model.NetworkBulkResult(change.ids.size, 0)
        override suspend fun investments(accountId: Long, zone: String): com.rudnam.wallet.core.network.model.NetworkInvestments {
            check()
            return com.rudnam.wallet.core.network.model.NetworkInvestments(101_250, 90_000, 11_250, funds.toList(), listOf(com.rudnam.wallet.core.network.model.NetworkValuePoint("2026-11-14", 101_250, 90_000)))
        }
        override suspend fun searchFunds(query: String) = emptyList<com.rudnam.wallet.core.network.model.NetworkMarketFund>()
        override suspend fun createFund(accountId: Long, input: com.rudnam.wallet.core.network.model.NetworkFundInput): com.rudnam.wallet.core.network.model.NetworkFund {
            check()
            return com.rudnam.wallet.core.network.model.NetworkFund(62, accountId, input.name, input.code, input.value ?: input.openingCost, input.openingCost).also { funds += it }
        }
        override suspend fun updateFund(id: Long, input: com.rudnam.wallet.core.network.model.NetworkFundInput) = Unit
        override suspend fun setFundValue(id: Long, value: Long) = Unit
        override suspend fun deleteFund(id: Long) = check().let { funds.removeAll { it.id == id }; Unit }
        override suspend fun reconcile(accountId: Long, balance: Long) = com.rudnam.wallet.core.network.model.NetworkReconcileResult()
        override suspend fun setAccountOrder(ids: List<Long>) = Unit
        override suspend fun tags() = emptyList<com.rudnam.wallet.core.network.model.NetworkTag>()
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
        val payees = mutableListOf(com.rudnam.wallet.core.network.model.NetworkPayeeRule("doutor", "Doutor", 10, 3))
        val cards = mutableListOf(com.rudnam.wallet.core.network.model.NetworkCardRule("PayPay Card", 1, 2))
        val tokens = mutableListOf<com.rudnam.wallet.core.network.model.NetworkMcpToken>()
        override suspend fun rules(): com.rudnam.wallet.core.network.model.NetworkRules {
            check()
            return com.rudnam.wallet.core.network.model.NetworkRules(payees.toList(), cards.toList())
        }
        override suspend fun setPayeeRule(payee: String, categoryId: Long) {
            check()
            val key = payee.lowercase()
            payees.removeAll { it.key == key }
            payees += com.rudnam.wallet.core.network.model.NetworkPayeeRule(key, payee, categoryId, 0)
        }
        override suspend fun deletePayeeRule(payee: String) {
            check()
            payees.removeAll { it.key == payee }
        }
        override suspend fun setCardRule(source: String, accountId: Long) {
            check()
            cards.replaceAll { if (it.source == source) it.copy(accountId = accountId) else it }
        }
        override suspend fun deleteCardRule(source: String) {
            check()
            cards.removeAll { it.source == source }
        }
        override suspend fun mcpTokens() = tokens.map { it.copy(token = null) }
        override suspend fun createMcpToken(name: String) =
            com.rudnam.wallet.core.network.model.NetworkMcpToken(tokens.size + 1L, name, "2026-11-14T09:30:00+09:00", token = "wallet_secret").also { tokens += it }
        override suspend fun deleteMcpToken(id: Long) {
            tokens.removeAll { it.id == id }
        }
        var currency = "JPY"
        val accounts = mutableListOf(NetworkAccount(1, "Cash", "cash", balance = 26450))
        val categories = mutableListOf(com.rudnam.wallet.core.network.model.NetworkCategory(10, "Food", "expense", "food", "#d9534f"))
        var loggedOut = false
        override suspend fun me(): com.rudnam.wallet.core.network.model.NetworkMe {
            check()
            return com.rudnam.wallet.core.network.model.NetworkMe("francis@example.com")
        }
        override suspend fun logout() {
            check()
            loggedOut = true
        }
        override suspend fun deleteMe(confirm: com.rudnam.wallet.core.network.model.NetworkDeleteMe) {
            check()
            if (confirm.password != "secret") throw com.rudnam.wallet.core.network.ApiException(403, "the password is incorrect")
        }
        override suspend fun updateSettings(input: com.rudnam.wallet.core.network.model.NetworkSettingsInput) {
            check()
            currency = input.currency
        }
        override suspend fun createAccount(input: com.rudnam.wallet.core.network.model.NetworkAccountInput) {
            check()
            accounts += NetworkAccount(accounts.maxOf { it.id } + 1, input.name, input.kind, input.initialBalance, input.initialBalance, input.color, input.archived)
        }
        override suspend fun updateAccount(id: Long, input: com.rudnam.wallet.core.network.model.NetworkAccountInput) {
            check()
            accounts.replaceAll { if (it.id == id) it.copy(name = input.name, archived = input.archived) else it }
        }
        override suspend fun deleteAccount(id: Long) {
            check()
            accounts.removeAll { it.id == id }
            records = records.filter { it.accountId != id }
        }
        override suspend fun missingCategories() = listOf(com.rudnam.wallet.core.network.model.NetworkCategory(0, "Pets", "expense", "pet", "#8a6d3b"))
        override suspend fun regroupOffer() = emptyList<com.rudnam.wallet.core.network.model.NetworkCategory>()
        override suspend fun regroup(input: com.rudnam.wallet.core.network.model.NetworkRegroupInput) = Unit
        override suspend fun refreshOffer() = emptyList<com.rudnam.wallet.core.network.model.NetworkCategory>()
        override suspend fun refresh(input: com.rudnam.wallet.core.network.model.NetworkRegroupInput) = Unit
        override suspend fun createCategory(input: com.rudnam.wallet.core.network.model.NetworkCategoryInput) {
            check()
            categories += com.rudnam.wallet.core.network.model.NetworkCategory(categories.maxOf { it.id } + 1, input.name, input.kind, input.icon, input.color)
        }
        override suspend fun updateCategory(id: Long, input: com.rudnam.wallet.core.network.model.NetworkCategoryInput) {
            check()
            categories.replaceAll { if (it.id == id) it.copy(name = input.name) else it }
        }
        override suspend fun deleteCategory(id: Long) {
            check()
            categories.removeAll { it.id == id }
        }
        var budgetList = mutableListOf(NetworkBudget(1, "Everything", null, 60000))
        var asked = 0
        override suspend fun createBudget(input: com.rudnam.wallet.core.network.model.NetworkBudgetInput): NetworkBudget {
            check()
            if (input.amount <= 0) throw com.rudnam.wallet.core.network.ApiException(400, "enter a monthly limit above zero")
            return NetworkBudget(budgetList.maxOf { it.id } + 1, input.name, input.categoryId, input.amount).also { budgetList += it }
        }
        override suspend fun updateBudget(id: Long, input: com.rudnam.wallet.core.network.model.NetworkBudgetInput): NetworkBudget {
            check()
            return NetworkBudget(id, input.name, input.categoryId, input.amount)
        }
        override suspend fun deleteBudget(id: Long) {
            check()
            if (budgetList.none { it.id == id }) throw com.rudnam.wallet.core.network.ApiException(404, "not found")
            budgetList.removeAll { it.id == id }
        }
        override suspend fun stats(from: Instant, to: Instant, zone: String, accountId: Long?): com.rudnam.wallet.core.network.model.NetworkStats {
            check()
            asked++
            return com.rudnam.wallet.core.network.model.NetworkStats(
                spent = 480,
                income = 280000,
                categories = listOf(com.rudnam.wallet.core.network.model.NetworkCategoryTotal(10, "expense", 480, 1)),
                days = listOf(com.rudnam.wallet.core.network.model.NetworkDayTotal("2026-11-14", 480, 0)),
            )
        }
    }

    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }
    private val clock = java.time.Clock.fixed(Instant.parse("2026-11-20T00:00:00Z"), ZoneId.of("Asia/Tokyo"))

    private fun changes(io: kotlinx.coroutines.CoroutineDispatcher) = com.rudnam.wallet.core.data.repository.PendingChanges(
        db.changeDao(), db.transactionDao(), json, clock, object : com.rudnam.wallet.core.data.sync.OutboxScheduler { override fun schedule() {} }, io,
    )

    private val from = Instant.parse("2026-10-31T15:00:00Z")
    private val to = Instant.parse("2026-11-30T15:00:00Z")

    @Test
    fun `a refresh fills the phone, offline keeps it, and signing out empties it`() = runTest {
        val network = FakeNetwork()
        val repository = OfflineFirstWalletRepository(network, db.walletDao(), db.transactionDao(), db.budgetDao(), db.outboxDao(), WalletCache(db), StatsCache(), HabitsCache(), changes(StandardTestDispatcher(testScheduler)), StandardTestDispatcher(testScheduler))
        assertNull(repository.wallet.first())

        assertEquals(SyncResult.Done, repository.refresh(from, to))
        assertEquals(26450L, repository.wallet.first()!!.totalBalance)
        assertEquals(listOf(1L, 2L), repository.transactions(from, to).first().map { it.id })
        assertEquals(1, repository.budgets.first().size)

        network.failure = IOException("offline")
        assertEquals(SyncResult.Offline, repository.refresh(from, to))
        assertEquals(2, repository.transactions(from, to).first().size)

        // Deleted elsewhere meanwhile: gone from the phone too.
        network.failure = null
        network.records = network.records.take(1)
        repository.refresh(from, to)
        assertEquals(listOf(1L), repository.transactions(from, to).first().map { it.id })

        network.failure = SignedOutException()
        assertEquals(SyncResult.SignedOut, repository.refresh(from, to))
        repository.forget()
        assertNull(repository.wallet.first())
    }

    @Test
    fun `an investment account is shown offline as the server last said, and a fund added is in the wallet at once`() = runTest {
        val network = FakeNetwork()
        val io = StandardTestDispatcher(testScheduler)
        val wallet = OfflineFirstWalletRepository(network, db.walletDao(), db.transactionDao(), db.budgetDao(), db.outboxDao(), WalletCache(db), StatsCache(), HabitsCache(), changes(io), io)
        val investments = ServerInvestmentRepository(network, db.answerDao(), db.walletDao(), db.transactionDao(), json, clock, io)
        assertNull(investments.investments(6).first())

        val done = investments.refresh(6, ZoneId.of("Asia/Tokyo")) as Fetched.Done
        assertEquals(11_250L, done.value.gain)
        network.failure = IOException("offline")
        assertEquals(Fetched.Offline, investments.refresh(6, ZoneId.of("Asia/Tokyo")))
        assertEquals(done.value, investments.investments(6).first())
        assertEquals(ChangeResult.Offline, investments.delete(61))

        network.failure = null
        wallet.refresh(from, to)
        assertEquals(listOf(61L), wallet.wallet.first()!!.fundsIn(6).map { it.id })
        val added = investments.create(6, FundInput("Company shares", "", 0, 30_000)) as Fetched.Done
        assertEquals(30_000L, wallet.wallet.first()!!.fund(added.value.id)!!.value)
        assertEquals(ChangeResult.Saved, investments.delete(added.value.id))
        assertNull(wallet.wallet.first()!!.fund(added.value.id))
    }

    @Test
    fun `stats are kept on the phone until sign-out, and budgets saved here show at once`() = runTest {
        val network = FakeNetwork()
        val io = StandardTestDispatcher(testScheduler)
        val stats = StatsCache()
        val wallet = OfflineFirstWalletRepository(network, db.walletDao(), db.transactionDao(), db.budgetDao(), db.outboxDao(), WalletCache(db), stats, HabitsCache(), changes(io), io)
        val insights = ServerInsightsRepository(network, db.budgetDao(), stats, db.answerDao(), json, clock, io)
        val query = StatsQuery(from, to, ZoneId.of("Asia/Tokyo"))

        assertNull(insights.seen(query))
        val done = insights.stats(query) as StatsResult.Done
        assertEquals(480L, done.stats.spent)
        assertEquals(LocalDate.of(2026, 11, 14), done.stats.days.single().day)
        assertEquals(done.stats, insights.seen(query))
        // Another account is another question.
        assertNull(insights.seen(query.copy(accountId = 1)))

        network.failure = IOException("offline")
        assertEquals(StatsResult.Offline, insights.stats(query))
        assertEquals(done.stats, insights.seen(query))
        // The app started again, offline: the last answer is still there.
        assertEquals(done.stats, ServerInsightsRepository(network, db.budgetDao(), StatsCache(), db.answerDao(), json, clock, io).seen(query))
        network.failure = null

        wallet.refresh(from, to)
        assertEquals(ChangeResult.Saved, insights.createBudget(BudgetInput("Eating out", 10, 8000)))
        assertEquals(listOf("Everything", "Eating out"), wallet.budgets.first().map { it.name })
        assertEquals(ChangeResult.Refused("enter a monthly limit above zero"), insights.createBudget(BudgetInput("Nothing", null, 0)))
        assertEquals(ChangeResult.Saved, insights.updateBudget(1, BudgetInput("All of it", null, 70000)))
        assertEquals(70000L, wallet.budgets.first().first { it.id == 1L }.amount)
        assertEquals(ChangeResult.Saved, insights.deleteBudget(2))
        // Deleted on the website meanwhile: gone, as the user wanted.
        assertEquals(ChangeResult.Saved, insights.deleteBudget(2))
        assertEquals(listOf(1L), wallet.budgets.first().map { it.id })

        wallet.forget()
        assertNull(insights.seen(query))
    }

    @Test
    fun `goals and net worth stay on the phone, and one deleted already is deleted`() = runTest {
        val network = FakeNetwork()
        val io = StandardTestDispatcher(testScheduler)
        val goals = ServerGoalRepository(network, db.answerDao(), json, clock, io)
        assertNull(goals.plan.first())
        val input = GoalInput("Trip", "travel", 180_000, GoalFollows.SetAside, accountId = 3, monthly = 15_000, addDay = 25, spends = true)
        assertEquals(ChangeResult.Saved, goals.create(input))
        goals.refreshPlan(clock.zone)
        goals.refreshWorth(clock.zone)
        network.failure = IOException("offline")
        assertEquals(Fetched.Offline, goals.refreshPlan(clock.zone))
        // Another start, still offline.
        val again = ServerGoalRepository(network, db.answerDao(), json, clock, io)
        val trip = again.plan.first()!!.goals.single()
        assertEquals("Trip", trip.name)
        assertNull(trip.accountId) // money put aside follows no account
        assertEquals(25_970L, again.worth.first()!!.days.last().value)
        network.failure = null
        assertEquals(ChangeResult.Saved, again.delete(trip.id))
        assertEquals(ChangeResult.Saved, again.delete(trip.id))
    }

    @Test
    fun `recurring payments are kept on the phone until sign-out`() = runTest {
        val network = FakeNetwork()
        val io = StandardTestDispatcher(testScheduler)
        val wallet = OfflineFirstWalletRepository(network, db.walletDao(), db.transactionDao(), db.budgetDao(), db.outboxDao(), WalletCache(db), StatsCache(), HabitsCache(), changes(io), io)
        val recurring = ServerRecurringRepository(network, db.answerDao(), json, clock, io)
        assertNull(recurring.overview.first())

        val done = recurring.refresh(ZoneId.of("Asia/Tokyo")) as Fetched.Done
        assertEquals(done.value, recurring.overview.first())

        // The app started again, offline: the last answer shows, and asking again says offline.
        network.failure = IOException("offline")
        val again = ServerRecurringRepository(network, db.answerDao(), json, clock, io)
        assertEquals(done.value, again.overview.first())
        assertTrue(again.refresh(ZoneId.of("Asia/Tokyo")) !is Fetched.Done)

        wallet.forget()
        assertNull(again.overview.first())
    }

    @Test
    fun `accounts, categories and the currency change on the server, then on the phone`() = runTest {
        val network = FakeNetwork()
        val io = StandardTestDispatcher(testScheduler)
        val wallet = OfflineFirstWalletRepository(network, db.walletDao(), db.transactionDao(), db.budgetDao(), db.outboxDao(), WalletCache(db), StatsCache(), HabitsCache(), changes(io), io)
        val settings = ServerSettingsRepository(network, com.rudnam.wallet.core.network.Server(), db.walletDao(), db.transactionDao(), db.budgetDao(), io)
        wallet.refresh(from, to)

        assertEquals(ChangeResult.Saved, settings.saveAccount(null, AccountInput("PayPay", AccountKind.EMoney, 5000, "#d4553f", false)))
        assertEquals(listOf("Cash", "PayPay"), wallet.wallet.first()!!.accounts.map { it.name })
        assertEquals(ChangeResult.Saved, settings.saveAccount(2, AccountInput("PayPay", AccountKind.EMoney, 5000, "#d4553f", archived = true)))
        assertEquals(listOf("Cash"), wallet.wallet.first()!!.activeAccounts.map { it.name })
        // Its records go with it.
        assertEquals(ChangeResult.Saved, settings.deleteAccount(1))
        assertEquals(emptyList<Long>(), wallet.transactions(from, to).first().map { it.id })

        assertEquals(listOf("Pets"), settings.missingCategories().map { it.name })
        assertEquals(ChangeResult.Saved, settings.saveCategory(null, CategoryInput("Pets", CategoryKind.Expense, "pet", "#8a6d3b")))
        assertEquals(listOf("Food", "Pets"), wallet.wallet.first()!!.categories.map { it.name })
        assertEquals(ChangeResult.Saved, settings.deleteCategory(10))
        assertEquals(listOf("Pets"), wallet.wallet.first()!!.categories.map { it.name })

        assertEquals(ChangeResult.Saved, settings.setCurrency("USD"))
        assertEquals("USD", wallet.wallet.first()!!.settings.currency)

        // Shops and cards.
        assertEquals(listOf("Doutor"), (settings.rules() as Fetched.Done).value.payees.map { it.payee })
        assertEquals(ChangeResult.Saved, settings.setShop("Lawson", 10))
        assertEquals(ChangeResult.Saved, settings.forgetShop("doutor"))
        assertEquals(ChangeResult.Saved, settings.setCard("PayPay Card", 2))
        val rules = (settings.rules() as Fetched.Done).value
        assertEquals(listOf("Lawson"), rules.payees.map { it.payee })
        assertEquals(2L, rules.cards.single().accountId)

        // Claude: the token is in the answer that made it, and never again.
        assertEquals("wallet_secret", (settings.createMcpToken("Claude Desktop") as Fetched.Done).value.token)
        assertEquals(listOf(null), (settings.mcpTokens() as Fetched.Done).value.map { it.token })
        assertTrue(settings.mcpAddress.endsWith("/mcp"))
        assertTrue(settings.privacyAddress.endsWith("/privacy"))

        network.failure = IOException("offline")
        assertEquals(ChangeResult.Offline, settings.deleteCategory(11))
        assertEquals(Fetched.Offline, settings.rules())
    }

    @Test
    fun `refresh preserves subcategory parentId and applies main category colour`() = runTest {
        val network = FakeNetwork()
        network.categories += com.rudnam.wallet.core.network.model.NetworkCategory(11, "Groceries", "expense", "grocery", "#e8833a", parentId = 10)
        val repository = OfflineFirstWalletRepository(network, db.walletDao(), db.transactionDao(), db.budgetDao(), db.outboxDao(), WalletCache(db), StatsCache(), HabitsCache(), changes(StandardTestDispatcher(testScheduler)), StandardTestDispatcher(testScheduler))

        assertEquals(SyncResult.Done, repository.refresh(from, to))
        val wallet = repository.wallet.first()!!
        assertNull(wallet.category(10)?.parentId)
        assertEquals(10L, wallet.category(11)?.parentId)
        assertEquals(listOf(11L), wallet.subcategories(10).map { it.id })
        assertEquals("#d9534f", wallet.category(11)?.color)
    }
}
