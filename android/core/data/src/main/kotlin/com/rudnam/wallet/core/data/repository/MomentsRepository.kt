package com.rudnam.wallet.core.data.repository

import com.rudnam.wallet.core.common.Dispatcher
import com.rudnam.wallet.core.common.WalletDispatchers
import com.rudnam.wallet.core.database.dao.AnswerDao
import com.rudnam.wallet.core.database.model.AnswerEntity
import com.rudnam.wallet.core.model.GoalPart
import com.rudnam.wallet.core.model.MonthEnd
import com.rudnam.wallet.core.model.Payday
import com.rudnam.wallet.core.network.WalletNetworkDataSource
import com.rudnam.wallet.core.network.model.NetworkMonthClose
import com.rudnam.wallet.core.network.model.NetworkMonthEndAnswer
import com.rudnam.wallet.core.network.model.NetworkPaydayAnswer
import com.rudnam.wallet.core.network.model.NetworkPaydayShare
import com.rudnam.wallet.core.network.model.asModel
import com.rudnam.wallet.core.network.model.asNetwork
import java.time.Clock
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/**
 * When the app steps in: the pay, to share out between the user's goals, and the month that
 * just ended. The server works both out; its last answers are kept, as [GoalRepository]'s are.
 */
interface MomentsRepository {
    /** The last pay; null if there's none to speak of. */
    val payday: Flow<Payday?>

    /** The month that just ended, until it's been looked at. */
    val monthEnd: Flow<MonthEnd?>

    /** Asks for both again, with dates in [zone]. */
    suspend fun refresh(zone: ZoneId)

    /** Puts each goal's part of the pay towards it (0: nothing), instead of what was before. */
    suspend fun share(transactionId: Long, parts: List<GoalPart>, zone: ZoneId): ChangeResult

    /** The month's been looked at; [part] goes towards a goal. */
    suspend fun close(month: YearMonth, part: GoalPart?, zone: ZoneId): ChangeResult
}

internal class ServerMomentsRepository @Inject constructor(
    private val network: WalletNetworkDataSource,
    private val answers: AnswerDao,
    private val json: Json,
    private val clock: Clock,
    @Dispatcher(WalletDispatchers.IO) private val io: CoroutineDispatcher,
) : MomentsRepository {
    override val payday: Flow<Payday?> = answers.observe(PAYDAY).distinctUntilChanged().map { body ->
        body?.let { runCatching { json.decodeFromString<NetworkPaydayAnswer>(it).payday?.asModel() }.getOrNull() }
    }

    override val monthEnd: Flow<MonthEnd?> = answers.observe(MONTH_END).distinctUntilChanged().map { body ->
        body?.let { runCatching { json.decodeFromString<NetworkMonthEndAnswer>(it).monthEnd?.asModel() }.getOrNull() }
    }

    override suspend fun refresh(zone: ZoneId) {
        coroutineScope {
            val payday = async { fetch(io) { keep(network.payday(zone.id)) } }
            val monthEnd = async { fetch(io) { keep(network.monthEnd(zone.id)) } }
            payday.await()
            monthEnd.await()
        }
    }

    override suspend fun share(transactionId: Long, parts: List<GoalPart>, zone: ZoneId) = change(io) {
        keep(network.sharePay(zone.id, NetworkPaydayShare(transactionId, parts.map { it.asNetwork() })))
    }

    override suspend fun close(month: YearMonth, part: GoalPart?, zone: ZoneId) = change(io) {
        network.closeMonth(zone.id, NetworkMonthClose(month.toString(), part?.asNetwork()))
        keep(NetworkMonthEndAnswer(null))
    }

    private suspend fun keep(answer: NetworkPaydayAnswer) {
        answer.payday?.asModel() // one it can't read isn't kept
        answers.save(AnswerEntity(PAYDAY, json.encodeToString(answer), clock.millis()))
    }

    private suspend fun keep(answer: NetworkMonthEndAnswer) {
        answer.monthEnd?.asModel()
        answers.save(AnswerEntity(MONTH_END, json.encodeToString(answer), clock.millis()))
    }

    private companion object {
        const val PAYDAY = "payday"
        const val MONTH_END = "month-end"
    }
}
