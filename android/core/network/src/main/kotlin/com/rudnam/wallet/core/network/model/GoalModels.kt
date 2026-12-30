package com.rudnam.wallet.core.network.model

import com.rudnam.wallet.core.model.Goal
import com.rudnam.wallet.core.model.GoalFollows
import com.rudnam.wallet.core.model.GoalInput
import com.rudnam.wallet.core.model.Plan
import com.rudnam.wallet.core.model.PlanSettings
import com.rudnam.wallet.core.model.Worth
import com.rudnam.wallet.core.model.WorthPoint
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

// GET /api/worth and /api/plan, and what goals and the plan take. Days are
// YYYY-MM-DD and months YYYY-MM, in the time zone asked for.

@Serializable
data class NetworkWorthPoint(val day: String, val value: Long)

@Serializable
data class NetworkWorth(val days: List<NetworkWorthPoint> = emptyList(), val months: List<NetworkWorthPoint> = emptyList())

@Serializable
data class NetworkDeposit(val id: Long, val amount: Long, val at: String)

@Serializable
data class NetworkGoal(
    val id: Long,
    val name: String,
    val icon: String = "",
    val amount: Long,
    val follows: String,
    @SerialName("account_id") val accountId: Long? = null,
    val monthly: Long = 0,
    @SerialName("add_day") val addDay: Int? = null,
    @SerialName("next_add") val nextAdd: String? = null,
    val spends: Boolean = false,
    @SerialName("done_at") val doneAt: String? = null,
    val saved: Long = 0,
    val ready: String? = null,
    @SerialName("worth_then") val worthThen: Long? = null,
    val deposits: List<NetworkDeposit> = emptyList(),
)

@Serializable
data class NetworkPlanSettings(
    val monthly: Long? = null,
    val usual: Long = 0,
    val growth: Int = 300,
    @SerialName("birth_year") val birthYear: Int? = null,
)

@Serializable
data class NetworkMonthPoint(val month: String, val value: Long)

@Serializable
data class NetworkPlan(
    val settings: NetworkPlanSettings = NetworkPlanSettings(),
    val goals: List<NetworkGoal> = emptyList(),
    val past: List<NetworkWorthPoint> = emptyList(),
    val ahead: List<NetworkMonthPoint> = emptyList(),
)

@Serializable
data class NetworkGoalInput(
    val name: String,
    val icon: String,
    val amount: Long,
    val follows: String,
    @SerialName("account_id") val accountId: Long?,
    val monthly: Long,
    @SerialName("add_day") val addDay: Int?,
    val spends: Boolean,
    val done: Boolean,
)

/** Null, or left out: the usual, and no age. */
@Serializable
data class NetworkPlanInput(
    val monthly: Long?,
    val growth: Int,
    @SerialName("birth_year") val birthYear: Int?,
)

@Serializable
data class NetworkDepositInput(val amount: Long)

fun GoalInput.asNetwork() = NetworkGoalInput(
    name = name,
    icon = icon,
    amount = amount,
    follows = follows.apiName,
    accountId = accountId.takeIf { follows == GoalFollows.Account },
    monthly = if (follows == GoalFollows.Worth) 0 else monthly,
    addDay = addDay.takeIf { follows == GoalFollows.SetAside },
    spends = spends && follows != GoalFollows.Worth,
    done = done,
)

fun NetworkGoal.asModel() = Goal(
    id = id,
    name = name,
    icon = icon,
    amount = amount,
    follows = GoalFollows.from(follows),
    accountId = accountId,
    monthly = monthly,
    addDay = addDay,
    nextAdd = nextAdd?.let(LocalDate::parse),
    spends = spends,
    doneAt = doneAt?.let(Instant::parse),
    saved = saved,
    ready = ready?.let(YearMonth::parse),
    worthThen = worthThen,
    deposits = deposits.map { Goal.Deposit(it.id, it.amount, Instant.parse(it.at)) },
)

fun NetworkWorthPoint.asModel() = WorthPoint(LocalDate.parse(day), value)

fun NetworkWorth.asModel() = Worth(days.map { it.asModel() }, months.map { it.asModel() })

fun NetworkPlan.asModel() = Plan(
    settings = PlanSettings(settings.monthly, settings.usual, settings.growth, settings.birthYear),
    goals = goals.map { it.asModel() },
    past = past.map { it.asModel() },
    ahead = ahead.map { Plan.Ahead(YearMonth.parse(it.month), it.value) },
)
