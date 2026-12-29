package com.rudnam.wallet.feature.record

import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.AccountKind
import com.rudnam.wallet.core.model.Fund
import com.rudnam.wallet.core.model.RecordInput
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.TransactionStatus
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.model.parseUnits
import com.rudnam.wallet.core.model.unitsInput
import com.rudnam.wallet.core.ui.typedAmount
import com.rudnam.wallet.core.ui.typedMinor
import java.time.Instant

/** The most tags a record has, and the longest one (maxTags, maxTag in internal/wallet). */
const val MAX_TAGS = 10
const val MAX_TAG = 30

/** What's in the sheet as the user fills it in. */
data class RecordForm(
    val kind: TransactionKind = TransactionKind.Expense,
    /** As shown: digits with thousands marked, e.g. "12,000" or "12.5". */
    val amount: String = "",
    val categoryId: Long? = null,
    val accountId: Long = 0,
    val toAccountId: Long = 0,
    val occurredAt: Instant,
    val payee: String = "",
    val note: String = "",
    val tags: List<String> = emptyList(),
    /** The fund a transfer buys or sells, once [fundChosen]; until then, the usual one ([fund]). */
    val fundId: Long? = null,
    val fundChosen: Boolean = false,
    /** How many, as typed. */
    val units: String = "",
) {
    /** The investment account this transfer is into, or out of. */
    fun invested(wallet: Wallet): Account? =
        if (kind != TransactionKind.Transfer) null else listOf(toAccountId, accountId).firstNotNullOfOrNull { id -> wallet.account(id)?.takeIf { it.kind == AccountKind.Investment } }

    /** The fund it buys or sells: the one chosen, or the one last [bought] there, or the only one. */
    fun fund(wallet: Wallet, bought: Map<Long, Long>): Fund? {
        val account = invested(wallet) ?: return null
        val funds = wallet.fundsIn(account.id)
        return if (fundChosen) funds.firstOrNull { it.id == fundId } else funds.firstOrNull { it.id == bought[account.id] } ?: funds.singleOrNull()
    }

    /** Whether the units typed can't be read; a fund without a price to look up has none. */
    fun badUnits(fund: Fund?): Boolean = fund?.priced == true && units.isNotBlank() && minorUnits(fund) == null

    private fun minorUnits(fund: Fund?): Long? = if (fund?.priced == true) parseUnits(units)?.takeIf { it > 0 } else null

    /** Paid from another account; choosing the other side's of a transfer swaps them. */
    fun from(id: Long) = copy(accountId = id, toAccountId = if (id == toAccountId) accountId else toAccountId)

    fun to(id: Long) = copy(toAccountId = id, accountId = if (id == accountId) toAccountId else accountId)

    /** The amount in minor units, or null if there's none (or it isn't one). */
    fun minorAmount(exponent: Int): Long? = typedMinor(amount, exponent)

    /** What's sent to save it. [record]: the record being changed, if it is one; [fund]: what [fund] says. */
    fun toInput(exponent: Int, record: Transaction?, fund: Fund? = null): RecordInput? {
        val minor = minorAmount(exponent)?.takeIf { it > 0 } ?: return null
        return RecordInput(
            kind = kind,
            amount = minor,
            accountId = accountId,
            toAccountId = if (kind == TransactionKind.Transfer) toAccountId else null,
            categoryId = if (kind == TransactionKind.Transfer) null else categoryId,
            occurredAt = occurredAt,
            payee = if (kind == TransactionKind.Transfer) "" else payee.trim(),
            note = note.trim(),
            // Saving a record to review confirms it.
            status = TransactionStatus.Confirmed,
            tags = tags,
            remember = null,
            fundId = fund?.id,
            units = minorUnits(fund),
        ).let { input ->
            // An untouched date keeps its seconds, so it isn't a change.
            if (record != null && record.occurredAt.epochSecond / 60 == occurredAt.epochSecond / 60) input.copy(occurredAt = record.occurredAt) else input
        }
    }

    companion object {
        fun from(record: Transaction, exponent: Int) = RecordForm(
            kind = record.kind,
            amount = typedAmount(record.amount, exponent),
            categoryId = record.categoryId,
            accountId = record.accountId,
            toAccountId = record.toAccountId ?: 0,
            occurredAt = record.occurredAt,
            payee = record.payee,
            note = record.note,
            tags = record.tags,
            fundId = record.fundId,
            fundChosen = true,
            units = record.units?.let(::unitsInput).orEmpty(),
        )
    }
}

/** Tidies a tag as typed: no "#" in front, single spaces, and adds it unless it's there already (ignoring case). */
fun addTag(tags: List<String>, text: String): List<String> {
    val tag = text.trim().trimStart('#', '＃').trim().replace(Regex("\\s+"), " ").take(MAX_TAG)
    if (tag.isEmpty() || tags.size >= MAX_TAGS || tags.any { it.equals(tag, ignoreCase = true) }) return tags
    return tags + tag
}

/** A field an edit changes, before and after, for "Save changes?". */
data class Change(val field: Field, val before: Value, val after: Value) {
    enum class Field { Type, Amount, Category, Payee, FromWhom, Account, From, To, Fund, Units, Date, Note, Tags }

    sealed interface Value {
        data class Kind(val kind: TransactionKind) : Value
        data class Money(val amount: Long) : Value
        data class Category(val id: Long?) : Value
        data class Account(val id: Long?) : Value
        data class Fund(val id: Long?) : Value
        data class Units(val units: Long?) : Value
        data class Text(val text: String) : Value
        data class Time(val at: Instant) : Value
        data class Tags(val tags: List<String>) : Value
    }
}

/** The fields an edit changes, in the order the sheet shows them. */
fun describeChanges(before: Transaction, after: RecordInput): List<Change> {
    val transfer = before.kind == TransactionKind.Transfer || after.kind == TransactionKind.Transfer
    val fields = listOf(
        Change(Change.Field.Type, Change.Value.Kind(before.kind), Change.Value.Kind(after.kind)),
        Change(Change.Field.Amount, Change.Value.Money(before.amount), Change.Value.Money(after.amount)),
        Change(Change.Field.Category, Change.Value.Category(before.categoryId), Change.Value.Category(after.categoryId)),
        Change(if (transfer) Change.Field.From else Change.Field.Account, Change.Value.Account(before.accountId), Change.Value.Account(after.accountId)),
        Change(Change.Field.To, Change.Value.Account(before.toAccountId), Change.Value.Account(after.toAccountId)),
        Change(Change.Field.Fund, Change.Value.Fund(before.fundId), Change.Value.Fund(after.fundId)),
        Change(Change.Field.Units, Change.Value.Units(before.units), Change.Value.Units(after.units)),
        Change(Change.Field.Date, Change.Value.Time(before.occurredAt), Change.Value.Time(after.occurredAt)),
        Change(Change.Field.Note, Change.Value.Text(before.note), Change.Value.Text(after.note)),
        Change(if (after.kind == TransactionKind.Income) Change.Field.FromWhom else Change.Field.Payee, Change.Value.Text(before.payee), Change.Value.Text(after.payee)),
        Change(Change.Field.Tags, Change.Value.Tags(before.tags), Change.Value.Tags(after.tags)),
    )
    return fields.filter { it.before != it.after }
}
