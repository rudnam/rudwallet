package com.rudnam.wallet.core.data.repository

import com.rudnam.wallet.core.common.Dispatcher
import com.rudnam.wallet.core.common.WalletDispatchers
import com.rudnam.wallet.core.database.dao.AnswerDao
import com.rudnam.wallet.core.database.dao.BudgetDao
import com.rudnam.wallet.core.database.model.AnswerEntity
import com.rudnam.wallet.core.database.model.asEntity

import com.rudnam.wallet.core.model.BudgetInput
import com.rudnam.wallet.core.model.Stats
import com.rudnam.wallet.core.network.ApiException
import com.rudnam.wallet.core.network.SignedOutException
import com.rudnam.wallet.core.network.WalletNetworkDataSource
import com.rudnam.wallet.core.network.model.NetworkStats
import com.rudnam.wallet.core.network.model.asModel
import com.rudnam.wallet.core.network.model.asNetwork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Which stats: confirmed records in [from, to), days counted in [zone], of one account or (null) all. */
data class StatsQuery(val from: Instant, val to: Instant, val zone: ZoneId, val accountId: Long? = null)

/** How asking the server went. */
sealed interface StatsResult {
    data class Done(val stats: Stats) : StatsResult

    data object Offline : StatsResult

    data object SignedOut : StatsResult

    /** The server refused or answered something unreadable; [message] is for the user, if it gave one. */
    data class Failed(val message: String) : StatsResult
}

/**
 * Insights' figures and the budgets. Stats are totals the server works out
 * over any period, so the phone can't work them out from the records it
 * has: the server's last answer for each period is kept in the database
 * (the most recent [KEPT_STATS]), to show at once, offline too, while it's
 * asked for again. Budgets are kept in the database (WalletRepository.budgets).
 */
interface InsightsRepository {
    /** The last answer for [query], or null if it was never asked (or not since signing in). */
    suspend fun seen(query: StatsQuery): Stats?

    suspend fun stats(query: StatsQuery): StatsResult

    suspend fun createBudget(input: BudgetInput): ChangeResult

    suspend fun updateBudget(id: Long, input: BudgetInput): ChangeResult

    suspend fun deleteBudget(id: Long): ChangeResult
}

/** How many periods' stats the database keeps. */
private const val KEPT_STATS = 96

/** Stats asked for since the app started, the most recent few, so stepping back and forth needs no database read; emptied when someone signs out. */
@Singleton
class StatsCache @Inject constructor() {
    private val entries = object : LinkedHashMap<StatsQuery, Stats>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<StatsQuery, Stats>) = size > KEPT_STATS
    }

    @Synchronized
    operator fun get(query: StatsQuery): Stats? = entries[query]

    @Synchronized
    operator fun set(query: StatsQuery, stats: Stats) {
        entries[query] = stats
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }
}

private fun StatsQuery.key() = "stats:${from.toEpochMilli()}:${to.toEpochMilli()}:${zone.id}:${accountId ?: ""}"

internal class ServerInsightsRepository @Inject constructor(
    private val network: WalletNetworkDataSource,
    private val budgetDao: BudgetDao,
    private val cache: StatsCache,
    private val answers: AnswerDao,
    private val json: Json,
    private val clock: Clock,
    @Dispatcher(WalletDispatchers.IO) private val io: CoroutineDispatcher,
) : InsightsRepository {
    override suspend fun seen(query: StatsQuery): Stats? = cache[query] ?: withContext(io) {
        answers.get(query.key())
            ?.let { body -> runCatching { json.decodeFromString<NetworkStats>(body).asModel() }.getOrNull() }
            ?.also { cache[query] = it }
    }

    override suspend fun stats(query: StatsQuery): StatsResult = withContext(io) {
        try {
            val answer = network.stats(query.from, query.to, query.zone.id, query.accountId)
            val stats = answer.asModel()
            cache[query] = stats
            answers.save(AnswerEntity(query.key(), json.encodeToString(answer), clock.millis()))
            answers.trim("stats:", KEPT_STATS)
            StatsResult.Done(stats)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SignedOutException) {
            StatsResult.SignedOut
        } catch (e: IOException) {
            StatsResult.Offline
        } catch (e: ApiException) {
            StatsResult.Failed(e.message)
        } catch (e: SerializationException) {
            StatsResult.Failed("")
        } catch (e: IllegalArgumentException) {
            StatsResult.Failed("") // e.g. a day written in a way it never has been
        }
    }

    override suspend fun createBudget(input: BudgetInput) = save { budgetDao.upsert(network.createBudget(input.asNetwork()).asModel().asEntity(0)) }

    override suspend fun updateBudget(id: Long, input: BudgetInput) =
        save { budgetDao.upsert(network.updateBudget(id, input.asNetwork()).asModel().asEntity(0)) }

    override suspend fun deleteBudget(id: Long) = save {
        try {
            network.deleteBudget(id)
        } catch (e: ApiException) {
            // Deleted already (on the website, say): what the user wanted.
            if (e.status != 404) throw e
        }
        budgetDao.delete(id)
    }

    private suspend fun save(block: suspend () -> Unit): ChangeResult = change(io, block)
}
