package com.rudnam.wallet.core.network.model

import com.rudnam.wallet.core.model.Again
import com.rudnam.wallet.core.model.GoalPart
import com.rudnam.wallet.core.model.MonthEnd
import com.rudnam.wallet.core.model.Payday
import com.rudnam.wallet.core.model.PaymentAsk
import com.rudnam.wallet.core.model.Shop
import com.rudnam.wallet.core.model.Start
import com.rudnam.wallet.core.model.TransactionKind
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Payday, the month's end and the start (internal/moments), and what the
// user does at a shop (internal/wallet, shops.go).

@Serializable
data class NetworkPaydayAnswer(val payday: NetworkPayday? = null)

@Serializable
data class NetworkPayday(
    @SerialName("transaction_id") val transactionId: Long,
    val payee: String = "",
    val amount: Long,
    val date: String,
    val until: String,
    val shared: Boolean = false,
    val ask: Boolean = false,
    val follow: Boolean = false,
    val bills: Bills = Bills(),
    val goals: List<Share> = emptyList(),
    val left: Long = 0,
    val moved: Long = 0,
) {
    @Serializable
    data class Bills(val count: Int = 0, val total: Long = 0)

    @Serializable
    data class Share(val id: Long, val amount: Long = 0, val put: Long = 0, val needs: Long = 0)
}

@Serializable
data class NetworkGoalPart(val id: Long, val amount: Long)

@Serializable
data class NetworkPaydayShare(@SerialName("transaction_id") val transactionId: Long, val goals: List<NetworkGoalPart>)

@Serializable
data class NetworkMonthEndAnswer(@SerialName("month_end") val monthEnd: NetworkMonthEnd? = null)

@Serializable
data class NetworkMonthEnd(
    val month: String,
    val income: Long = 0,
    val spent: Long = 0,
    @SerialName("set_aside") val setAside: Long = 0,
    @SerialName("left_over") val leftOver: Long = 0,
    val changed: List<Changed> = emptyList(),
    @SerialName("goal_id") val goalId: Long? = null,
) {
    @Serializable
    data class Changed(@SerialName("category_id") val categoryId: Long, val spent: Long = 0, val usual: Long = 0)
}

@Serializable
data class NetworkMonthClose(val month: String, val goal: NetworkGoalPart? = null)

@Serializable
data class NetworkAgainList(val again: List<NetworkAgain> = emptyList())

@Serializable
data class NetworkAgain(
    val kind: String,
    val payee: String = "",
    val amount: Long,
    @SerialName("account_id") val accountId: Long,
    @SerialName("category_id") val categoryId: Long,
)

@Serializable
data class NetworkShop(
    val payee: String,
    val records: Int = 0,
    val months: List<Month> = emptyList(),
    val latest: List<NetworkTransaction> = emptyList(),
    val categories: List<InCategory> = emptyList(),
) {
    @Serializable
    data class Month(val month: String, val amount: Long = 0, val count: Int = 0)

    @Serializable
    data class InCategory(@SerialName("category_id") val categoryId: Long? = null, val count: Int = 0)
}

@Serializable
data class NetworkShopCategory(val payee: String, @SerialName("category_id") val categoryId: Long)

@Serializable
data class NetworkChanged(val changed: Int = 0)

@Serializable
data class NetworkCategoryId(@SerialName("category_id") val categoryId: Long)

/** A payment that waits for a category (the answer to sending its notification). */
@Serializable
data class NetworkAsk(
    @SerialName("transaction_id") val transactionId: Long,
    val payee: String = "",
    val kind: String = "expense",
    val amount: Long = 0,
    @SerialName("account_id") val accountId: Long = 0,
    @SerialName("category_ids") val categoryIds: List<Long> = emptyList(),
)

@Serializable
data class NetworkStart(val currency: String, val accounts: List<Account>, val goal: Goal?) {
    @Serializable
    data class Account(val name: String, val kind: String, val color: String, val balance: Long)

    @Serializable
    data class Goal(val name: String, val icon: String, val amount: Long, val monthly: Long, val saved: Long, val spends: Boolean)
}

fun NetworkPayday.asModel() = Payday(
    transactionId = transactionId,
    payee = payee,
    amount = amount,
    date = LocalDate.parse(date),
    until = LocalDate.parse(until),
    shared = shared,
    ask = ask,
    follow = follow,
    billCount = bills.count,
    billTotal = bills.total,
    goals = goals.map { Payday.Share(it.id, it.amount, it.put, it.needs) },
    left = left,
    moved = moved,
)

fun GoalPart.asNetwork() = NetworkGoalPart(goalId, amount)

fun NetworkMonthEnd.asModel() = MonthEnd(
    month = YearMonth.parse(month),
    income = income,
    spent = spent,
    setAside = setAside,
    leftOver = leftOver,
    changed = changed.map { MonthEnd.Changed(it.categoryId, it.spent, it.usual) },
    goalId = goalId,
)

fun NetworkAgain.asModel() = Again(TransactionKind.fromApi(kind), payee, amount, accountId, categoryId)

fun NetworkShop.asModel() = Shop(
    payee = payee,
    records = records,
    months = months.map { Shop.Month(YearMonth.parse(it.month), it.amount, it.count) },
    latest = latest.map { it.asModel() },
    categories = categories.associate { it.categoryId to it.count },
)

fun NetworkAsk.asModel() = PaymentAsk(transactionId, payee, TransactionKind.fromApi(kind), amount, accountId, categoryIds)

fun Start.asNetwork() = NetworkStart(
    currency = currency,
    accounts = accounts.map { NetworkStart.Account(it.name, it.kind.apiName, it.color, it.balance) },
    goal = goal?.let { NetworkStart.Goal(it.name, it.icon, it.amount, it.monthly, it.saved, it.spends) },
)
