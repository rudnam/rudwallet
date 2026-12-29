package com.rudnam.wallet.feature.start

import androidx.annotation.StringRes
import com.rudnam.wallet.core.model.AccountKind
import com.rudnam.wallet.core.model.Investments
import com.rudnam.wallet.core.ui.MoneyScale
import kotlin.math.ceil

/**
 * What people save for first, and what it tends to cost (the website's goals.ts).
 * [dollars]: round amounts to start from. [months]: about how long people take over
 * it, where the plan starts. [spends]: reached, the money is spent (a car), not kept (a rainy day).
 */
internal enum class GoalKind(@StringRes val label: Int, val icon: String, @StringRes val title: Int, val dollars: List<Long>, val months: Int, val spends: Boolean) {
    Car(R.string.feature_start_car, "car", R.string.feature_start_your_car, listOf(5_000, 10_000, 20_000), 12, true),
    Trip(R.string.feature_start_trip, "travel", R.string.feature_start_your_trip, listOf(500, 1_000, 3_000), 8, true),
    Home(R.string.feature_start_home, "home", R.string.feature_start_your_home, listOf(30_000, 50_000, 100_000), 60, true),
    Emergencies(R.string.feature_start_emergencies, "umbrella", R.string.feature_start_your_net, listOf(1_000, 3_000, 5_000), 12, false),
    Retirement(R.string.feature_start_retirement, "growth", R.string.feature_start_your_retirement, listOf(100_000, 200_000, 500_000), 240, false),

    /** Anything else, with a name of the user's own. */
    Other(R.string.feature_start_other, "pencil", R.string.feature_start_your_other, listOf(500, 1_000, 5_000), 12, true),
    ;

    /** Those amounts in a currency's smallest unit. */
    fun amounts(currency: String, exponent: Int): List<Long> = dollars.map { it * (perDollar[currency] ?: 1) * tenTo(exponent) }

    /** How far the slider goes for a goal of this much. */
    fun scale(amount: Long): MoneyScale = MoneyScale.reaching(amount.toDouble() / months * 2.5)

    /** A round amount a month that gets there in about as long as people take. */
    fun usual(left: Long): Long {
        val step = scale(left).step
        return maxOf(step, ceil(left.toDouble() / months / step).toLong() * step)
    }
}

/** Where money tends to be. A credit card's is what's owed. */
internal enum class Place(@StringRes val label: Int, val kind: AccountKind, val only: String? = null, val owed: Boolean = false) {
    Bank(R.string.feature_start_bank, AccountKind.Bank),
    PayPay(R.string.feature_start_paypay, AccountKind.EMoney, only = "JPY"),
    Cash(R.string.feature_start_cash, AccountKind.Cash),
    Card(R.string.feature_start_card, AccountKind.CreditCard, owed = true),
    Investments(R.string.feature_start_investments, AccountKind.Investment),
    ;

    companion object {
        fun of(currency: String): List<Place> = entries.filter { it.only == null || it.only == currency }
    }
}

private fun tenTo(exponent: Int): Long = (1..exponent).fold(1L) { ten, _ -> ten * 10 }

/** About how many of a currency make a dollar, in round figures; ones not here are near enough. */
private val perDollar = mapOf(
    "JPY" to 100, "KRW" to 1_000, "IDR" to 10_000, "VND" to 20_000, "PHP" to 50, "INR" to 100, "THB" to 20, "TWD" to 20, "CNY" to 5, "HKD" to 5,
    "MXN" to 20, "BRL" to 5, "ZAR" to 20, "TRY" to 50, "RUB" to 100, "HUF" to 500, "CZK" to 20, "SEK" to 10, "NOK" to 10, "DKK" to 5, "PLN" to 5,
    "CLP" to 1_000, "COP" to 5_000, "ARS" to 1_000, "EGP" to 50, "PKR" to 200, "BDT" to 100, "LKR" to 200, "NGN" to 1_000, "KES" to 100,
    "UAH" to 50, "KZT" to 500, "ISK" to 100, "MYR" to 5, "AED" to 5, "SAR" to 5, "ILS" to 5,
)
