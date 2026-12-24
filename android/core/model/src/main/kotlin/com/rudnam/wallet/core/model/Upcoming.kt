package com.rudnam.wallet.core.model

import java.time.LocalDate

/** The record an upcoming payment will be. */
enum class UpcomingKind(val apiName: String) {
    /** Between the user's accounts: a card's bill paid from the bank. */
    Transfer("transfer"),
    Expense("expense"),
    Income("income"),
    ;

    companion object {
        fun from(apiName: String) = entries.firstOrNull { it.apiName == apiName } ?: Expense
    }
}

/** A payment expected once, such as this month's card bill (POST and PUT /api/upcoming). */
data class OneOffInput(
    /** Empty for a transfer: the server names it after the account it goes to. */
    val name: String,
    val kind: UpcomingKind,
    val amount: Long,
    val dueDate: LocalDate,
    /** Where it's paid from (income: into). */
    val accountId: Long,
    /** A transfer's other account. */
    val toAccountId: Long?,
    val categoryId: Long?,
    val note: String,
)

enum class UpcomingStatus { Due, Late, Paid }

/** One upcoming payment: a one-off, or a recurring payment's next. */
data class UpcomingItem(
    val id: Long,
    /** True for a one-off; false for a recurring payment, whose [id] it is. */
    val oneOff: Boolean,
    val name: String,
    val kind: UpcomingKind,
    /** How often a recurring one comes back; 0 for a one-off. */
    val months: Int,
    val amount: Long,
    val dueDate: LocalDate,
    val accountId: Long?,
    val toAccountId: Long?,
    val categoryId: Long?,
    val note: String,
    val status: UpcomingStatus,
    /** The account's balance once this and everything before it is paid. */
    val balanceAfter: Long?,
    /** That balance is below zero, in an account that isn't a card. */
    val short: Boolean,
) {
    val input: OneOffInput get() = OneOffInput(name, kind, amount, dueDate, accountId ?: 0, toAccountId, categoryId, note)
}

/** What goes out in the next two weeks: the Wallet's one line. */
data class UpcomingSoon(val count: Int, val total: Long, val until: LocalDate?, val short: Boolean, val shortAccountId: Long?) {
    /** Whether the Wallet says anything about it. */
    val worthALine: Boolean get() = count > 0 || short
}

data class Upcoming(val items: List<UpcomingItem>, val soon: UpcomingSoon)
