package com.rudnam.wallet.core.data.repository

import com.rudnam.wallet.core.common.Dispatcher
import com.rudnam.wallet.core.common.WalletDispatchers
import com.rudnam.wallet.core.data.sync.OutboxScheduler
import com.rudnam.wallet.core.database.dao.AnswerDao
import com.rudnam.wallet.core.database.dao.OutboxDao
import com.rudnam.wallet.core.database.dao.TransactionDao
import com.rudnam.wallet.core.database.dao.WalletDao
import com.rudnam.wallet.core.database.model.AnswerEntity
import com.rudnam.wallet.core.database.model.asEntity
import com.rudnam.wallet.core.database.model.asModel
import com.rudnam.wallet.core.database.model.asOutbox
import com.rudnam.wallet.core.database.model.asTransaction
import com.rudnam.wallet.core.database.model.input
import com.rudnam.wallet.core.datastore.UserPreferencesRepository
import com.rudnam.wallet.core.model.Again
import com.rudnam.wallet.core.model.RecordInput
import com.rudnam.wallet.core.model.Shop
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.network.ApiException
import com.rudnam.wallet.core.network.SignedOutException
import com.rudnam.wallet.core.network.WalletNetworkDataSource
import com.rudnam.wallet.core.network.model.NetworkAgainList
import com.rudnam.wallet.core.network.model.NetworkShopCategory
import com.rudnam.wallet.core.network.model.asModel
import com.rudnam.wallet.core.network.model.asNetwork
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal class OfflineFirstRecordRepository @Inject constructor(
    private val network: WalletNetworkDataSource,
    private val transactionDao: TransactionDao,
    private val outboxDao: OutboxDao,
    private val preferences: UserPreferencesRepository,
    private val scheduler: OutboxScheduler,
    private val clock: Clock,
    private val knownHabits: HabitsCache,
    private val changes: PendingChanges,
    private val walletDao: WalletDao,
    private val answers: AnswerDao,
    private val json: Json,
    @Dispatcher(WalletDispatchers.IO) private val io: CoroutineDispatcher,
) : RecordRepository {
    override suspend fun add(input: RecordInput): SaveResult = withContext(io) {
        preferences.setLastAccount(input.accountId)
        val clientId = UUID.randomUUID().toString()
        when (val result = attempt { network.createRecord(input.asNetwork(clientId)).asModel() }) {
            is Attempt.Done -> {
                transactionDao.upsert(listOf(result.value.asEntity()))
                SaveResult.Saved(result.value)
            }
            Attempt.Offline -> {
                // Kept on the phone and sent once there's a connection: the same client_id, so it's added once.
                outboxDao.insert(input.asOutbox(clientId, clock.instant()))
                scheduler.schedule()
                SaveResult.Queued
            }
            is Attempt.Refused -> SaveResult.Refused(result.message)
            Attempt.SignedOut -> SaveResult.SignedOut
        }
    }

    override suspend fun update(id: Long, input: RecordInput): SaveResult = withContext(io) {
        if (id < 0) {
            val changed = outboxDao.update(
                -id, input.kind.apiName, input.amount, input.accountId, input.toAccountId, input.categoryId,
                input.occurredAt, input.payee, input.note, input.status.apiName, input.tags, input.fundId, input.units,
            )
            // Gone from the outbox: it was sent meanwhile, and is a record of the server's now.
            if (changed == 0) return@withContext SaveResult.SentMeanwhile
            scheduler.schedule()
            return@withContext SaveResult.Queued
        }
        // Changes waiting go first: this one waits behind them.
        if (changes.waiting()) return@withContext updateLater(id, input)
        when (val result = attempt { network.updateRecord(id, input.asNetwork()).asModel() }) {
            is Attempt.Done -> {
                transactionDao.upsert(listOf(result.value.asEntity()))
                changes.settled(id)
                SaveResult.Saved(result.value)
            }
            Attempt.Offline -> updateLater(id, input)
            is Attempt.Refused -> SaveResult.Refused(result.message)
            Attempt.SignedOut -> SaveResult.SignedOut
        }
    }

    /** Kept on the phone and sent once there's a connection; a record the phone doesn't have (from a search) needs one now. */
    private suspend fun updateLater(id: Long, input: RecordInput): SaveResult {
        val record = changes.current(id) ?: return SaveResult.Offline
        changes.update(record, input)
        return SaveResult.Queued
    }

    override suspend fun delete(id: Long): SaveResult = withContext(io) {
        if (id < 0) {
            return@withContext if (outboxDao.delete(-id) > 0) SaveResult.Done else SaveResult.SentMeanwhile
        }
        if (changes.waiting()) return@withContext deleteLater(id)
        when (val result = attempt { network.deleteRecord(id) }) {
            is Attempt.Done -> {
                transactionDao.delete(id)
                changes.settled(id)
                SaveResult.Done
            }
            Attempt.Offline -> deleteLater(id)
            is Attempt.Refused -> SaveResult.Refused(result.message)
            Attempt.SignedOut -> SaveResult.SignedOut
        }
    }

    private suspend fun deleteLater(id: Long): SaveResult {
        val record = changes.current(id) ?: return SaveResult.Offline
        changes.delete(record)
        return SaveResult.Done
    }

    override suspend fun restore(id: Long): SaveResult = withContext(io) {
        // Deleted on the phone and not sent yet: it's simply kept.
        if (id in changes.cancelDeletes(listOf(id))) return@withContext SaveResult.Done
        when (val result = attempt { network.restoreRecords(listOf(id)) }) {
            // Its place in the lists comes back with the next refresh.
            is Attempt.Done -> SaveResult.Done
            Attempt.Offline -> SaveResult.Offline
            is Attempt.Refused -> SaveResult.Refused(result.message)
            Attempt.SignedOut -> SaveResult.SignedOut
        }
    }

    override suspend fun file(id: Long, categoryId: Long): SaveResult = withContext(io) {
        when (val result = attempt { network.fileRecord(id, categoryId).asModel() }) {
            is Attempt.Done -> {
                transactionDao.upsert(listOf(result.value.asEntity()))
                SaveResult.Saved(result.value)
            }
            Attempt.Offline -> SaveResult.Offline
            is Attempt.Refused -> SaveResult.Refused(result.message)
            Attempt.SignedOut -> SaveResult.SignedOut
        }
    }

    override val again: Flow<List<Again>> = answers.observe(AGAIN).distinctUntilChanged().map { body ->
        body?.let { runCatching { json.decodeFromString<NetworkAgainList>(it).again.map { a -> a.asModel() } }.getOrNull() }.orEmpty()
    }

    override suspend fun refreshAgain() {
        fetch(io) { answers.save(AnswerEntity(AGAIN, json.encodeToString(network.again()), clock.millis())) }
    }

    override suspend fun shop(payee: String, kind: TransactionKind, zone: ZoneId): Shop? =
        (fetch(io) { network.shop(payee, kind.apiName, zone.id).asModel().also { shop -> transactionDao.upsert(shop.latest.map { it.asEntity() }) } } as? Fetched.Done)?.value

    override suspend fun fileShop(payee: String, categoryId: Long): Fetched<Int> = fetch(io) {
        network.fileShop(NetworkShopCategory(payee, categoryId)).changed.also {
            // Spelled the same, they move at once; the rest come with the next refresh.
            transactionDao.categorizeShop(payee, categoryId)
        }
    }

    override suspend fun get(id: Long): Transaction? = withContext(io) {
        if (id < 0) outboxDao.get(-id)?.asTransaction() else changes.current(id)
    }

    private fun habitsSince() = clock.instant().minus(Duration.ofDays(120))

    override suspend fun habits(): RecordHabits = knownHabits.habits ?: withContext(io) {
        // Before the server has answered: counted from what the phone has.
        val recent = transactionDao.since(habitsSince()).map { it.asModel() }.filter { it.confirmed }
        habitsOf(recent, recent.flatMap { it.tags }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key })
    }

    override suspend fun refreshHabits(): RecordHabits = withContext(io) {
        coroutineScope {
            val recent = async { runCatching { network.confirmedSince(habitsSince()).map { it.asModel() } } }
            val tags = async { runCatching { network.tags().map { it.name } } }
            val list = recent.await().getOrNull()
            val tagList = tags.await().getOrNull()
            // Offline: nothing new to keep.
            if (list == null || tagList == null) habits() else habitsOf(list, tagList).also { knownHabits.habits = it }
        }
    }

    private fun habitsOf(recent: List<Transaction>, tags: List<String>): RecordHabits {
        val payees = LinkedHashMap<String, Transaction>()
        val use = HashMap<Long, Int>()
        val funds = HashMap<Long, Long>()
        for (t in recent) {
            val into = t.toAccountId
            val fund = t.fundId
            if (into != null && fund != null) funds.putIfAbsent(into, fund)
            if (t.payee.isNotEmpty() && t.payee !in payees) payees[t.payee] = t
            t.categoryId?.let { use.merge(it, 1, Int::plus) }
        }
        return RecordHabits(payees, use, tags, funds)
    }

    override suspend fun lastAccount(): Long? = preferences.preferences.first().lastAccountId

    override suspend fun sendPending(): SyncResult = withContext(io) {
        for (waiting in outboxDao.all().filter { it.error == null }) {
            when (val result = attempt { network.createRecord(waiting.input().asNetwork(waiting.clientId)).asModel() }) {
                is Attempt.Done -> {
                    var saved = result.value
                    // Changed or deleted on the phone while it was on its way.
                    val now = outboxDao.get(waiting.localId)
                    if (now == null) {
                        runCatching { network.deleteRecord(saved.id) }
                    } else {
                        if (now.version != waiting.version) {
                            saved = runCatching { network.updateRecord(saved.id, now.input().asNetwork()).asModel() }.getOrDefault(saved)
                        }
                        transactionDao.upsert(listOf(saved.asEntity()))
                        outboxDao.delete(waiting.localId)
                    }
                }
                // It waits for the user, who can change it and save, or delete it.
                is Attempt.Refused -> outboxDao.refuse(waiting.localId, result.message)
                Attempt.Offline -> return@withContext SyncResult.Offline
                Attempt.SignedOut -> return@withContext SyncResult.SignedOut
            }
        }
        sendChanges()
    }

    /** Changes made offline, in the order they were made; then the balances, which the server works out. */
    private suspend fun sendChanges(): SyncResult {
        var sent = false
        for (change in changes.all().filter { it.error == null }) {
            val id = change.recordId
            val result: Attempt<Unit> = when (change.action) {
                PendingChanges.UPDATE -> attempt { transactionDao.upsert(listOf(network.updateRecord(id!!, changes.recordInput(change)).asModel().asEntity())) }
                PendingChanges.DELETE -> attempt { network.deleteRecord(id!!) }
                else -> attempt { network.bulk(changes.bulkChange(change)) }
            }
            when (result) {
                is Attempt.Done -> {
                    if (change.action != PendingChanges.UPDATE) keep(changes.records(change))
                    changes.sent(change)
                    sent = true
                }
                is Attempt.Refused -> {
                    when {
                        // Deleted elsewhere meanwhile: nothing left to change, or to delete.
                        result.status == 404 && id != null -> {
                            transactionDao.delete(id)
                            changes.sent(change)
                        }
                        // The record waits for the user, who can change it again or delete it.
                        change.action == PendingChanges.UPDATE -> changes.refuse(change, result.message)
                        // Many at once, refused (a category deleted elsewhere, say): the server's
                        // records come back with the next refresh.
                        else -> changes.sent(change)
                    }
                    sent = true
                }
                Attempt.Offline -> return SyncResult.Offline
                Attempt.SignedOut -> return SyncResult.SignedOut
            }
        }
        if (sent) runCatching { walletDao.save(network.wallet().asModel()) }.onFailure { if (it is CancellationException) throw it }
        return SyncResult.Done
    }

    /** What a change the server took made of these records, kept on the phone until the next refresh. */
    private suspend fun keep(touched: List<Touched>) {
        val (gone, changed) = touched.partition { it.after == null }
        if (gone.isNotEmpty()) transactionDao.deleteAll(gone.map { it.before.id })
        if (changed.isNotEmpty()) transactionDao.upsert(changed.map { it.after!!.asModel().asEntity() })
    }


    private companion object {
        const val AGAIN = "again"
    }

    private sealed interface Attempt<out T> {
        data class Done<T>(val value: T) : Attempt<T>
        data object Offline : Attempt<Nothing>
        data object SignedOut : Attempt<Nothing>
        data class Refused(val message: String, val status: Int = 400) : Attempt<Nothing>
    }

    /** One request: a refusal (4xx) has a message for the user; anything else is tried again later. */
    private suspend fun <T> attempt(block: suspend () -> T): Attempt<T> = try {
        Attempt.Done(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: SignedOutException) {
        Attempt.SignedOut
    } catch (e: IOException) {
        Attempt.Offline
    } catch (e: ApiException) {
        if (e.status in 400..499) Attempt.Refused(e.message, e.status) else Attempt.Offline
    } catch (e: SerializationException) {
        Attempt.Offline
    }
}
