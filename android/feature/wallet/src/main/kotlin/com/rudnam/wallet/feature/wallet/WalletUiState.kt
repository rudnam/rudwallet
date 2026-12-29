package com.rudnam.wallet.feature.wallet

import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.AppUpdate
import com.rudnam.wallet.core.model.Budget
import com.rudnam.wallet.core.model.Me
import com.rudnam.wallet.core.model.Plan
import com.rudnam.wallet.core.model.Stats
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.Upcoming
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.model.Worth
import com.rudnam.wallet.core.model.spent
import com.rudnam.wallet.core.model.spentIn
import java.time.YearMonth

sealed interface WalletUiState {
    data object Loading : WalletUiState

    /** Nothing on the phone yet, and the server couldn't be asked. */
    data object Unavailable : WalletUiState

    data class Ready(
        val wallet: Wallet,
        /** The accounts in use, in the user's order. */
        val accounts: List<Account>,
        val month: MonthSoFar,
        /** The latest six of this month's records, those to check left out. */
        val latest: List<Transaction>,
        val setup: SetupChecklist?,
        val update: AppUpdate?,
        val refreshing: Boolean,
        /** Who's signed in: an address still to confirm says so. */
        val me: Me? = null,
        val confirmation: Confirmation = Confirmation.Idle,
        /** Notifications were read before, and Android's notification access is now off: payments aren't being recorded. */
        val notificationAccessLost: Boolean = false,
        /** What's expected (one-offs and recurring payments), of which Home shows the next three; null until the server answers. */
        val upcoming: Upcoming? = null,
        /** Net worth over time; null until the server first answers. */
        val worth: Worth? = null,
        /** The goals, of which Home shows the next; likewise. */
        val plan: Plan? = null,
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

/** This month so far, against the overall budget (the one with no category) if there is one. */
data class MonthSoFar(
    val month: YearMonth,
    val spent: Long,
    /** What the overall budget still leaves, negative once it's over; null without one. */
    val left: Long?,
    /** What was spent in each of the last six months, this one last. */
    val lastMonths: List<Long>,
)

/** [before] has the stats of the last six months, if they're known. */
fun monthSoFar(records: List<Transaction>, budgets: List<Budget>, month: YearMonth, before: Stats? = null): MonthSoFar {
    val overall = budgets.firstOrNull { it.categoryId == null }
    val spent = records.spent()
    val byMonth = before?.days.orEmpty().groupBy({ YearMonth.from(it.day) }, { it.spent })
    val earlier = (MONTHS_SHOWN - 1L downTo 1L).map { byMonth[month.minusMonths(it)]?.sum() ?: 0L }
    return MonthSoFar(month, spent, overall?.let { it.amount - it.spentIn(records) }, earlier + spent)
}

internal const val MONTHS_SHOWN = 6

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
