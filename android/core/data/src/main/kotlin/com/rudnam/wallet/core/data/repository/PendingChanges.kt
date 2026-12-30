package com.rudnam.wallet.core.data.repository

import com.rudnam.wallet.core.common.Dispatcher
import com.rudnam.wallet.core.common.WalletDispatchers
import com.rudnam.wallet.core.data.sync.OutboxScheduler
import com.rudnam.wallet.core.database.dao.ChangeDao
import com.rudnam.wallet.core.database.dao.TransactionDao
import com.rudnam.wallet.core.database.model.ChangeEntity
import com.rudnam.wallet.core.database.model.asModel
import com.rudnam.wallet.core.model.BulkChange
import com.rudnam.wallet.core.model.Pending
import com.rudnam.wallet.core.model.RecordInput
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.TransactionSource
import com.rudnam.wallet.core.model.TransactionStatus
import com.rudnam.wallet.core.model.addBalanceEffect
import com.rudnam.wallet.core.network.model.NetworkBulkChange
import com.rudnam.wallet.core.network.model.NetworkRecordInput
import com.rudnam.wallet.core.network.model.asNetwork
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A record as it stood before or after a change made on the phone, kept with the change. */
@Serializable
internal data class Snapshot(
    val id: Long,
    val kind: String,
    val amount: Long,
    val accountId: Long,
    val toAccountId: Long? = null,
    val categoryId: Long? = null,
    val occurredAt: String,
    val payee: String = "",
    val note: String = "",
    val status: String,
    val source: String,
    val sourceLabel: String = "",
    val duplicateOfId: Long? = null,
    val createdAt: String,
    val tags: List<String> = emptyList(),
    val suggestedCategoryId: Long? = null,
    val fundId: Long? = null,
    val units: Long? = null,
    val guessedCategoryIds: List<Long> = emptyList(),
)

internal fun Transaction.snapshot() = Snapshot(
    id, kind.apiName, amount, accountId, toAccountId, categoryId, occurredAt.toString(), payee, note,
    status.apiName, source.apiName, sourceLabel, duplicateOfId, createdAt.toString(), tags, suggestedCategoryId, fundId, units, guessedCategoryIds,
)

internal fun Snapshot.asModel(pending: Pending? = null) = Transaction(
    id = id, kind = TransactionKind.fromApi(kind), amount = amount, accountId = accountId, toAccountId = toAccountId,
    categoryId = categoryId, occurredAt = Instant.parse(occurredAt), payee = payee, note = note,
    status = TransactionStatus.fromApi(status), source = TransactionSource.fromApi(source), sourceLabel = sourceLabel,
    duplicateOfId = duplicateOfId, createdAt = Instant.parse(createdAt), tags = tags, pending = pending,
    suggestedCategoryId = suggestedCategoryId, fundId = fundId, units = units, guessedCategoryIds = guessedCategoryIds,
)

/** One record a change touches: as it was, and as it is after ([after] null: deleted). */
@Serializable
internal data class Touched(val before: Snapshot, val after: Snapshot?)

/**
 * What the changes not sent yet make of the server's records: each record
 * as the last change left it (null: deleted), marked as not sent yet, and
 * what they do to each account's balance.
 */
internal class Overlay(
    private val shown: Map<Long, Transaction?>,
    val balance: Map<Long, Long>,
) {
    val isEmpty: Boolean get() = shown.isEmpty()

    /** True if a change not sent yet touches record [id]. */
    operator fun contains(id: Long) = id in shown

    /** Record [id] as the changes leave it (null: deleted); only for an id it [contains]. */
    operator fun get(id: Long): Transaction? = shown[id]

    /**
     * [records] as the changes leave them, newest first: changed ones as they
     * are now, deleted ones gone, and changed ones from elsewhere that now
     * [belong] here (e.g. moved into this month) added.
     */
    fun apply(records: List<Transaction>, belong: ((Transaction) -> Boolean)? = null): List<Transaction> {
        if (shown.isEmpty()) return records
        val here = records.mapNotNullTo(ArrayList()) { t -> if (t.id in shown) shown[t.id]?.takeIf { belong?.invoke(it) != false } else t }
        if (belong != null) {
            val ids = records.mapTo(HashSet()) { it.id }
            shown.values.filterNotNull().filterTo(here) { it.id !in ids && belong(it) }
        }
        return here.sortedWith(compareByDescending<Transaction> { it.occurredAt }.thenByDescending { it.id })
    }

    companion object {
        val None = Overlay(emptyMap(), emptyMap())
    }
}

/**
 * Changes to records the server has (changing, deleting, and changing many
 * at once), made without a connection: kept in the database (`changes`),
 * shown at once through [overlay], and sent in the order they were made
 * (RecordRepository.sendPending, from OutboxWorker).
 */
@Singleton
internal class PendingChanges @Inject constructor(
    private val dao: ChangeDao,
    private val transactionDao: TransactionDao,
    private val json: Json,
    private val clock: Clock,
    private val scheduler: OutboxScheduler,
    @Dispatcher(WalletDispatchers.IO) private val io: CoroutineDispatcher,
) {
    private fun ChangeEntity.touched(): List<Touched> = json.decodeFromString(records)

    val overlay: Flow<Overlay> = dao.observeAll().distinctUntilChanged().map(::overlayOf)

    private fun overlayOf(changes: List<ChangeEntity>): Overlay {
        if (changes.isEmpty()) return Overlay.None
        val shown = HashMap<Long, Transaction?>()
        val balance = HashMap<Long, Long>()
        for (c in changes) {
            val pending = c.error?.let { Pending.Refused(it) } ?: Pending.Waiting
            for (t in c.touched()) {
                shown[t.before.id] = t.after?.asModel(pending)
                t.before.asModel().addBalanceEffect(balance, -1)
                t.after?.asModel()?.addBalanceEffect(balance, 1)
            }
        }
        return Overlay(shown, balance)
    }

    /** True while changes are waiting to go: new ones wait behind them, so they reach the server in order. */
    suspend fun waiting(): Boolean = withContext(io) { dao.waiting() > 0 }

    /** Record [id] as the phone shows it: as the changes leave it, else as the server sent it; null if it's deleted or not on the phone. */
    suspend fun current(id: Long): Transaction? = withContext(io) {
        val overlay = overlayOf(dao.all())
        if (id in overlay) overlay[id] else transactionDao.get(id)?.asModel()
    }

    /** Record [record] (as the phone shows it) changed to [input]: it shows so at once, and goes when it can. */
    suspend fun update(record: Transaction, input: RecordInput) = withContext(io) {
        val after = record.copy(
            kind = input.kind, amount = input.amount, accountId = input.accountId,
            toAccountId = if (input.kind == TransactionKind.Transfer) input.toAccountId else null,
            categoryId = if (input.kind == TransactionKind.Transfer) null else input.categoryId,
            occurredAt = input.occurredAt, payee = input.payee, note = input.note, status = input.status, tags = input.tags,
            fundId = input.fundId, units = input.units, pending = null,
        ).snapshot()
        val body = json.encodeToString(input.asNetwork())
        // Changed again before it went: the last change is all the server needs.
        val last = lastTouching(record.id)
        if (last != null && last.action == UPDATE) {
            val before = last.touched().single().before
            dao.update(last.copy(body = body, records = json.encodeToString(listOf(Touched(before, after))), error = null))
        } else {
            add(UPDATE, record.id, body, listOf(Touched(record.copyWithoutPending().snapshot(), after)))
        }
        scheduler.schedule()
    }

    /** Record [record] (as the phone shows it) deleted: it's gone at once, and the delete goes when it can. */
    suspend fun delete(record: Transaction) = withContext(io) {
        val last = lastTouching(record.id)
        if (last != null && last.action == UPDATE) {
            // Changed, then deleted, before either went: the delete is all the server needs.
            val before = last.touched().single().before
            dao.update(last.copy(action = DELETE, body = "", records = json.encodeToString(listOf(Touched(before, null))), error = null))
        } else {
            add(DELETE, record.id, "", listOf(Touched(record.copyWithoutPending().snapshot(), null)))
        }
        scheduler.schedule()
    }

    /** A change to many records ([change], as it's sent): each in [touched] shows as it will be at once. */
    suspend fun bulk(change: NetworkBulkChange, touched: List<Touched>) = withContext(io) {
        add(BULK, null, json.encodeToString(change), touched)
        scheduler.schedule()
    }

    /**
     * Takes back deletes of [ids] that haven't gone yet (Undo): those records
     * come back as they were. Returns the ids it took back; the rest were
     * deleted on the server already.
     */
    suspend fun cancelDeletes(ids: Collection<Long>): Set<Long> = withContext(io) {
        val back = HashSet<Long>()
        for (id in ids) {
            val last = lastTouching(id) ?: continue
            val touched = last.touched()
            if (touched.none { it.before.id == id && it.after == null }) continue
            val rest = touched.filterNot { it.before.id == id }
            when {
                rest.isEmpty() -> dao.delete(last.seq)
                else -> {
                    val change = json.decodeFromString<NetworkBulkChange>(last.body)
                    dao.update(last.copy(body = json.encodeToString(change.copy(ids = change.ids - id)), records = json.encodeToString(rest)))
                }
            }
            back += id
        }
        back
    }

    /** Record [id] was changed or deleted on the server since: changes to it the server refused are done with. */
    suspend fun settled(id: Long) = withContext(io) { dao.deleteFor(id) }

    /** The changes, oldest first, for sending. */
    suspend fun all(): List<ChangeEntity> = dao.all()

    fun records(change: ChangeEntity): List<Touched> = change.touched()

    fun recordInput(change: ChangeEntity): NetworkRecordInput = json.decodeFromString(change.body)

    fun bulkChange(change: ChangeEntity): NetworkBulkChange = json.decodeFromString(change.body)

    suspend fun sent(change: ChangeEntity) = dao.delete(change.seq)

    suspend fun refuse(change: ChangeEntity, message: String) = dao.refuse(change.seq, message)

    private suspend fun lastTouching(id: Long): ChangeEntity? =
        dao.all().lastOrNull { c -> c.touched().any { it.before.id == id } }

    private suspend fun add(action: String, recordId: Long?, body: String, touched: List<Touched>) {
        dao.insert(ChangeEntity(action = action, recordId = recordId, body = body, records = json.encodeToString(touched), createdAt = clock.instant()))
    }

    private fun Transaction.copyWithoutPending() = copy(pending = null)

    companion object {
        const val UPDATE = "update"
        const val DELETE = "delete"
        const val BULK = "bulk"
    }
}

/**
 * What a bulk change does to each of [records], following the server's rules
 * (internal/wallet's BulkCategorize, BulkMove, BulkConfirm, BulkTag and
 * BulkUntag): only the records it changes. [categoryKind] is a category's kind.
 */
internal fun BulkChange.touch(records: List<Transaction>, categoryKind: (Long) -> String?): List<Touched> = records.mapNotNull { t ->
    val after: Transaction? = when (this) {
        is BulkChange.Delete -> null
        is BulkChange.Categorize -> {
            val kind = categoryId?.let(categoryKind)
            val fits = t.kind != TransactionKind.Transfer && (categoryId == null || kind == t.kind.apiName)
            if (!fits || t.categoryId == categoryId) return@mapNotNull null
            t.copy(categoryId = categoryId)
        }
        is BulkChange.Move -> {
            if (t.toAccountId == accountId) return@mapNotNull null
            t.copy(accountId = accountId)
        }
        is BulkChange.Confirm -> {
            val ready = t.status == TransactionStatus.Review && t.kind != TransactionKind.Transfer &&
                t.categoryId != null && t.amount > 0 && t.duplicateOfId == null
            if (!ready) return@mapNotNull null
            t.copy(status = TransactionStatus.Confirmed)
        }
        is BulkChange.AddTag -> {
            if (t.tags.size >= MAX_TAGS || t.tags.any { it.equals(tag, ignoreCase = true) }) return@mapNotNull null
            t.copy(tags = t.tags + tag)
        }
        is BulkChange.RemoveTag -> {
            if (t.tags.none { it.equals(tag, ignoreCase = true) }) return@mapNotNull null
            t.copy(tags = t.tags.filterNot { it.equals(tag, ignoreCase = true) })
        }
    }
    Touched(t.copy(pending = null).snapshot(), after?.copy(pending = null)?.snapshot())
}

/** The most tags a record can have (maxTags in internal/wallet). */
private const val MAX_TAGS = 10
