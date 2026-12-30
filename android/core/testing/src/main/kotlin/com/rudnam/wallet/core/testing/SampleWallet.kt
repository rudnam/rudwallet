package com.rudnam.wallet.core.testing

import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.AccountKind
import com.rudnam.wallet.core.model.Budget
import com.rudnam.wallet.core.model.Category
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.DayTotal
import com.rudnam.wallet.core.model.Fund
import com.rudnam.wallet.core.model.Goal
import com.rudnam.wallet.core.model.GoalFollows
import com.rudnam.wallet.core.model.Investments
import com.rudnam.wallet.core.model.MonthEnd
import com.rudnam.wallet.core.model.Payday
import com.rudnam.wallet.core.model.Plan
import com.rudnam.wallet.core.model.PlanSettings
import com.rudnam.wallet.core.model.Stats
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.TransactionSource
import com.rudnam.wallet.core.model.TransactionStatus
import com.rudnam.wallet.core.model.Upcoming
import com.rudnam.wallet.core.model.UpcomingItem
import com.rudnam.wallet.core.model.UpcomingKind
import com.rudnam.wallet.core.model.UpcomingSoon
import com.rudnam.wallet.core.model.UpcomingStatus
import com.rudnam.wallet.core.model.ValuePoint
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.model.WalletSettings
import com.rudnam.wallet.core.model.Worth
import com.rudnam.wallet.core.model.WorthPoint
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/** A wallet like the design's (docs/design/wallet.png), on 14 November 2026 at 09:30 in Tokyo. */
object SampleWallet {
    val zone: ZoneId = ZoneId.of("Asia/Tokyo")
    val now: Instant = at(14, 9, 30)

    fun at(day: Int, hour: Int, minute: Int): Instant = ZonedDateTime.of(2026, 11, day, hour, minute, 0, 0, zone).toInstant()

    val wallet = Wallet(
        settings = WalletSettings("JPY", 0, autoConfirm = true, defaultAccountId = 1),
        accounts = listOf(
            Account(1, "Cash", AccountKind.Cash, 0, 26_450, "#4f8a4c", archived = false),
            Account(3, "PayPay", AccountKind.EMoney, 0, 30_140, "#d4553f", archived = false),
            Account(5, "PayPay Card", AccountKind.CreditCard, 0, -46_770, "#c8463d", archived = false),
            Account(2, "MUFG", AccountKind.Bank, 0, 1_001_780, "#3b6ea8", archived = false),
            Account(4, "Old card", AccountKind.CreditCard, 0, 0, "#888888", archived = true),
        ),
        categories = listOf(
            Category(10, "Food & Drinks", CategoryKind.Expense, "food", "#d9534f"),
            Category(11, "Groceries", CategoryKind.Expense, "grocery", "#e8833a"),
            Category(12, "Transport", CategoryKind.Expense, "transit", "#3b82c4"),
            Category(13, "Coffee", CategoryKind.Expense, "☕", "#8a5a3c"),
            Category(14, "Salary", CategoryKind.Income, "salary", "#2e7d4f"),
        ),
        reviewCount = 2,
    )

    val budgets = listOf(Budget(1, "Everything", null, 60_000), Budget(2, "Eating out", 10, 8_000))

    /** The card's bill in a few days, and a subscription after it. */
    val upcoming = upcoming("PayPay Card bill", "Netflix")

    private fun upcoming(first: String, second: String): Upcoming {
        fun item(id: Long, name: String, kind: UpcomingKind, amount: Long, due: LocalDate) = UpcomingItem(
            id, oneOff = kind == UpcomingKind.Transfer, name, kind, months = if (kind == UpcomingKind.Transfer) 0 else 1, amount, due,
            accountId = 2, toAccountId = if (kind == UpcomingKind.Transfer) 5 else null, categoryId = null, note = "", UpcomingStatus.Due, balanceAfter = null, short = false,
        )
        return Upcoming(
            listOf(
                item(1, first, UpcomingKind.Transfer, 46_770, LocalDate.of(2026, 11, 27)),
                item(2, second, UpcomingKind.Expense, 1_590, LocalDate.of(2026, 12, 2)),
            ),
            UpcomingSoon(1, 46_770, LocalDate.of(2026, 11, 27), short = false, shortAccountId = null),
        )
    }

    private fun goal(id: Long, name: String, icon: String, amount: Long, follows: GoalFollows, saved: Long, monthly: Long = 0, account: Long? = null, addDay: Int? = null, ready: YearMonth?, spends: Boolean = false, deposits: List<Goal.Deposit> = emptyList()) =
        Goal(
            id, name, icon, amount, follows, account, monthly, addDay, nextAdd = addDay?.let { LocalDate.of(2026, 11, it) }, spends, doneAt = null, saved, ready,
            worthThen = ready?.let { 1_011_600 + ChronoUnit.MONTHS.between(YearMonth.of(2026, 11), it) * SAVING }, deposits,
        )

    private const val SAVING = 60_000L

    /** Three goals, one of each kind, and the years ahead at [SAVING] a month. */
    private fun plan(trip: String, laptop: String, home: String): Plan {
        val start = YearMonth.of(2026, 11)
        var value = 1_011_600.0
        val ahead = mutableListOf(Plan.Ahead(start, value.toLong()))
        for (m in 1..(41 * 12)) {
            value = value * 1.0025 + SAVING
            if (m <= 24 || m % 6 == 0) ahead += Plan.Ahead(start.plusMonths(m.toLong()), value.toLong())
        }
        return Plan(
            settings = PlanSettings(monthly = null, usual = SAVING, growth = 300, birthYear = 1998),
            goals = listOf(
                goal(
                    1, trip, "travel", 180_000, GoalFollows.SetAside, 112_000, 15_000, addDay = 25, ready = YearMonth.of(2027, 3), spends = true,
                    deposits = listOf(Goal.Deposit(3, 15_000, at(1, 9, 0)), Goal.Deposit(2, 15_000, Instant.parse("2026-10-25T00:00:00Z")), Goal.Deposit(1, 82_000, Instant.parse("2026-09-25T00:00:00Z"))),
                ),
                goal(2, laptop, "laptop", 320_000, GoalFollows.SetAside, 96_000, 12_000, ready = YearMonth.of(2028, 6), spends = true, deposits = listOf(Goal.Deposit(4, 96_000, at(3, 9, 0)))),
                goal(3, home, "home", 6_000_000, GoalFollows.Worth, 1_011_600, ready = YearMonth.of(2033, 1)),
            ),
            past = worth.months,
            ahead = ahead,
        )
    }

    /** What was spent in the months before this one, a day in each. */
    val sixMonths = Stats(
        0, 0, emptyList(),
        listOf(31_200L, 44_900L, 38_300L, 52_100L, 41_700L).mapIndexed { i, spent -> DayTotal(LocalDate.of(2026, 6 + i, 10), spent, 0) },
    )

    /** Net worth up to now: day by day, and a point a month since the spring. */
    val worth = Worth(
        days = (0L..30L).map { i ->
            val base = if (i < 4) 742_600 else if (i < 26) 812_000 - (i - 4) * 3_100 else 1_016_500
            WorthPoint(LocalDate.of(2026, 11, 14).minusDays(30 - i), base - (i * 37 % 11) * 900)
        }.dropLast(1) + WorthPoint(LocalDate.of(2026, 11, 14), 1_011_600),
        months = listOf(402_000L, 455_300, 498_100, 540_700, 611_900, 668_400, 742_600).mapIndexed { i, v -> WorthPoint(YearMonth.of(2026, 4).plusMonths(i.toLong()).atEndOfMonth(), v) } +
            WorthPoint(LocalDate.of(2026, 11, 14), 1_011_600),
    )

    val plan = plan("Trip to Okinawa", "Laptop", "A place of our own")

    private fun record(
        id: Long, kind: TransactionKind, amount: Long, account: Long, category: Long?, day: Int, h: Int, m: Int, payee: String,
        status: TransactionStatus = TransactionStatus.Confirmed, source: TransactionSource = TransactionSource.Manual,
        tags: List<String> = emptyList(), to: Long? = null,
    ) = Transaction(id, kind, amount, account, to, category, at(day, h, m), payee, "", status, source, "", null, at(day, h, m), tags)

    /** This month's records, newest first, as the server lists them. */
    /** The pay that came in on the 10th, not shared out yet. */
    val payday = Payday(
        14, "Acme KK", 280_000, LocalDate.of(2026, 11, 10), LocalDate.of(2026, 12, 10), shared = false, ask = true, follow = true,
        billCount = 6, billTotal = 121_400, goals = listOf(Payday.Share(1, 15_000, 0, 68_000), Payday.Share(2, 8_000, 0, 90_000)), left = 135_600, moved = 0,
    )

    /** October, over and not looked at yet. */
    val monthEnd = MonthEnd(
        YearMonth.of(2026, 10), 312_000, 197_800, 60_000, 54_200,
        listOf(MonthEnd.Changed(10, 21_300, 38_900), MonthEnd.Changed(12, 14_600, 8_200), MonthEnd.Changed(13, 4_100, 6_900)), goalId = 1,
    )

    val records = listOf(
        record(20, TransactionKind.Expense, 0, 3, null, 14, 8, 55, "FamilyMart", TransactionStatus.Review, TransactionSource.Notification).copy(suggestedCategoryId = 11),
        record(19, TransactionKind.Expense, 480, 3, 13, 14, 8, 10, "Doutor", source = TransactionSource.Notification),
        record(18, TransactionKind.Expense, 1_280, 1, 10, 13, 19, 40, "Ramen Taro", tags = listOf("dinner")),
        record(17, TransactionKind.Transfer, 10_000, 2, null, 13, 12, 0, "", to = 3),
        record(16, TransactionKind.Expense, 3_420, 2, 11, 12, 18, 5, "Life Supermarket", source = TransactionSource.Email),
        record(15, TransactionKind.Expense, 2_100, 3, 12, 10, 9, 0, "Suica top-up"),
        record(14, TransactionKind.Income, 280_000, 2, 14, 10, 9, 0, "Acme KK"),
        record(13, TransactionKind.Expense, 5_600, 2, 10, 7, 20, 30, "Izakaya Hana"),
        record(12, TransactionKind.Expense, 980, 1, 13, 5, 8, 15, "Starbucks"),
        record(11, TransactionKind.Expense, 4_210, 2, 11, 3, 18, 45, "Life Supermarket"),
        record(10, TransactionKind.Expense, 1_500, 1, null, 2, 13, 0, "Flea market"),
    )

    /** The same wallet investing: NISA, holding two funds, with a buy, a sale and what it was worth day by day. */
    object Investing {
        const val ACCOUNT = 6L

        val wallet = SampleWallet.wallet.copy(
            accounts = SampleWallet.wallet.accounts + Account(ACCOUNT, "NISA", AccountKind.Investment, 0, 131_250, "#5b4a8a", archived = false),
            funds = listOf(
                Fund(61, ACCOUNT, "eMAXIS Slim 米国株式（S&P500）", "253266", 101_250, 90_000, 23_410),
                Fund(62, ACCOUNT, "Company shares", "", 30_000, 30_000, null, openingCost = 30_000),
            ),
        )

        val records = listOf(
            record(32, TransactionKind.Transfer, 30_000, 2, null, 13, 9, 0, "", to = ACCOUNT).copy(fundId = 61, units = 7_020),
            record(31, TransactionKind.Transfer, 5_000, ACCOUNT, null, 6, 9, 0, "", to = 2).copy(fundId = 62),
            record(30, TransactionKind.Transfer, 65_000, 2, null, 2, 9, 0, "", to = ACCOUNT).copy(fundId = 61, units = 16_390),
        )

        private val history = (0L..90L).map { i ->
            val putIn = if (i < 30) 35_000L else if (i < 60) 90_000L else 120_000L
            ValuePoint(LocalDate.of(2026, 11, 14).minusDays(90 - i), putIn + i * 125 + ((i * 37) % 11 - 5) * 260, putIn)
        }.let { it.dropLast(1) + it.last().copy(value = 131_250) }

        val investments = Investments(131_250, 120_000, 11_250, wallet.funds, history)
    }

    /**
     * The same wallet in US dollars, with names from nowhere in particular: the
     * English store listing's screenshots (it reaches every country). Its figures
     * are the same numbers, read as cents, so a test's totals still add up.
     */
    object World {
        private val accountNames = mapOf(3L to "E-wallet", 5L to "Credit card", 2L to "Checking")
        private val payees = mapOf(
            "FamilyMart" to "Corner Store",
            "Doutor" to "Corner Café",
            "Ramen Taro" to "Noodle Bar",
            "Life Supermarket" to "Green Grocer",
            "Suica top-up" to "Metro card top-up",
            "Acme KK" to "Acme Inc.",
            "Izakaya Hana" to "Bistro Lumière",
            "Starbucks" to "Bean There Coffee",
        )

        /** A payee's name in this wallet. */
        fun payee(name: String): String = payees[name] ?: name

        val wallet = SampleWallet.wallet.copy(
            settings = SampleWallet.wallet.settings.copy(currency = "USD", currencyExponent = 2),
            accounts = SampleWallet.wallet.accounts.map { it.copy(name = accountNames[it.id] ?: it.name) },
        )
        val records = SampleWallet.records.map { it.copy(payee = payee(it.payee)) }
        val budgets = SampleWallet.budgets
        val upcoming = upcoming("Credit card bill", "Music subscription")
        val worth = SampleWallet.worth
        val plan = plan("Trip to Iceland", "Laptop", "A place of our own")
    }

    /** The same wallet with its categories, budgets and cash named in Japanese: the Japanese store listing's. */
    object InJapanese {
        private val categoryNames = mapOf(10L to "外食", 11L to "食料品", 12L to "交通", 13L to "カフェ", 14L to "給料")

        val wallet = SampleWallet.wallet.copy(
            accounts = SampleWallet.wallet.accounts.map { if (it.id == 1L) it.copy(name = "現金") else it },
            categories = SampleWallet.wallet.categories.map { it.copy(name = categoryNames[it.id] ?: it.name) },
        )
        val records = SampleWallet.records
        val budgets = listOf(Budget(1, "すべて", null, 60_000), Budget(2, "外食", 10, 8_000))
        val worth = SampleWallet.worth
        val plan = plan("沖縄旅行", "パソコン", "マイホーム")
    }
}
