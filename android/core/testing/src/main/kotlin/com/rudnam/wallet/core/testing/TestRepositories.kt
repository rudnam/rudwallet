package com.rudnam.wallet.core.testing

import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.data.repository.Fetched
import com.rudnam.wallet.core.data.repository.GoalRepository
import com.rudnam.wallet.core.data.repository.MomentsRepository
import com.rudnam.wallet.core.data.repository.StartRepository
import com.rudnam.wallet.core.data.repository.SyncResult
import com.rudnam.wallet.core.data.repository.UpdateRepository
import com.rudnam.wallet.core.data.repository.WalletRepository
import com.rudnam.wallet.core.model.Again
import com.rudnam.wallet.core.model.AppUpdate
import com.rudnam.wallet.core.model.Budget
import com.rudnam.wallet.core.model.GoalInput
import com.rudnam.wallet.core.model.GoalPart
import com.rudnam.wallet.core.model.MonthEnd
import com.rudnam.wallet.core.model.Payday
import com.rudnam.wallet.core.model.Plan
import com.rudnam.wallet.core.model.PlanSettings
import com.rudnam.wallet.core.model.Shop
import com.rudnam.wallet.core.model.Start
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.model.Worth
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** A [WalletRepository] the test fills in, and whose refreshes it decides. */
class TestWalletRepository : WalletRepository {
    private val walletFlow = MutableStateFlow<Wallet?>(null)
    private val budgetsFlow = MutableStateFlow<List<Budget>>(emptyList())
    private val records = MutableStateFlow<List<Transaction>>(emptyList())

    /** What the next refreshes answer. */
    var nextSync: SyncResult = SyncResult.Done
    var refreshes = 0
        private set
    var notificationsSent: Boolean? = true

    fun send(wallet: Wallet?, budgets: List<Budget> = emptyList(), transactions: List<Transaction> = emptyList()) {
        walletFlow.value = wallet
        budgetsFlow.value = budgets
        records.value = transactions
    }

    override val wallet: Flow<Wallet?> = walletFlow
    override val budgets: Flow<List<Budget>> = budgetsFlow

    override fun transactions(from: Instant, to: Instant): Flow<List<Transaction>> =
        records.map { list -> list.filter { it.occurredAt >= from && it.occurredAt < to } }

    override fun accountTransactions(accountId: Long): Flow<List<Transaction>> =
        records.map { list -> list.filter { it.accountId == accountId || it.toAccountId == accountId } }

    override suspend fun refresh(from: Instant, to: Instant): SyncResult {
        refreshes++
        return nextSync
    }

    override suspend fun hasSentNotifications(): Boolean? = notificationsSent

    override suspend fun forget() = send(null)
}

class TestUpdateRepository(var update: AppUpdate? = null) : UpdateRepository {
    val skipped = mutableListOf<AppUpdate>()

    override suspend fun check(): AppUpdate? = update

    override suspend fun later(update: AppUpdate) {
        skipped += update
        this.update = null
    }
}

/** A [RecordRepository] that keeps what it's asked, and answers as the test says. */
class TestRecordRepository(private val wallet: TestWalletRepository? = null) : com.rudnam.wallet.core.data.repository.RecordRepository {
    val added = mutableListOf<com.rudnam.wallet.core.model.RecordInput>()
    val updated = mutableListOf<Pair<Long, com.rudnam.wallet.core.model.RecordInput>>()
    val deleted = mutableListOf<Long>()
    var next: com.rudnam.wallet.core.data.repository.SaveResult = com.rudnam.wallet.core.data.repository.SaveResult.Done
    var records: Map<Long, Transaction> = emptyMap()
    var habits = com.rudnam.wallet.core.data.repository.RecordHabits(emptyMap(), emptyMap(), emptyList())
    var lastAccount: Long? = null

    override suspend fun add(input: com.rudnam.wallet.core.model.RecordInput) = next.also { added += input }
    override suspend fun update(id: Long, input: com.rudnam.wallet.core.model.RecordInput) = next.also { updated += id to input }
    override suspend fun delete(id: Long) = next.also { deleted += id }
    override suspend fun restore(id: Long) = next
    override suspend fun get(id: Long) = records[id]
    override suspend fun habits() = habits
    /** What the server answers when asked again; null: the same as [habits]. */
    var refreshed: com.rudnam.wallet.core.data.repository.RecordHabits? = null
    override suspend fun refreshHabits() = refreshed ?: habits
    override suspend fun lastAccount() = lastAccount
    val filed = mutableListOf<Pair<Long, Long>>()
    override suspend fun file(id: Long, categoryId: Long) = next.also { filed += id to categoryId }
    override val again = MutableStateFlow<List<Again>>(emptyList())
    override suspend fun refreshAgain() = Unit
    var shop: Shop? = null
    override suspend fun shop(payee: String, kind: TransactionKind, zone: ZoneId) = shop
    val filedShops = mutableListOf<Pair<String, Long>>()
    var shopChanged: Fetched<Int> = Fetched.Done(24)
    override suspend fun fileShop(payee: String, categoryId: Long) = shopChanged.also { filedShops += payee to categoryId }
    override suspend fun sendPending() = SyncResult.Done
}

/** An [ActivityRepository] the test fills in; it keeps the changes it's asked for. */
class TestActivityRepository : com.rudnam.wallet.core.data.repository.ActivityRepository {
    private val review = MutableStateFlow<List<Transaction>>(emptyList())
    val changes = mutableListOf<com.rudnam.wallet.core.model.BulkChange>()
    val restored = mutableListOf<List<Long>>()
    var searchResult: com.rudnam.wallet.core.data.repository.SearchResult = com.rudnam.wallet.core.data.repository.SearchResult.Found(emptyList(), false)
    var bulkOutcome: com.rudnam.wallet.core.data.repository.BulkOutcome? = null
    var tagList = listOf(com.rudnam.wallet.core.model.Tag("dinner", 4), com.rudnam.wallet.core.model.Tag("trip", 2))
    var matches: Map<Long, Transaction> = emptyMap()
    var setAsideResult: com.rudnam.wallet.core.data.repository.SetAsideResult = com.rudnam.wallet.core.data.repository.SetAsideResult.Found(emptyList())

    fun sendReview(list: List<Transaction>) {
        review.value = list
    }

    override val toReview: Flow<List<Transaction>> = review
    override suspend fun refreshReview() = SyncResult.Done
    override suspend fun search(filter: com.rudnam.wallet.core.model.RecordFilter) = searchResult
    override suspend fun bulk(change: com.rudnam.wallet.core.model.BulkChange) =
        bulkOutcome ?: com.rudnam.wallet.core.data.repository.BulkOutcome.Done(com.rudnam.wallet.core.model.BulkResult(change.ids.size, 0)).also { changes += change }
    override suspend fun restore(ids: List<Long>) = com.rudnam.wallet.core.data.repository.BulkOutcome.Done(com.rudnam.wallet.core.model.BulkResult(ids.size, 0)).also { restored += ids }
    override suspend fun tags() = tagList
    override suspend fun match(id: Long, near: java.time.Instant) = matches[id]
    override suspend fun setAside() = setAsideResult
    val forgotten = mutableListOf<String>()
    override suspend fun forgetShop(payee: String) {
        forgotten += payee
    }
}

/** An [AccountRepository] that keeps what it's asked. */
class TestAccountRepository : com.rudnam.wallet.core.data.repository.AccountRepository {
    val counted = mutableListOf<Pair<Long, Long>>()
    val orders = mutableListOf<List<Long>>()
    var countResult: com.rudnam.wallet.core.data.repository.CountResult = com.rudnam.wallet.core.data.repository.CountResult.AlreadyRight

    override suspend fun count(accountId: Long, balance: Long) = countResult.also { counted += accountId to balance }
    override suspend fun setOrder(ids: List<Long>) = true.also { orders += ids }
}

/** An [InvestmentRepository] that answers [answer] and [found], and keeps what's saved. */
class TestInvestmentRepository(answer: com.rudnam.wallet.core.model.Investments? = null) : com.rudnam.wallet.core.data.repository.InvestmentRepository {
    val answer = MutableStateFlow(answer)
    var found: List<com.rudnam.wallet.core.model.MarketFund> = emptyList()
    var result: com.rudnam.wallet.core.data.repository.ChangeResult = com.rudnam.wallet.core.data.repository.ChangeResult.Saved
    val created = mutableListOf<Pair<Long, com.rudnam.wallet.core.model.FundInput>>()
    val updated = mutableListOf<Triple<Long, com.rudnam.wallet.core.model.FundInput, Long?>>()
    val deleted = mutableListOf<Long>()
    var refreshes = 0

    override fun investments(accountId: Long): Flow<com.rudnam.wallet.core.model.Investments?> = answer

    override suspend fun refresh(accountId: Long, zone: java.time.ZoneId): com.rudnam.wallet.core.data.repository.Fetched<com.rudnam.wallet.core.model.Investments> {
        refreshes++
        return answer.value?.let { com.rudnam.wallet.core.data.repository.Fetched.Done(it) } ?: com.rudnam.wallet.core.data.repository.Fetched.Offline
    }

    override suspend fun search(query: String) = found.filter { it.name.contains(query, ignoreCase = true) }

    override suspend fun create(accountId: Long, input: com.rudnam.wallet.core.model.FundInput): com.rudnam.wallet.core.data.repository.Fetched<com.rudnam.wallet.core.model.Fund> {
        created += accountId to input
        return com.rudnam.wallet.core.data.repository.Fetched.Done(
            com.rudnam.wallet.core.model.Fund(100L + created.size, accountId, input.name, input.code, input.value ?: input.openingCost, input.openingCost, input.openingUnits.takeIf { input.code.isNotEmpty() }),
        )
    }

    override suspend fun update(id: Long, input: com.rudnam.wallet.core.model.FundInput, value: Long?) = result.also { updated += Triple(id, input, value) }
    override suspend fun delete(id: Long) = result.also { deleted += id }
}

/**
 * An [InsightsRepository] that answers each period with [answer], or with [failure]; budgets saved go to [wallet] as the real one's
 * go to the database.
 */
class TestInsightsRepository(private val wallet: TestWalletRepository? = null) : com.rudnam.wallet.core.data.repository.InsightsRepository {
    var answer: (com.rudnam.wallet.core.data.repository.StatsQuery) -> com.rudnam.wallet.core.model.Stats = { com.rudnam.wallet.core.model.Stats.Empty }
    var failure: com.rudnam.wallet.core.data.repository.StatsResult? = null
    var budgetResult: com.rudnam.wallet.core.data.repository.ChangeResult = com.rudnam.wallet.core.data.repository.ChangeResult.Saved
    val asked = mutableListOf<com.rudnam.wallet.core.data.repository.StatsQuery>()
    val seen = HashMap<com.rudnam.wallet.core.data.repository.StatsQuery, com.rudnam.wallet.core.model.Stats>()
    val created = mutableListOf<com.rudnam.wallet.core.model.BudgetInput>()
    val updated = mutableListOf<Pair<Long, com.rudnam.wallet.core.model.BudgetInput>>()
    val deleted = mutableListOf<Long>()

    override suspend fun seen(query: com.rudnam.wallet.core.data.repository.StatsQuery) = seen[query]

    override suspend fun stats(query: com.rudnam.wallet.core.data.repository.StatsQuery): com.rudnam.wallet.core.data.repository.StatsResult {
        asked += query
        failure?.let { return it }
        return com.rudnam.wallet.core.data.repository.StatsResult.Done(answer(query).also { seen[query] = it })
    }

    override suspend fun createBudget(input: com.rudnam.wallet.core.model.BudgetInput) = budgetResult.also { created += input }

    override suspend fun updateBudget(id: Long, input: com.rudnam.wallet.core.model.BudgetInput) = budgetResult.also { updated += id to input }

    override suspend fun deleteBudget(id: Long) = budgetResult.also { deleted += id }
}

/**
 * A [RecurringRepository] that answers [answer] (or [failure]) and keeps
 * what's saved; saving changes nothing until it's asked again.
 */
class TestRecurringRepository(
    var answer: com.rudnam.wallet.core.model.RecurringOverview = com.rudnam.wallet.core.model.RecurringOverview(emptyList(), emptyList(), com.rudnam.wallet.core.model.RecurringMonth.Empty),
) : com.rudnam.wallet.core.data.repository.RecurringRepository {
    var failure: com.rudnam.wallet.core.data.repository.Fetched<com.rudnam.wallet.core.model.RecurringOverview>? = null
    var result: com.rudnam.wallet.core.data.repository.ChangeResult = com.rudnam.wallet.core.data.repository.ChangeResult.Saved
    val created = mutableListOf<com.rudnam.wallet.core.model.RecurringInput>()
    val updated = mutableListOf<Pair<Long, com.rudnam.wallet.core.model.RecurringInput>>()
    val deleted = mutableListOf<Long>()
    val dismissed = mutableListOf<String>()
    var refreshes = 0

    override val overview = kotlinx.coroutines.flow.MutableStateFlow<com.rudnam.wallet.core.model.RecurringOverview?>(null)

    override suspend fun refresh(zone: java.time.ZoneId): com.rudnam.wallet.core.data.repository.Fetched<com.rudnam.wallet.core.model.RecurringOverview> {
        refreshes++
        failure?.let { return it }
        overview.value = answer
        return com.rudnam.wallet.core.data.repository.Fetched.Done(answer)
    }

    override suspend fun create(input: com.rudnam.wallet.core.model.RecurringInput) = result.also { created += input }
    override suspend fun update(id: Long, input: com.rudnam.wallet.core.model.RecurringInput) = result.also { updated += id to input }
    override suspend fun delete(id: Long) = result.also { deleted += id }
    override suspend fun dismiss(key: String) = result.also { dismissed += key }

    var upcomingAnswer = com.rudnam.wallet.core.model.Upcoming(emptyList(), com.rudnam.wallet.core.model.UpcomingSoon(0, 0, null, false, null))
    val createdOneOffs = mutableListOf<com.rudnam.wallet.core.model.OneOffInput>()
    override val upcoming = kotlinx.coroutines.flow.MutableStateFlow<com.rudnam.wallet.core.model.Upcoming?>(null)

    override suspend fun refreshUpcoming(zone: java.time.ZoneId): com.rudnam.wallet.core.data.repository.Fetched<com.rudnam.wallet.core.model.Upcoming> {
        upcoming.value = upcomingAnswer
        return com.rudnam.wallet.core.data.repository.Fetched.Done(upcomingAnswer)
    }

    override suspend fun createOneOff(input: com.rudnam.wallet.core.model.OneOffInput) = result.also { createdOneOffs += input }
    override suspend fun updateOneOff(id: Long, input: com.rudnam.wallet.core.model.OneOffInput) = result
    override suspend fun deleteOneOff(id: Long) = result
}

/** A [GoalRepository] that answers [planAnswer] and [worthAnswer] (or [failure]), and keeps what it's asked. */
class TestGoalRepository(
    var planAnswer: Plan = Plan(PlanSettings(null, 0, 300, null), emptyList(), emptyList(), emptyList()),
    var worthAnswer: Worth = Worth(emptyList(), emptyList()),
) : GoalRepository {
    var failure: Fetched<Nothing>? = null
    var result: ChangeResult = ChangeResult.Saved
    val created = mutableListOf<GoalInput>()
    val updated = mutableListOf<Pair<Long, GoalInput>>()
    val deleted = mutableListOf<Long>()
    val deposits = mutableListOf<Pair<Long, Long>>()
    val deletedDeposits = mutableListOf<Long>()
    val plans = mutableListOf<Triple<Long?, Int, Int?>>()

    override val worth = MutableStateFlow<Worth?>(null)
    override val plan = MutableStateFlow<Plan?>(null)

    override suspend fun refreshWorth(zone: ZoneId): Fetched<Worth> {
        failure?.let { return it }
        worth.value = worthAnswer
        return Fetched.Done(worthAnswer)
    }

    override suspend fun refreshPlan(zone: ZoneId): Fetched<Plan> {
        failure?.let { return it }
        plan.value = planAnswer
        return Fetched.Done(planAnswer)
    }

    override suspend fun create(input: GoalInput) = result.also { created += input }
    override suspend fun update(id: Long, input: GoalInput) = result.also { updated += id to input }
    override suspend fun delete(id: Long) = result.also { deleted += id }
    override suspend fun deposit(id: Long, amount: Long) = result.also { deposits += id to amount }
    override suspend fun deleteDeposit(id: Long, deposit: Long) = result.also { deletedDeposits += deposit }
    override suspend fun setPlan(monthly: Long?, growth: Int, birthYear: Int?) = result.also { plans += Triple(monthly, growth, birthYear) }
}

/** A [MomentsRepository] the test fills in, and that keeps what it's asked. */
class TestMomentsRepository : MomentsRepository {
    override val payday = MutableStateFlow<Payday?>(null)
    override val monthEnd = MutableStateFlow<MonthEnd?>(null)
    var result: ChangeResult = ChangeResult.Saved
    val shared = mutableListOf<Pair<Long, List<GoalPart>>>()
    val closed = mutableListOf<Pair<YearMonth, GoalPart?>>()

    override suspend fun refresh(zone: ZoneId) = Unit
    override suspend fun share(transactionId: Long, parts: List<GoalPart>, zone: ZoneId) = result.also { shared += transactionId to parts }
    override suspend fun close(month: YearMonth, part: GoalPart?, zone: ZoneId) = result.also {
        closed += month to part
        if (it == ChangeResult.Saved) monthEnd.value = null
    }
}

/** A [StartRepository] that keeps the start it's given, and answers [result] when it's sent. */
class TestStartRepository(knownHere: Boolean = false) : StartRepository {
    override val waiting = MutableStateFlow(false)
    override val askApps = MutableStateFlow(false)
    override val knownHere = MutableStateFlow(knownHere)
    var result: ChangeResult = ChangeResult.Saved
    var kept: Start? = null
    var sent = 0

    override suspend fun keep(start: Start) {
        kept = start
        waiting.value = true
        askApps.value = true
    }

    override suspend fun send(): ChangeResult {
        sent++
        if (result == ChangeResult.Saved) waiting.value = false
        return result
    }

    override suspend fun appsAsked() {
        askApps.value = false
    }
}

/** A [SettingsRepository] that keeps what it's asked, and answers [result]. */
class TestSettingsRepository : com.rudnam.wallet.core.data.repository.SettingsRepository {
    var result: com.rudnam.wallet.core.data.repository.ChangeResult = com.rudnam.wallet.core.data.repository.ChangeResult.Saved
    var missing = listOf(com.rudnam.wallet.core.model.Category(0, "Pets", com.rudnam.wallet.core.model.CategoryKind.Expense, "pet", "#8a6d3b"))
    val currencies = mutableListOf<String>()
    val accounts = mutableListOf<Pair<Long?, com.rudnam.wallet.core.model.AccountInput>>()
    val deletedAccounts = mutableListOf<Long>()
    val categories = mutableListOf<Pair<Long?, com.rudnam.wallet.core.model.CategoryInput>>()
    val deletedCategories = mutableListOf<Long>()

    override suspend fun setCurrency(currency: String) = result.also { currencies += currency }
    override suspend fun saveAccount(id: Long?, input: com.rudnam.wallet.core.model.AccountInput) = result.also { accounts += id to input }
    override suspend fun deleteAccount(id: Long) = result.also { deletedAccounts += id }
    override suspend fun missingCategories() = missing
    var regroupOffer = emptyList<com.rudnam.wallet.core.model.Category>()
    val regrouped = mutableListOf<List<Long>>()
    override suspend fun regroupOffer() = regroupOffer
    override suspend fun regroup(ids: List<Long>) = result.also { regrouped += ids }
    var refreshOffer = emptyList<com.rudnam.wallet.core.model.Category>()
    val refreshed = mutableListOf<List<Long>>()
    override suspend fun refreshOffer() = refreshOffer
    override suspend fun refresh(ids: List<Long>) = result.also { refreshed += ids }
    var extra = emptyList<com.rudnam.wallet.core.model.ExtraCategory>()
    override suspend fun extraCategories() = extra
    override suspend fun saveCategory(id: Long?, input: com.rudnam.wallet.core.model.CategoryInput) = result.also { categories += id to input }
    override suspend fun deleteCategory(id: Long) = result.also { deletedCategories += id }

    var notificationSettings = mutableListOf<Pair<Boolean, Long?>>()
    var notificationList: com.rudnam.wallet.core.data.repository.Fetched<List<com.rudnam.wallet.core.model.PaymentNotification>> =
        com.rudnam.wallet.core.data.repository.Fetched.Done(emptyList())
    var rules: com.rudnam.wallet.core.data.repository.Fetched<com.rudnam.wallet.core.model.Rules> = com.rudnam.wallet.core.data.repository.Fetched.Done(
        com.rudnam.wallet.core.model.Rules(
            payees = listOf(com.rudnam.wallet.core.model.PayeeRule("doutor", "Doutor", 13, 12), com.rudnam.wallet.core.model.PayeeRule("ramen taro", "Ramen Taro", 10, 3)),
            cards = listOf(com.rudnam.wallet.core.model.CardRule("PayPay Card", 5, 21)),
        ),
    )
    val shops = mutableListOf<Pair<String, Long?>>()
    val cards = mutableListOf<Pair<String, Long?>>()
    var tokens = mutableListOf<com.rudnam.wallet.core.model.McpToken>()
    val deletedTokens = mutableListOf<Long>()

    override suspend fun setNotificationSettings(autoConfirm: Boolean, defaultAccountId: Long?) = result.also { notificationSettings += autoConfirm to defaultAccountId }
    override suspend fun notifications() = notificationList
    var layouts = mutableListOf<com.rudnam.wallet.core.model.NotificationLayout>()
    val taught = mutableListOf<Triple<Long, IntRange, IntRange?>>()
    override suspend fun layouts() = com.rudnam.wallet.core.data.repository.Fetched.Done(layouts.toList())
    override suspend fun teach(notification: com.rudnam.wallet.core.model.PaymentNotification, amount: IntRange, shop: IntRange?, moneyIn: Boolean) =
        result.also {
            taught += Triple(notification.id, amount, shop)
            if (it == com.rudnam.wallet.core.data.repository.ChangeResult.Saved) layouts.add(0, com.rudnam.wallet.core.model.NotificationLayout(layouts.size + 1L, notification.packageName, notification.app, moneyIn, shop != null))
        }
    override suspend fun forgetLayout(id: Long) = result.also { layouts.removeAll { it.id == id } }
    override suspend fun rules() = rules
    override suspend fun setShop(payee: String, categoryId: Long) = result.also { shops += payee to categoryId }
    override suspend fun forgetShop(key: String) = result.also { shops += key to null }
    override suspend fun setCard(source: String, accountId: Long) = result.also { cards += source to accountId }
    override suspend fun forgetCard(source: String) = result.also { cards += source to null }
    override val mcpAddress = "https://wallet.example.com/mcp"
    override val privacyAddress = "https://wallet.example.com/privacy"
    override suspend fun mcpTokens() = com.rudnam.wallet.core.data.repository.Fetched.Done(tokens.map { it.copy(token = null) })
    override suspend fun createMcpToken(name: String): com.rudnam.wallet.core.data.repository.Fetched<com.rudnam.wallet.core.model.McpToken> {
        val token = com.rudnam.wallet.core.model.McpToken(tokens.size + 1L, name, java.time.Instant.EPOCH, null, "wallet_secret", false)
        tokens += token
        return com.rudnam.wallet.core.data.repository.Fetched.Done(token)
    }
    override suspend fun deleteMcpToken(id: Long) = result.also { deletedTokens += id }
}

/** A [UserRepository] with [me] signed in; it keeps what it's asked. */
class TestUserRepository(me: com.rudnam.wallet.core.model.Me? = com.rudnam.wallet.core.model.Me("francis@example.com", hasPassword = true)) :
    com.rudnam.wallet.core.data.repository.UserRepository {
    private val meFlow = MutableStateFlow(me)
    var signedOut = false
        private set
    val deletions = mutableListOf<Pair<String, Boolean>>()
    var deleteResult: com.rudnam.wallet.core.data.repository.ChangeResult = com.rudnam.wallet.core.data.repository.ChangeResult.Saved

    override val me: Flow<com.rudnam.wallet.core.model.Me?> = meFlow
    override suspend fun refreshMe() = Unit
    override suspend fun signOut() {
        signedOut = true
        meFlow.value = null
    }
    override suspend fun deleteAccount(confirm: String, withPassword: Boolean) = deleteResult.also {
        deletions += confirm to withPassword
        if (it == com.rudnam.wallet.core.data.repository.ChangeResult.Saved) meFlow.value = null
    }
}

/** An [ImportRepository] that answers with [preview] and [result], and keeps what it's asked to import. */
class TestImportRepository : com.rudnam.wallet.core.data.repository.ImportRepository {
    var files: Map<String, String> = mapOf("content://paypay.csv" to "取引日,出金金額（円）\n")
    var preview: com.rudnam.wallet.core.data.repository.Fetched<com.rudnam.wallet.core.model.ImportPreview>? = null
    var result: com.rudnam.wallet.core.data.repository.Fetched<com.rudnam.wallet.core.model.ImportResult> =
        com.rudnam.wallet.core.data.repository.Fetched.Done(com.rudnam.wallet.core.model.ImportResult(3, 0, 1, 0, 1, 0, emptyList()))
    val imported = mutableListOf<Pair<com.rudnam.wallet.core.model.ImportSource, com.rudnam.wallet.core.model.ImportChoices>>()

    override suspend fun readFile(uri: String) = files[uri]
    override suspend fun keepFile(uri: String) = files[uri]?.let { keepText(it) }
    override suspend fun keepText(text: String): String {
        val uri = "file://kept-${files.size}.csv"
        files = files + (uri to text)
        return uri
    }
    override suspend fun preview(source: com.rudnam.wallet.core.model.ImportSource, csv: String) = preview!!
    override suspend fun import(source: com.rudnam.wallet.core.model.ImportSource, csv: String, choices: com.rudnam.wallet.core.model.ImportChoices) =
        result.also { imported += source to choices }
    override suspend fun previewCard(card: com.rudnam.wallet.core.model.IcCardRead) = preview!!
    override suspend fun importCard(card: com.rudnam.wallet.core.model.IcCardRead, choices: com.rudnam.wallet.core.model.ImportChoices) =
        result.also { imported += com.rudnam.wallet.core.model.ImportSource.IcCard to choices }

    /** What [previewWith] answers (else [preview]), and the choices it was asked with. */
    var rechecked: com.rudnam.wallet.core.data.repository.Fetched<com.rudnam.wallet.core.model.ImportPreview>? = null
    val rechecks = mutableListOf<com.rudnam.wallet.core.model.ImportChoices>()
    var batches: List<com.rudnam.wallet.core.model.ImportBatch> = emptyList()
    var undoIds: List<Long> = listOf(41, 42)
    val undone = mutableListOf<Long>()
    val restored = mutableListOf<List<Long>>()

    override suspend fun previewWith(source: com.rudnam.wallet.core.model.ImportSource, csv: String, choices: com.rudnam.wallet.core.model.ImportChoices) =
        (rechecked ?: preview!!).also { rechecks += choices }
    override suspend fun history() = com.rudnam.wallet.core.data.repository.Fetched.Done(batches)
    override suspend fun undo(batchId: Long): com.rudnam.wallet.core.data.repository.Fetched<List<Long>> {
        undone += batchId
        batches = batches.map { if (it.id == batchId) it.copy(undone = true, remaining = 0) else it }
        return com.rudnam.wallet.core.data.repository.Fetched.Done(undoIds)
    }
    override suspend fun restore(ids: List<Long>): com.rudnam.wallet.core.data.repository.Fetched<Unit> {
        restored += ids
        batches = batches.map { if (it.undone) it.copy(undone = false, remaining = it.imported) else it }
        return com.rudnam.wallet.core.data.repository.Fetched.Done(Unit)
    }
}

/** An [AuthRepository] that answers [result], and keeps what it's asked. */
class TestAuthRepository : com.rudnam.wallet.core.data.repository.AuthRepository {
    var options = com.rudnam.wallet.core.model.AuthOptions(google = true, reset = true)
    var result: com.rudnam.wallet.core.data.repository.SignInResult = com.rudnam.wallet.core.data.repository.SignInResult.SignedIn
    var change: com.rudnam.wallet.core.data.repository.ChangeResult = com.rudnam.wallet.core.data.repository.ChangeResult.Saved
    val signIns = mutableListOf<Pair<String, String>>()
    val signUps = mutableListOf<Pair<String, String>>()
    val resets = mutableListOf<String>()
    val googleReturns = mutableListOf<com.rudnam.wallet.core.data.repository.GoogleReturn>()
    var resent = 0

    override suspend fun options() = options
    override suspend fun signIn(email: String, password: String) = result.also { signIns += email to password }
    override suspend fun signUp(email: String, password: String) = result.also { signUps += email to password }
    override suspend fun forgotPassword(email: String) = change.also { resets += email }
    override fun googleSignInUrl() = "https://wallet.example.com/api/auth/google?app_challenge=x"
    override suspend fun finishGoogle(back: com.rudnam.wallet.core.data.repository.GoogleReturn) =
        (if (back.code == null) com.rudnam.wallet.core.data.repository.SignInResult.GoogleFailed(back.error ?: "failed") else result).also { googleReturns += back }
    override suspend fun resendConfirmation() = change.also { resent++ }
}

/** Payment apps on a pretend phone: [installed] to pick from, none picked yet. */
class TestPaymentApps(
    private val phone: List<com.rudnam.wallet.core.model.PhoneApp> = listOf(
        com.rudnam.wallet.core.model.PhoneApp("com.globe.gcash.android", "GCash"),
        com.rudnam.wallet.core.model.PhoneApp("com.google.android.apps.messaging", "Messages"),
        com.rudnam.wallet.core.model.PhoneApp("com.paymaya", "Maya"),
    ),
    picked: List<com.rudnam.wallet.core.model.PhoneApp> = emptyList(),
) : com.rudnam.wallet.core.data.notify.PaymentApps {
    private val state = kotlinx.coroutines.flow.MutableStateFlow(picked)
    override val picked: kotlinx.coroutines.flow.StateFlow<List<com.rudnam.wallet.core.model.PhoneApp>> = state
    override fun installed() = phone
    override fun pick(app: com.rudnam.wallet.core.model.PhoneApp) {
        state.value = (state.value.filterNot { it.packageName == app.packageName } + app).sortedBy { it.label }
        setOn(app.packageName, true)
    }
    override fun unpick(packageName: String) {
        state.value = state.value.filterNot { it.packageName == packageName }
    }
    private val offState = kotlinx.coroutines.flow.MutableStateFlow(emptySet<String>())
    override val off: kotlinx.coroutines.flow.StateFlow<Set<String>> = offState
    override fun setOn(packageName: String, on: Boolean) {
        offState.value = if (on) offState.value - packageName else offState.value + packageName
    }
    override fun icon(packageName: String): android.graphics.drawable.Drawable? = null
}
