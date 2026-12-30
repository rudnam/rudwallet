package com.rudnam.wallet.feature.insights

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Category
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.CategoryTotal
import com.rudnam.wallet.core.model.DayTotal
import com.rudnam.wallet.core.model.Recurring
import com.rudnam.wallet.core.model.RecurringDue
import com.rudnam.wallet.core.model.RecurringInput
import com.rudnam.wallet.core.model.RecurringKind
import com.rudnam.wallet.core.model.RecurringMonth
import com.rudnam.wallet.core.model.RecurringOverview
import com.rudnam.wallet.core.model.RecurringPayment
import com.rudnam.wallet.core.model.RecurringSuggestion
import com.rudnam.wallet.core.model.Stats
import com.rudnam.wallet.core.testing.SampleWallet
import java.time.LocalDate
import java.time.YearMonth
import java.util.TimeZone
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Insights and the budgets at phone size, into build/outputs/roborazzi (CI's native-screenshots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class InsightsScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun tokyo() = TimeZone.setDefault(TimeZone.getTimeZone(SampleWallet.zone))

    private val today = LocalDate.of(2026, 11, 14)

    private val navigation = object : InsightsNavigation {
        override fun openRecords(month: YearMonth, categoryId: Long?, accountId: Long?) {}
        override fun openRecurring(of: Repeating) {}
        override fun openUpcoming() {}
        override fun back() {}
    }
    private val insightsActions = object : InsightsActions {
        override fun setSpan(span: Span) {}
        override fun step(steps: Int) {}
        override fun setRange(first: LocalDate, last: LocalDate) {}
        override fun setAccount(accountId: Long?) {}
        override fun refresh() {}
    }
    private val budgetActions = object : BudgetsActions {
        override fun create() {}
        override fun edit(budget: com.rudnam.wallet.core.model.Budget) {}
        override fun setCategory(categoryId: Long?) {}
        override fun setAmount(text: String) {}
        override fun setName(text: String) {}
        override fun save(defaultName: String) {}
        override fun askDelete(asking: Boolean) {}
        override fun delete() {}
        override fun close() {}
    }

    /** November's sample records, as the server would total them, with a rent day far above the rest. */
    private val november = Stats(
        spent = 79_570,
        income = 280_000,
        categories = listOf(
            CategoryTotal(null, CategoryKind.Expense, 61_500, 2),
            CategoryTotal(11, CategoryKind.Expense, 7_630, 2),
            CategoryTotal(10, CategoryKind.Expense, 6_880, 2),
            CategoryTotal(12, CategoryKind.Expense, 2_100, 1),
            CategoryTotal(13, CategoryKind.Expense, 1_460, 2),
            CategoryTotal(14, CategoryKind.Income, 280_000, 1),
        ),
        days = listOf(
            DayTotal(LocalDate.of(2026, 11, 1), 60_000, 0),
            DayTotal(LocalDate.of(2026, 11, 2), 1_500, 0),
            DayTotal(LocalDate.of(2026, 11, 3), 4_210, 0),
            DayTotal(LocalDate.of(2026, 11, 5), 980, 0),
            DayTotal(LocalDate.of(2026, 11, 7), 5_600, 0),
            DayTotal(LocalDate.of(2026, 11, 10), 2_100, 280_000),
            DayTotal(LocalDate.of(2026, 11, 12), 3_420, 0),
            DayTotal(LocalDate.of(2026, 11, 13), 1_280, 0),
            DayTotal(LocalDate.of(2026, 11, 14), 480, 0),
        ),
    )
    private val before = Stats(
        spent = 70_000,
        income = 280_000,
        categories = listOf(CategoryTotal(null, CategoryKind.Expense, 60_000, 1), CategoryTotal(11, CategoryKind.Expense, 4_000, 2), CategoryTotal(10, CategoryKind.Expense, 2_000, 1)),
        days = listOf(DayTotal(LocalDate.of(2026, 10, 1), 60_000, 0)),
    )

    /** November with nearly everything filed, as a store listing shows it. */
    private val filed = november.copy(
        categories = listOf(
            CategoryTotal(11, CategoryKind.Expense, 31_630, 6),
            CategoryTotal(10, CategoryKind.Expense, 22_880, 5),
            CategoryTotal(12, CategoryKind.Expense, 12_100, 4),
            CategoryTotal(13, CategoryKind.Expense, 7_460, 7),
            CategoryTotal(null, CategoryKind.Expense, 5_500, 1),
            CategoryTotal(14, CategoryKind.Income, 280_000, 1),
        ),
    )

    /** Budgets the month stays within, so the listing doesn't open on a warning. */
    private fun storeBudgets(wallet: com.rudnam.wallet.core.model.Wallet) =
        (if (wallet == SampleWallet.InJapanese.wallet) SampleWallet.InJapanese.budgets else SampleWallet.budgets)
            .map { it.copy(amount = if (it.categoryId == null) 200_000 else 60_000) }

    private fun thisMonth(store: Boolean = false, wallet: com.rudnam.wallet.core.model.Wallet = SampleWallet.wallet): InsightsUiState.Ready {
        val period = Period.at(Span.Month, today)
        val stats = if (store) filed else november
        return InsightsUiState.Ready(
            wallet = wallet,
            period = period,
            accountId = null,
            today = today,
            stats = stats,
            trend = trend(stats, listOf(before)),
            spending = tally(stats, CategoryKind.Expense, wallet),
            income = tally(stats, CategoryKind.Income, wallet),
            budgets = budgetPaces(stats, if (store) storeBudgets(wallet) else SampleWallet.budgets, wallet),
            heading = heading(stats, period, today),
            around = period.around(today),
            spentAround = listOf(58_200L, 71_900, 64_300, 82_400, 70_000, stats.spent),
            recurring = recurring,
            refreshing = false,
            problem = null,
        )
    }

    private fun shot(name: String, state: InsightsUiState.Ready = thisMonth(), dark: Boolean = false, changing: Boolean = false) {
        compose.setContent { WalletTheme(darkTheme = dark) { InsightsScreen(state, insightsActions, null, budgetActions, navigation, openedForBudgets = changing) } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/insights-$name.png")
    }

    @Test
    fun month() = shot("month")

    @Test
    fun subcategoriesExpanded() {
        val main = SampleWallet.wallet.category(10)!!
        val nested = SampleWallet.wallet.copy(
            categories = SampleWallet.wallet.categories + listOf(
                Category(20, "Cafés", CategoryKind.Expense, "coffee", main.color, parentId = main.id),
                Category(21, "Delivery", CategoryKind.Expense, "delivery", main.color, parentId = main.id),
            ),
        )
        val stats = filed.copy(
            categories = listOf(
                CategoryTotal(20, CategoryKind.Expense, 12_400, 4),
                CategoryTotal(21, CategoryKind.Expense, 6_480, 2),
                CategoryTotal(main.id, CategoryKind.Expense, 4_000, 1),
                CategoryTotal(11, CategoryKind.Expense, 31_630, 6),
                CategoryTotal(12, CategoryKind.Expense, 12_100, 4),
                CategoryTotal(14, CategoryKind.Income, 280_000, 1),
            ),
        )
        val state = thisMonth(store = true, wallet = nested).copy(
            stats = stats,
            spending = tally(stats, CategoryKind.Expense, nested),
            income = tally(stats, CategoryKind.Income, nested),
        )
        compose.setContent { WalletTheme(darkTheme = true) { InsightsScreen(state, insightsActions, null, budgetActions, navigation) } }
        compose.onNodeWithContentDescription("Show subcategories of ${main.name}").performClick()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/insights-subcategories.png")
    }

    // The store listing's screenshots (android/store): 9:16, the English one in
    // dollars (SampleWallet.World), the Japanese one in yen.
    @Test
    @Config(qualifiers = "w411dp-h731dp-xxhdpi")
    fun store() = shot("store", thisMonth(store = true, wallet = SampleWallet.World.wallet))

    @Test
    @Config(qualifiers = "ja-w411dp-h731dp-xxhdpi")
    fun storeJapanese() = shot("store-ja", thisMonth(store = true, wallet = SampleWallet.InJapanese.wallet))

    /** The whole page at once: the budgets and the categories below the fold. */
    @Test
    @Config(qualifiers = "w411dp-h2000dp-xxhdpi")
    fun wholeMonth() = shot("month-whole")

    @Test
    @Config(qualifiers = "w411dp-h2000dp-xxhdpi")
    fun wholeMonthDark() = shot("month-whole-dark", dark = true)

    @Test
    @Config(qualifiers = "ja-w411dp-h2000dp-xxhdpi")
    fun wholeMonthJapanese() = shot("month-whole-ja")

    /** Opened from a widget to change the budgets: the page starts at them. */
    @Test
    fun changingBudgets() = shot("budgets-changing", changing = true)

    @Test
    fun noBudgets() = shot("budgets-none", thisMonth().copy(budgets = emptyList()))

    @Test
    fun range() {
        val period = Period.range(LocalDate.of(2026, 11, 1), today)
        shot("range", thisMonth().copy(period = period, budgets = null, heading = null, around = emptyList(), spentAround = null))
    }

    /** Nothing before to compare with, and nothing spent. */
    @Test
    fun firstMonth() = shot(
        "first-month",
        thisMonth().copy(
            trend = null, stats = Stats(0, 0, emptyList(), emptyList()), spending = emptyList(), income = emptyList(), budgets = emptyList(), heading = null,
            spentAround = List(6) { 0 }, recurring = RecurringOverview(emptyList(), emptyList(), RecurringMonth(LocalDate.of(2026, 11, 1), 0, 0, emptyList())),
        ),
    )

    @Test
    fun dark() = shot("month-dark", dark = true)

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun japanese() = shot("month-ja")

    @Test
    fun year() {
        val period = Period.at(Span.Year, today)
        shot("year", thisMonth().copy(period = period, budgets = null, heading = null, around = period.around(today), spentAround = listOf(0, 0, 0, 410_000, 828_000, november.spent)))
    }

    private val recurringActions = object : RecurringActions {
        override fun refresh() {}
        override fun add(suggestion: RecurringSuggestion) {}
        override fun addAll(suggestions: List<RecurringSuggestion>) {}
        override fun dismiss(suggestion: RecurringSuggestion) {}
        override fun create() {}
        override fun createRepeating(of: Repeating) {}
        override fun review(suggestion: RecurringSuggestion) {}
        override fun edit(recurring: Recurring) {}
        override fun setKind(kind: RecurringKind) {}
        override fun setTransfer() {}
        override fun setToAccount(accountId: Long) {}
        override fun setName(text: String) {}
        override fun setAmount(text: String) {}
        override fun setMonths(months: Int) {}
        override fun setStartDate(date: LocalDate) {}
        override fun setCategory(categoryId: Long?) {}
        override fun setAccount(accountId: Long?) {}
        override fun setMatches(text: String) {}
        override fun setActive(active: Boolean) {}
        override fun save() {}
        override fun askDelete(asking: Boolean) {}
        override fun delete() {}
        override fun close() {}
    }

    private fun pay(id: Long, date: String, amount: Long, label: String) = RecurringPayment(id, LocalDate.parse(date), amount, label, true)

    /** Two subscriptions and a bill tracked, one late; one found in the records. */
    // The card's bill from the bank, beside the recurring payments' next ones.
    private val upcoming = com.rudnam.wallet.core.model.Upcoming(
        items = listOf(
            com.rudnam.wallet.core.model.UpcomingItem(
                9, oneOff = true, name = "PayPay Card", kind = com.rudnam.wallet.core.model.UpcomingKind.Transfer, months = 0, amount = 46_770,
                dueDate = LocalDate.of(2026, 11, 27), accountId = 2, toAccountId = 5, categoryId = null, note = "",
                status = com.rudnam.wallet.core.model.UpcomingStatus.Due, balanceAfter = 955_010, short = false,
            ),
            com.rudnam.wallet.core.model.UpcomingItem(
                1, oneOff = false, name = "Netflix", kind = com.rudnam.wallet.core.model.UpcomingKind.Expense, months = 1, amount = 1_590,
                dueDate = LocalDate.of(2026, 12, 2), accountId = null, toAccountId = null, categoryId = 13, note = "",
                status = com.rudnam.wallet.core.model.UpcomingStatus.Due, balanceAfter = null, short = false,
            ),
        ),
        soon = com.rudnam.wallet.core.model.UpcomingSoon(2, 48_360, LocalDate.of(2026, 12, 2), short = false, shortAccountId = null),
    )

    private val recurring = RecurringOverview(
        recurring = listOf(
            Recurring(
                1, RecurringInput("Netflix", RecurringKind.Subscription, listOf("netflix"), 1_590, 1, today, 13, null, true), 1_590,
                listOf(pay(1, "2026-11-06", 1_590, "Netflix - ネットフリックス"), pay(2, "2026-10-06", 1_590, "Netflix - ネットフリックス")), LocalDate.of(2026, 12, 6), false,
            ),
            Recurring(
                2, RecurringInput("YouTube Premium", RecurringKind.Subscription, listOf("youtube"), 1_280, 1, today, 13, null, true), 1_280,
                listOf(pay(3, "2026-10-13", 1_280, "Youtube Premium")), LocalDate.of(2026, 11, 13), true,
            ),
            Recurring(
                3, RecurringInput("中部電力ミライズ", RecurringKind.Bill, listOf("中部電力"), 3_000, 1, today, 12, null, true), 4_500,
                listOf(pay(4, "2026-10-28", 2_700, "中部電力ミライズ"), pay(5, "2026-09-03", 6_300, "中部電力ミライズ")), LocalDate.of(2026, 11, 28), false,
            ),
            Recurring(
                4, RecurringInput("NISA", RecurringKind.Bill, emptyList(), 30_000, 1, today, null, 2, true, toAccountId = SampleWallet.Investing.ACCOUNT), 30_000,
                listOf(pay(10, "2026-11-13", 30_000, "NISA")), LocalDate.of(2026, 12, 13), false,
            ),
        ),
        suggestions = listOf(
            RecurringSuggestion(
                "expense:phone",
                RecurringInput("Mobile", RecurringKind.Bill, listOf("Mobile"), 7_050, 1, LocalDate.of(2026, 12, 14), 12, null, true),
                listOf(pay(6, "2026-11-14", 6_980, "Mobile"), pay(7, "2026-10-14", 7_040, "Mobile"), pay(8, "2026-09-14", 7_150, "Mobile"), pay(9, "2026-08-14", 7_100, "Mobile")),
            ),
        ),
        month = RecurringMonth(
            LocalDate.of(2026, 11, 1), paid = 1_590, upcoming = 5_780,
            due = listOf(RecurringDue(2, "YouTube Premium", LocalDate.of(2026, 11, 13), 1_280, true), RecurringDue(3, "中部電力ミライズ", LocalDate.of(2026, 11, 28), 4_500, false)),
        ),
    )

    private fun recurringShot(name: String, of: Repeating? = Repeating.Subscriptions, editor: RecurringEditor? = null, dark: Boolean = false) {
        val state = RecurringUiState.Ready(SampleWallet.Investing.wallet, recurring, upcoming, today, refreshing = false, problem = null)
        compose.setContent { WalletTheme(darkTheme = dark) { RecurringScreen(of, state, editor, recurringActions, navigation) } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/recurring-$name.png")
    }

    @Test
    fun comingUp() = recurringShot("upcoming", of = null)

    @Test
    fun subscriptions() = recurringShot("subscriptions")

    @Test
    fun bills() = recurringShot("bills", Repeating.Bills)

    @Test
    fun billsDark() = recurringShot("bills-dark", Repeating.Bills, dark = true)

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun billsJapanese() = recurringShot("bills-ja", Repeating.Bills)

    @Test
    fun recurringEdit() {
        val r = recurring.recurring.first()
        recurringShot(
            "edit",
            editor = RecurringEditor(r.id, null, r.kind, r.name, "1590", 1, LocalDate.of(2026, 12, 6), 13, null, "netflix", true, r.payments),
        )
    }

    /** A monthly buy: a transfer into an investment account, named by it. */
    @Test
    fun recurringTransfer() {
        compose.setContent {
            WalletTheme {
                RecurringScreen(
                    Repeating.Transfers,
                    RecurringUiState.Ready(SampleWallet.Investing.wallet, recurring, upcoming, today, refreshing = false, problem = null),
                    RecurringEditor(null, null, RecurringKind.Subscription, "", "30000", 1, LocalDate.of(2026, 12, 13), null, 2, "", true, emptyList(), transfer = true, toAccountId = SampleWallet.Investing.ACCOUNT),
                    recurringActions, navigation,
                )
            }
        }
        compose.waitForIdle()
        compose.onNode(androidx.compose.ui.test.isDialog()).captureRoboImage("build/outputs/roborazzi/recurring-transfer.png")
    }
}
