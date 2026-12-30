package com.rudnam.wallet.feature.wallet

import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.AppUpdate
import com.rudnam.wallet.core.model.Budget
import com.rudnam.wallet.core.model.Me
import com.rudnam.wallet.core.model.MonthEnd
import com.rudnam.wallet.core.model.Payday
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
        /** The last pay, to share out or follow. */
        val payday: Payday? = null,
        /** The month that just ended, until it's been looked at. */
        val monthEnd: MonthEnd? = null,
        /** Group accounts by type as coloured cards on Home. */
        val accountsByType: Boolean = false,
    ) : WalletUiState {
        /** What to step in with, one at a time: the pay first, for what's left of the month depends on it. */
        val moment: Moment?
            get() = when {
                payday?.ask == true && plan != null -> Moment.Pay(payday)
                monthEnd != null -> Moment.Month(monthEnd)
                else -> null
            }

        /** What's left of the pay, once it's been shared out. */
        val following: Payday? get() = payday?.takeIf { it.follow && !it.ask && plan != null }
    }
}

sealed interface Moment {
    data class Pay(val payday: Payday) : Moment
    data class Month(val month: MonthEnd) : Moment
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
