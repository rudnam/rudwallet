package com.rudnam.wallet.feature.wallet

import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.AppUpdate
import com.rudnam.wallet.core.model.Budget
import com.rudnam.wallet.core.model.Me
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.Upcoming
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.model.spent
import com.rudnam.wallet.core.model.spentIn
import java.time.LocalDate
import java.time.YearMonth

sealed interface WalletUiState {
    data object Loading : WalletUiState

    /** Nothing on the phone yet, and the server couldn't be asked. */
    data object Unavailable : WalletUiState

    data class Ready(
        val wallet: Wallet,
        /** The accounts in use, the front card first. */
        val accounts: List<Account>,
        val month: MonthSoFar,
        /** The latest five of this month's records. */
        val latest: List<Transaction>,
        val setup: SetupChecklist?,
        val update: AppUpdate?,
        val refreshing: Boolean,
        /** Who's signed in: a demo, or an address still to confirm, says so. */
        val me: Me? = null,
        val confirmation: Confirmation = Confirmation.Idle,
        /** Notifications were read before, and Android's notification access is now off: payments aren't being recorded. */
        val notificationAccessLost: Boolean = false,
        /** What's expected (one-offs and recurring payments), of which Home shows the next two; null until the server answers. */
        val upcoming: Upcoming? = null,
    ) : WalletUiState
}

/** Sending the link to confirm the address again. */
sealed interface Confirmation {
    data object Idle : Confirmation
    data object Sending : Confirmation
    data object Sent : Confirmation

    /** The server's reason, or empty for offline. */
    data class Failed(val message: String) : Confirmation
}

/**
 * This month so far: what's spent and, against the overall budget (the one with no category)
 * if there is one, how much of it is used and how far through the month it is.
 */
data class MonthSoFar(
    val month: YearMonth,
    val today: LocalDate,
    val spent: Long,
    /** The overall budget's limit; null without one. */
    val budget: Long?,
    /** What counts towards it. */
    val used: Long,
) {
    /** Today included. */
    val daysLeft: Int get() = (month.lengthOfMonth() - today.dayOfMonth + 1).coerceAtLeast(1)

    /** How much of the month has passed, today included, from 0 to 1. */
    val gone: Float get() = today.dayOfMonth.toFloat() / month.lengthOfMonth()

    /** What's spent past the budget; 0 within it. */
    val over: Long get() = (used - (budget ?: used)).coerceAtLeast(0)

    /** What can still be spent each day to stay within the budget. */
    val perDay: Long get() = Math.floorDiv((budget ?: used) - used, daysLeft.toLong())
}

fun monthSoFar(records: List<Transaction>, budgets: List<Budget>, month: YearMonth, today: LocalDate): MonthSoFar {
    val overall = budgets.firstOrNull { it.categoryId == null }
    return MonthSoFar(month, today, records.spent(), overall?.amount, overall?.spentIn(records) ?: 0)
}

/** The first things a new user does, ticked off as they go, until done or put away. */
data class SetupChecklist(
    val accountsAdded: Boolean,
    val notificationsOn: Boolean,
    val budgetSet: Boolean,
    /** Before the first record: the currency can still change, and history can be imported. */
    val noRecordsYet: Boolean,
) {
    val done: Int get() = listOf(accountsAdded, notificationsOn, budgetSet).count { it }
    val total: Int get() = 3
}
