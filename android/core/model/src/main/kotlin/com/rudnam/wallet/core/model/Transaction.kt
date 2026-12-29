package com.rudnam.wallet.core.model

import java.time.Instant

enum class TransactionKind(val apiName: String) {
    Expense("expense"),
    Income("income"),
    Transfer("transfer"),
    ;

    companion object {
        fun fromApi(name: String): TransactionKind = entries.firstOrNull { it.apiName == name } ?: Expense
    }
}

enum class TransactionStatus(val apiName: String) {
    Confirmed("confirmed"),

    /** Made from an email or a notification, waiting for the user to check it. */
    Review("review"),
    ;

    companion object {
        fun fromApi(name: String): TransactionStatus = if (name == "review") Review else Confirmed
    }
}

enum class TransactionSource(val apiName: String) {
    Manual("manual"),
    Email("email"),
    Import("import"),
    Notification("notification"),
    ;

    companion object {
        fun fromApi(name: String): TransactionSource = entries.firstOrNull { it.apiName == name } ?: Manual
    }
}

/** A record: an expense, an income, or a transfer between the user's accounts. */
data class Transaction(
    val id: Long,
    val kind: TransactionKind,
    /** Minor units, never negative: the kind says which way it goes. */
    val amount: Long,
    val accountId: Long,
    val toAccountId: Long?,
    val categoryId: Long?,
    val occurredAt: Instant,
    val payee: String,
    val note: String,
    val status: TransactionStatus,
    val source: TransactionSource,
    /** What paid, as the email or notification named it (e.g. a card). */
    val sourceLabel: String,
    val duplicateOfId: Long?,
    val createdAt: Instant,
    /** The user's own labels, in the order they were added. */
    val tags: List<String>,
    /** Added on this phone without a connection, and not on the server yet (its id is below zero). */
    val pending: Pending? = null,
    /** While it waits for a check without a category: one to offer, from similar shops or a well-known one. */
    val suggestedCategoryId: Long? = null,
    /** The fund a transfer into an investment account bought, or one out of it sold. */
    val fundId: Long? = null,
    /** How many, once known; for a fund whose price is looked up. */
    val units: Long? = null,
    /** While it waits for a check: the categories it's most likely for, best first. */
    val guessedCategoryIds: List<Long> = emptyList(),
) {
    val confirmed: Boolean get() = status == TransactionStatus.Confirmed

    /** [sourceLabel] where it names what paid: an email that didn't say leaves its sender's address. */
    val paidWith: String? get() = sourceLabel.takeIf { it.isNotEmpty() && '@' !in it }

    /** The record's effect on the total: transfers move money between accounts and change nothing. */
    val signedAmount: Long
        get() = when {
            !confirmed || kind == TransactionKind.Transfer -> 0
            kind == TransactionKind.Income -> amount
            else -> -amount
        }
}

/** Adds what this record does to its accounts' balances, times [sign] (1, or -1 to take it away), to [change]. */
fun Transaction.addBalanceEffect(change: MutableMap<Long, Long>, sign: Long) {
    if (!confirmed) return
    when (kind) {
        TransactionKind.Expense -> change.merge(accountId, -sign * amount, Long::plus)
        TransactionKind.Income -> change.merge(accountId, sign * amount, Long::plus)
        TransactionKind.Transfer -> {
            change.merge(accountId, -sign * amount, Long::plus)
            toAccountId?.let { change.merge(it, sign * amount, Long::plus) }
        }
    }
}

/** What a budget has spent among these records: its category's confirmed spending, or all of it. */
fun Budget.spentIn(records: List<Transaction>, wallet: Wallet? = null): Long = records
    .filter { it.kind == TransactionKind.Expense && it.confirmed && RecordFilter(categoryId = categoryId).matches(it, wallet) }
    .sumOf { it.amount }

/** Confirmed spending among these records. */
fun List<Transaction>.spent(): Long =
    filter { it.kind == TransactionKind.Expense && it.confirmed }.sumOf { it.amount }

/** A record kept on the phone until the server has it. */
sealed interface Pending {
    /** Waiting for a connection. */
    data object Waiting : Pending

    /** The server refused it ([message] says why): it waits for the user to change or delete it. */
    data class Refused(val message: String) : Pending
}

/** A record as the user enters it: what's sent to add or change one (POST, PUT /api/transactions). */
data class RecordInput(
    val kind: TransactionKind,
    val amount: Long,
    val accountId: Long,
    val toAccountId: Long?,
    val categoryId: Long?,
    val occurredAt: java.time.Instant,
    val payee: String,
    val note: String,
    val status: TransactionStatus,
    val tags: List<String>,
    /** false: confirm without changing what the shop's category was learned as. null: learn it. */
    val remember: Boolean? = null,
    val fundId: Long? = null,
    val units: Long? = null,
) {
    /** The record as it would read, for showing one that isn't on the server yet. */
    fun asTransaction(id: Long, createdAt: java.time.Instant, pending: Pending?) = Transaction(
        id = id, kind = kind, amount = amount, accountId = accountId, toAccountId = toAccountId, categoryId = categoryId,
        occurredAt = occurredAt, payee = payee, note = note, status = status, source = TransactionSource.Manual,
        sourceLabel = "", duplicateOfId = null, createdAt = createdAt, tags = tags, pending = pending,
        fundId = fundId, units = units,
    )
}

/** The record as entered, to put it back (undo) or to start an edit from. */
fun Transaction.asInput(remember: Boolean? = null) = RecordInput(
    kind, amount, accountId, toAccountId, categoryId, occurredAt, payee, note, status, tags, remember, fundId, units,
)

/** A tag in use, and on how many records (GET /api/tags). */
data class Tag(val name: String, val count: Int)

/** What to show in Activity: a month, or every month when searching or looking at a tag. */
data class RecordFilter(
    val accountId: Long? = null,
    /** A category, or [NO_CATEGORY] for records without one. */
    val categoryId: Long? = null,
    val query: String = "",
    val tag: String = "",
) {
    /** A search or a tag looks through every month. */
    val everyMonth: Boolean get() = query.isNotBlank() || tag.isNotBlank()

    /** A main category takes in its subcategories' records, as the [wallet] has them. */
    fun matches(t: Transaction, wallet: Wallet? = null): Boolean =
        (accountId == null || t.accountId == accountId || t.toAccountId == accountId) &&
            inCategory(t, wallet) &&
            (tag.isBlank() || t.tags.any { it.equals(tag, ignoreCase = true) })

    private fun inCategory(t: Transaction, wallet: Wallet?): Boolean = when (categoryId) {
        null -> true
        NO_CATEGORY -> t.categoryId == null && t.kind != TransactionKind.Transfer
        else -> t.categoryId == categoryId || (t.categoryId != null && wallet?.category(t.categoryId)?.parentId == categoryId)
    }

    companion object {
        const val NO_CATEGORY = -1L
    }
}

/** One change to many records at once (POST /api/transactions/bulk). */
sealed interface BulkChange {
    val ids: List<Long>

    data class Delete(override val ids: List<Long>) : BulkChange

    /** null clears it; only records of the category's kind change, never transfers. */
    data class Categorize(override val ids: List<Long>, val categoryId: Long?) : BulkChange

    /** For a transfer, the account it comes from. */
    data class Move(override val ids: List<Long>, val accountId: Long) : BulkChange

    /** Records to review that are ready: a category, an amount, not a possible duplicate. */
    data class Confirm(override val ids: List<Long>) : BulkChange

    data class AddTag(override val ids: List<Long>, val tag: String) : BulkChange

    data class RemoveTag(override val ids: List<Long>, val tag: String) : BulkChange
}

/** How many records a [BulkChange] changed; the rest didn't fit it and stayed as they were. */
data class BulkResult(val changed: Int, val skipped: Int)
