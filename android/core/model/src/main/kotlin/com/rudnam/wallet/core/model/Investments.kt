package com.rudnam.wallet.core.model

import java.time.LocalDate

/** What an investment account holds: one whose price is looked up ([code]), or one worth what the user says. */
data class Fund(
    val id: Long,
    val accountId: Long,
    val name: String,
    /** What its price is looked up by; empty for one whose value the user gives. */
    val code: String,
    val value: Long,
    /** What was paid for it, less what it was sold for. */
    val putIn: Long,
    /** How many are held; null without a code. */
    val units: Long?,
    /** Held before the records begin; below zero, how much less is held than they say. */
    val openingUnits: Long = 0,
    val openingCost: Long = 0,
) {
    val priced: Boolean get() = code.isNotEmpty()
}

/** A fund found by name, whose price can be looked up. */
data class MarketFund(val code: String, val name: String)

/** A fund as saved (POST /api/accounts/{id}/funds, PUT /api/funds/{id}). */
data class FundInput(
    val name: String,
    val code: String,
    val openingUnits: Long,
    val openingCost: Long,
    /** What a new one without a code is worth now, if not what was paid. */
    val value: Long? = null,
)

/** What an investment account was worth at the end of a day, and what had been put in by then. */
data class ValuePoint(val day: LocalDate, val value: Long, val putIn: Long)

/** What an investment account is worth, and was. */
data class Investments(
    val value: Long,
    val putIn: Long,
    val gain: Long,
    val funds: List<Fund>,
    /** Oldest first; the last is today. */
    val history: List<ValuePoint>,
)

/** Reads units as typed ("2,251", "2251口"); null if it isn't a whole number. */
fun parseUnits(text: String): Long? = parseAmount(text.trim().removeSuffix("口"), 0)?.takeIf { it >= 0 }

/** Units as they'd be typed: 2251 → "2,251". */
fun unitsInput(units: Long): String = grouped(units.toString())

/** Why a fund as typed can't be saved. */
enum class FundProblem { NoAmount, BadUnits, NoCost, NoUnits, NoName }

/** A fund as typed, checked: ready to save (with [value], what it's worth now, if that's to be told apart), or not. */
sealed interface FundDraft {
    data class Ready(val input: FundInput, val value: Long? = null) : FundDraft

    data class Wrong(val problem: FundProblem) : FundDraft
}

/** A fund being added: [units] held for one whose price is looked up, else what it's [worth]; each may be left empty. */
fun newFund(fund: MarketFund, units: String, worth: String, putIn: String, exponent: Int): FundDraft {
    val priced = fund.code.isNotEmpty()
    val cost = if (putIn.isBlank()) 0 else parseAmount(putIn, exponent) ?: return FundDraft.Wrong(FundProblem.NoAmount)
    val value = if (priced || worth.isBlank()) null else parseAmount(worth, exponent) ?: return FundDraft.Wrong(FundProblem.NoAmount)
    val held = if (!priced || units.isBlank()) 0 else parseUnits(units) ?: return FundDraft.Wrong(FundProblem.BadUnits)
    // One without the other would read as all gain, or all loss.
    if (held > 0 && cost == 0L) return FundDraft.Wrong(FundProblem.NoCost)
    if (priced && cost > 0 && held == 0L) return FundDraft.Wrong(FundProblem.NoUnits)
    return FundDraft.Ready(FundInput(fund.name, fund.code, held, cost, value))
}

/** What the fields of a fund being changed show at first. */
data class FundFields(val name: String, val worth: String, val units: String, val putIn: String)

fun Fund.fields(exponent: Int) = FundFields(
    name = name,
    worth = grouped(amountInput(value, exponent)),
    units = unitsInput(units ?: 0),
    // Sold for more than it cost: nothing left of what was paid.
    putIn = if (putIn > 0) grouped(amountInput(putIn, exponent)) else "",
)

/** This fund changed to [typed]: what's held and what was paid move what the records started from. */
fun Fund.changed(typed: FundFields, exponent: Int): FundDraft {
    val shown = fields(exponent)
    val name = typed.name.trim().ifEmpty { return FundDraft.Wrong(FundProblem.NoName) }
    val cost = if (typed.putIn.isBlank()) 0 else parseAmount(typed.putIn, exponent) ?: return FundDraft.Wrong(FundProblem.NoAmount)
    val worth = if (priced) null else parseAmount(typed.worth, exponent) ?: return FundDraft.Wrong(FundProblem.NoAmount)
    val held = parseUnits(typed.units.ifBlank { "0" }) ?: return FundDraft.Wrong(FundProblem.BadUnits)
    return FundDraft.Ready(
        FundInput(
            name = name,
            code = code,
            openingUnits = openingUnits + if (priced && typed.units != shown.units) held - (units ?: 0) else 0,
            openingCost = openingCost + if (typed.putIn != shown.putIn) cost - putIn else 0,
        ),
        value = worth.takeIf { typed.worth != shown.worth },
    )
}
