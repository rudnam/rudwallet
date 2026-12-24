package com.rudnam.wallet.core.network.model

import com.rudnam.wallet.core.model.OneOffInput
import com.rudnam.wallet.core.model.Upcoming
import com.rudnam.wallet.core.model.UpcomingItem
import com.rudnam.wallet.core.model.UpcomingKind
import com.rudnam.wallet.core.model.UpcomingSoon
import com.rudnam.wallet.core.model.UpcomingStatus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDate

// GET /api/upcoming and what POST and PUT take. Dates are YYYY-MM-DD in the
// time zone asked for.

@Serializable
data class NetworkOneOffInput(
    val name: String,
    val kind: String,
    val amount: Long,
    @SerialName("due_date") val dueDate: String,
    @SerialName("account_id") val accountId: Long,
    @SerialName("to_account_id") val toAccountId: Long?,
    @SerialName("category_id") val categoryId: Long?,
    val note: String,
)

@Serializable
data class NetworkUpcomingItem(
    val id: Long,
    val type: String,
    val name: String,
    val kind: String,
    val months: Int = 0,
    val amount: Long,
    @SerialName("due_date") val dueDate: String,
    @SerialName("account_id") val accountId: Long? = null,
    @SerialName("to_account_id") val toAccountId: Long? = null,
    @SerialName("category_id") val categoryId: Long? = null,
    val note: String = "",
    val status: String = "due",
    @SerialName("balance_after") val balanceAfter: Long? = null,
    val short: Boolean = false,
)

@Serializable
data class NetworkUpcomingSoon(
    val count: Int = 0,
    val total: Long = 0,
    val until: String? = null,
    val short: Boolean = false,
    @SerialName("short_account_id") val shortAccountId: Long? = null,
)

@Serializable
data class NetworkUpcoming(val upcoming: List<NetworkUpcomingItem> = emptyList(), val soon: NetworkUpcomingSoon = NetworkUpcomingSoon())

fun OneOffInput.asNetwork() = NetworkOneOffInput(
    name = name,
    kind = kind.apiName,
    amount = amount,
    dueDate = dueDate.toString(),
    accountId = accountId,
    toAccountId = toAccountId.takeIf { kind == UpcomingKind.Transfer },
    categoryId = categoryId.takeIf { kind != UpcomingKind.Transfer },
    note = note,
)

fun NetworkUpcoming.asModel() = Upcoming(
    items = upcoming.map {
        UpcomingItem(
            id = it.id,
            oneOff = it.type == "one_off",
            name = it.name,
            kind = UpcomingKind.from(it.kind),
            months = it.months,
            amount = it.amount,
            dueDate = LocalDate.parse(it.dueDate),
            accountId = it.accountId,
            toAccountId = it.toAccountId,
            categoryId = it.categoryId,
            note = it.note,
            status = when (it.status) {
                "paid" -> UpcomingStatus.Paid
                "late" -> UpcomingStatus.Late
                else -> UpcomingStatus.Due
            },
            balanceAfter = it.balanceAfter,
            short = it.short,
        )
    },
    soon = UpcomingSoon(soon.count, soon.total, soon.until?.let(LocalDate::parse), soon.short, soon.shortAccountId),
)
