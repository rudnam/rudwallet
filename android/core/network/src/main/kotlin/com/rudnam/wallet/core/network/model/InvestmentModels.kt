package com.rudnam.wallet.core.network.model

import com.rudnam.wallet.core.model.Fund
import com.rudnam.wallet.core.model.FundInput
import com.rudnam.wallet.core.model.Investments
import com.rudnam.wallet.core.model.MarketFund
import com.rudnam.wallet.core.model.ValuePoint
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDate

// Investment accounts and their funds, as internal/wallet writes them (investments.go).

@Serializable
data class NetworkFund(
    val id: Long,
    @SerialName("account_id") val accountId: Long,
    val name: String,
    val code: String = "",
    val value: Long = 0,
    @SerialName("put_in") val putIn: Long = 0,
    val units: Long? = null,
    @SerialName("opening_units") val openingUnits: Long = 0,
    @SerialName("opening_cost") val openingCost: Long = 0,
)

@Serializable
data class NetworkFundInput(
    val name: String,
    val code: String,
    @SerialName("opening_units") val openingUnits: Long,
    @SerialName("opening_cost") val openingCost: Long,
    val value: Long? = null,
)

@Serializable
data class NetworkFundValue(val value: Long)

@Serializable
data class NetworkMarketFund(val code: String, val name: String)

@Serializable
data class NetworkValuePoint(val day: String, val value: Long, @SerialName("put_in") val putIn: Long)

@Serializable
data class NetworkInvestments(
    val value: Long = 0,
    @SerialName("put_in") val putIn: Long = 0,
    val gain: Long = 0,
    val funds: List<NetworkFund> = emptyList(),
    val history: List<NetworkValuePoint> = emptyList(),
)

fun NetworkFund.asModel() = Fund(id, accountId, name, code, value, putIn, units, openingUnits, openingCost)

fun FundInput.asNetwork() = NetworkFundInput(name, code, openingUnits, openingCost, value)

fun NetworkMarketFund.asModel() = MarketFund(code, name)

fun NetworkInvestments.asModel() = Investments(value, putIn, gain, funds.map { it.asModel() }, history.map { ValuePoint(LocalDate.parse(it.day), it.value, it.putIn) })
