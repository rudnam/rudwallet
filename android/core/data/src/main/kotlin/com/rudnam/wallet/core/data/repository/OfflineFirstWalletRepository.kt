package com.rudnam.wallet.core.data.repository

import com.rudnam.wallet.core.common.Dispatcher
import com.rudnam.wallet.core.common.WalletDispatchers
import com.rudnam.wallet.core.database.WalletCache
import com.rudnam.wallet.core.database.dao.BudgetDao
import com.rudnam.wallet.core.database.dao.OutboxDao
import com.rudnam.wallet.core.database.model.asTransaction
import com.rudnam.wallet.core.database.dao.TransactionDao
import com.rudnam.wallet.core.database.dao.WalletDao
import com.rudnam.wallet.core.database.model.TransactionEntity
import com.rudnam.wallet.core.database.model.asEntity
import com.rudnam.wallet.core.database.model.asModel
import com.rudnam.wallet.core.database.model.settings
import com.rudnam.wallet.core.model.wearingMainColours
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.network.ApiException
import com.rudnam.wallet.core.network.SignedOutException
import com.rudnam.wallet.core.network.WalletNetworkDataSource
import com.rudnam.wallet.core.network.model.asModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.time.Instant
import javax.inject.Inject

internal class OfflineFirstWalletRepository @Inject constructor(
    private val network: WalletNetworkDataSource,
    private val walletDao: WalletDao,
    private val transactionDao: TransactionDao,
    private val budgetDao: BudgetDao,
    private val outboxDao: OutboxDao,
    private val cache: WalletCache,
    private val stats: StatsCache,
    private val habits: HabitsCache,
    private val changes: PendingChanges,
    @Dispatcher(WalletDispatchers.IO) private val io: CoroutineDispatcher,
) : WalletRepository {
    /** Records not on the server yet, as they're shown meanwhile. */
    private val pending = outboxDao.observeAll().map { list -> list.map { it.asTransaction() } }

    override val wallet: Flow<Wallet?> = combine(
        walletDao.observeWallet(),
        walletDao.observeAccounts(),
        combine(walletDao.observeCategories(), walletDao.observeFunds(), ::Pair),
        pending,
        changes.overlay,
    ) { w, accounts, (categories, funds), waiting, overlay ->
        w?.let {
            Wallet(it.settings(), accounts.map { a -> a.asModel() }, categories.map { c -> c.asModel() }.wearingMainColours(), it.reviewCount, funds.map { f -> f.asModel() })
                .withPending(waiting.filter { t -> t.pending == com.rudnam.wallet.core.model.Pending.Waiting })
                .withBalanceChanges(overlay.balance)
        }
    }

    override val budgets = budgetDao.observeBudgets().map { list -> list.map { it.asModel() } }

    /** The server's records as changes not sent yet leave them and, among them by date, records still on their way to it. */
    override fun transactions(from: Instant, to: Instant): Flow<List<Transaction>> =
        shown(transactionDao.observeRange(from, to)) { it.occurredAt >= from && it.occurredAt < to }

    override fun accountTransactions(accountId: Long): Flow<List<Transaction>> =
        shown(transactionDao.observeAccount(accountId)) { it.accountId == accountId || it.toAccountId == accountId }

    private fun shown(records: Flow<List<TransactionEntity>>, belong: (Transaction) -> Boolean): Flow<List<Transaction>> =
        combine(records, pending, changes.overlay) { saved, waiting, overlay ->
            (overlay.apply(saved.map { it.asModel() }, belong) + waiting.filter(belong)).sortedWith(compareByDescending<Transaction> { it.occurredAt }.thenByDescending { it.id })
        }

    override suspend fun refresh(from: Instant, to: Instant): SyncResult = sync {
        coroutineScope {
            val wallet = async { network.wallet().asModel() }
            val records = async { network.transactions(from, to).map { it.asModel() } }
            val budgets = async { network.budgets().map { it.asModel() } }
            walletDao.save(wallet.await())
            transactionDao.replaceRange(from, to, records.await().map { it.asEntity() })
            budgetDao.replaceAll(budgets.await().mapIndexed { i, b -> b.asEntity(i) })
        }
    }

    override suspend fun hasSentNotifications(): Boolean? = withContext(io) {
        try {
            network.notifications().notifications.isNotEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun forget() = withContext(io) {
        stats.clear()
        habits.habits = null
        cache.clear()
    }

    private suspend fun sync(block: suspend () -> Unit): SyncResult = withContext(io) {
        try {
            block()
            SyncResult.Done
        } catch (e: CancellationException) {
            throw e
        } catch (e: SignedOutException) {
            SyncResult.SignedOut
        } catch (e: IOException) {
            SyncResult.Offline
        } catch (e: ApiException) {
            SyncResult.Failed
        } catch (e: SerializationException) {
            SyncResult.Failed
        } catch (e: IllegalArgumentException) {
            SyncResult.Failed // e.g. a date the server wrote in a way it never has
        }
    }
}
