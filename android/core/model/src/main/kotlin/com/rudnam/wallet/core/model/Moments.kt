package com.rudnam.wallet.core.model

import java.time.LocalDate
import java.time.YearMonth

/** The last pay, and how it's shared out until the next one (GET /api/payday). */
data class Payday(
    val transactionId: Long,
    val payee: String,
    val amount: Long,
    val date: LocalDate,
    /** The next one: what's left lasts until then. */
    val until: LocalDate,
    /** It's been shared out already. */
    val shared: Boolean,
    /** It just came: worth asking now. */
    val ask: Boolean,
    /** What's left of it is worth following (Home's tile). */
    val follow: Boolean,
    /** What's due before the next one. */
    val billCount: Int,
    val billTotal: Long,
    val goals: List<Share>,
    /** What's left to spend as it stands. */
    val left: Long,
    /** Already put towards goals this month another way: not taken from what's left twice. */
    val moved: Long,
) {
    /** A goal's part. */
    data class Share(
        val goalId: Long,
        /** What to put towards it: the last time's, or its monthly amount. */
        val amount: Long,
        /** What was put towards it from this pay. */
        val put: Long,
        /** What it still needs: the most its part can be. */
        val needs: Long,
    )

    /** What's left to spend with [aside] set aside in all. */
    fun leftWith(aside: Long): Long = left + maxOf(goals.sumOf { it.amount }, moved) - maxOf(aside, moved)
}

/** An amount towards a goal. */
data class GoalPart(val goalId: Long, val amount: Long)

/** The month that just ended, until it's been looked at (GET /api/month-end). */
data class MonthEnd(
    val month: YearMonth,
    val income: Long,
    val spent: Long,
    /** Put towards goals in it. */
    val setAside: Long,
    /** Neither spent nor set aside. */
    val leftOver: Long,
    val changed: List<Changed>,
    /** The goal the rest could go to. */
    val goalId: Long?,
) {
    /** A category that was unlike its usual month. */
    data class Changed(val categoryId: Long, val spent: Long, val usual: Long)

    val kept: Long get() = income - spent
}

/** Something the user keeps adding by hand, to add again with a tap (GET /api/transactions/again). */
data class Again(val kind: TransactionKind, val payee: String, val amount: Long, val accountId: Long, val categoryId: Long)

/** What the user does at a shop (GET /api/shops). */
data class Shop(
    val payee: String,
    /** Every confirmed record there. */
    val records: Int,
    /** The last six, this month last. */
    val months: List<Month>,
    /** The last few, newest first. */
    val latest: List<Transaction>,
    /** How many are under each category; null: none. */
    val categories: Map<Long?, Int>,
) {
    data class Month(val month: YearMonth, val amount: Long, val count: Int)
}

/** A payment the server just read from a notification, and where it may go: what the phone asks about. */
data class PaymentAsk(
    val transactionId: Long,
    val payee: String,
    val kind: TransactionKind,
    val amount: Long,
    val accountId: Long,
    /** Up to three, the likeliest first. */
    val categoryIds: List<Long>,
)

/** What the first screens asked: what someone saves for and has (POST /api/start). */
data class Start(val currency: String, val accounts: List<Account>, val goal: Goal?) {
    data class Account(val name: String, val kind: AccountKind, /** #rrggbb. */ val color: String, /** Below zero for what's owed. */ val balance: Long)

    data class Goal(val name: String, val icon: String, val amount: Long, val monthly: Long, val saved: Long, val spends: Boolean)
}
