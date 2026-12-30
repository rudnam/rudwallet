package com.rudnam.wallet.core.data.repository

import com.rudnam.wallet.core.common.Dispatcher
import com.rudnam.wallet.core.common.WalletDispatchers
import com.rudnam.wallet.core.database.dao.AnswerDao
import com.rudnam.wallet.core.database.model.AnswerEntity
import com.rudnam.wallet.core.model.GoalInput
import com.rudnam.wallet.core.model.Plan
import com.rudnam.wallet.core.model.Worth
import com.rudnam.wallet.core.network.ApiException
import com.rudnam.wallet.core.network.WalletNetworkDataSource
import com.rudnam.wallet.core.network.model.NetworkPlan
import com.rudnam.wallet.core.network.model.NetworkPlanInput
import com.rudnam.wallet.core.network.model.NetworkWorth
import com.rudnam.wallet.core.network.model.asModel
import com.rudnam.wallet.core.network.model.asNetwork
import java.time.Clock
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/**
 * What the user had, has and will have: net worth over time, their goals, and the years ahead.
 * The server works all of it out from every record, so its last answers are kept in the
 * database, to show at once, offline too, while they're asked again.
 */
interface GoalRepository {
    /** The server's last answer, or null if it never answered (since signing in). */
    val worth: Flow<Worth?>

    /** The goals and the years ahead, likewise. */
    val plan: Flow<Plan?>

    /** Asks again, with dates in [zone]. */
    suspend fun refreshWorth(zone: ZoneId): Fetched<Worth>

    suspend fun refreshPlan(zone: ZoneId): Fetched<Plan>

    suspend fun create(input: GoalInput): ChangeResult

    suspend fun update(id: Long, input: GoalInput): ChangeResult

    suspend fun delete(id: Long): ChangeResult

    /** Puts [amount] aside for a goal, now. */
    suspend fun deposit(id: Long, amount: Long): ChangeResult

    suspend fun deleteDeposit(id: Long, deposit: Long): ChangeResult

    /** What's saved each month (null: the usual), yearly growth in hundredths of a percent, and the year of birth. */
    suspend fun setPlan(monthly: Long?, growth: Int, birthYear: Int?): ChangeResult
}

internal class ServerGoalRepository @Inject constructor(
    private val network: WalletNetworkDataSource,
    private val answers: AnswerDao,
    private val json: Json,
    private val clock: Clock,
    @Dispatcher(WalletDispatchers.IO) private val io: CoroutineDispatcher,
) : GoalRepository {
    override val worth: Flow<Worth?> = answers.observe(WORTH).distinctUntilChanged().map { body ->
        body?.let { runCatching { json.decodeFromString<NetworkWorth>(it).asModel() }.getOrNull() }
    }

    override val plan: Flow<Plan?> = answers.observe(PLAN).distinctUntilChanged().map { body ->
        body?.let { runCatching { json.decodeFromString<NetworkPlan>(it).asModel() }.getOrNull() }
    }

    override suspend fun refreshWorth(zone: ZoneId): Fetched<Worth> = fetch(io) {
        val answer = network.worth(zone.id)
        val worth = answer.asModel()
        answers.save(AnswerEntity(WORTH, json.encodeToString(answer), clock.millis()))
        worth
    }

    override suspend fun refreshPlan(zone: ZoneId): Fetched<Plan> = fetch(io) {
        val answer = network.plan(zone.id)
        val plan = answer.asModel()
        answers.save(AnswerEntity(PLAN, json.encodeToString(answer), clock.millis()))
        plan
    }

    override suspend fun create(input: GoalInput) = change(io) { network.createGoal(input.asNetwork()) }

    override suspend fun update(id: Long, input: GoalInput) = change(io) { network.updateGoal(id, input.asNetwork()) }

    override suspend fun delete(id: Long) = change(io) { goneIsFine { network.deleteGoal(id) } }

    override suspend fun deposit(id: Long, amount: Long) = change(io) { network.addToGoal(id, amount) }

    override suspend fun deleteDeposit(id: Long, deposit: Long) = change(io) { goneIsFine { network.deleteDeposit(id, deposit) } }

    override suspend fun setPlan(monthly: Long?, growth: Int, birthYear: Int?) = change(io) { network.setPlan(NetworkPlanInput(monthly, growth, birthYear)) }

    /** Deleted already (on the website, say): what the user wanted. */
    private suspend fun goneIsFine(delete: suspend () -> Unit) {
        try {
            delete()
        } catch (e: ApiException) {
            if (e.status != 404) throw e
        }
    }

    private companion object {
        const val WORTH = "worth"
        const val PLAN = "plan"
    }
}
