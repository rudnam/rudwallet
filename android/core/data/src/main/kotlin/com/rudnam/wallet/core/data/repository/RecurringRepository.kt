package com.rudnam.wallet.core.data.repository

import com.rudnam.wallet.core.common.Dispatcher
import com.rudnam.wallet.core.common.WalletDispatchers
import com.rudnam.wallet.core.database.dao.AnswerDao
import com.rudnam.wallet.core.database.model.AnswerEntity
import com.rudnam.wallet.core.model.OneOffInput
import com.rudnam.wallet.core.model.RecurringInput
import com.rudnam.wallet.core.model.RecurringOverview
import com.rudnam.wallet.core.model.Upcoming
import com.rudnam.wallet.core.network.WalletNetworkDataSource
import com.rudnam.wallet.core.network.model.NetworkRecurringOverview
import com.rudnam.wallet.core.network.model.NetworkUpcoming
import com.rudnam.wallet.core.network.model.asModel
import com.rudnam.wallet.core.network.model.asNetwork
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.time.Clock
import java.time.ZoneId
import javax.inject.Inject

/**
 * Recurring payments: subscriptions, bills and income the server finds in
 * the records and works out (their payments, next due date, what's still to
 * come this month); and upcoming payments, those and one-offs (a card's bill)
 * by date, with each account's balance after them. Like stats, the answer is worked out from every record
 * each time; the server's last answer is kept in the database, to show at
 * once, offline too, while it's asked again.
 */
interface RecurringRepository {
    /** The server's last answer, or null if it never answered (since signing in); it changes as the server answers. */
    val overview: Flow<RecurringOverview?>

    /** Asks the server again, with dates in [zone]. */
    suspend fun refresh(zone: ZoneId): Fetched<RecurringOverview>

    suspend fun create(input: RecurringInput): ChangeResult

    suspend fun update(id: Long, input: RecurringInput): ChangeResult

    suspend fun delete(id: Long): ChangeResult

    /** Says a suggestion isn't recurring: it isn't made again. */
    suspend fun dismiss(key: String): ChangeResult

    /** The server's last list of upcoming payments, or null if it never answered. */
    val upcoming: Flow<Upcoming?>

    suspend fun refreshUpcoming(zone: ZoneId): Fetched<Upcoming>

    suspend fun createOneOff(input: OneOffInput): ChangeResult

    suspend fun updateOneOff(id: Long, input: OneOffInput): ChangeResult

    suspend fun deleteOneOff(id: Long): ChangeResult
}

internal class ServerRecurringRepository @Inject constructor(
    private val network: WalletNetworkDataSource,
    private val answers: AnswerDao,
    private val json: Json,
    private val clock: Clock,
    @Dispatcher(WalletDispatchers.IO) private val io: CoroutineDispatcher,
) : RecurringRepository {
    override val overview: Flow<RecurringOverview?> = answers.observe(KEY).distinctUntilChanged().map { body ->
        body?.let { runCatching { json.decodeFromString<NetworkRecurringOverview>(it).asModel() }.getOrNull() }
    }

    override suspend fun refresh(zone: ZoneId): Fetched<RecurringOverview> = fetch(io) {
        val answer = network.recurring(zone.id)
        answers.save(AnswerEntity(KEY, json.encodeToString(answer), clock.millis()))
        answer.asModel()
    }

    override val upcoming: Flow<Upcoming?> = answers.observe(UPCOMING).distinctUntilChanged().map { body ->
        body?.let { runCatching { json.decodeFromString<NetworkUpcoming>(it).asModel() }.getOrNull() }
    }

    override suspend fun refreshUpcoming(zone: ZoneId): Fetched<Upcoming> = fetch(io) {
        val answer = network.upcoming(zone.id)
        answers.save(AnswerEntity(UPCOMING, json.encodeToString(answer), clock.millis()))
        answer.asModel()
    }

    override suspend fun createOneOff(input: OneOffInput) = change(io) { network.createOneOff(input.asNetwork()) }

    override suspend fun updateOneOff(id: Long, input: OneOffInput) = change(io) { network.updateOneOff(id, input.asNetwork()) }

    override suspend fun deleteOneOff(id: Long) = change(io) {
        try {
            network.deleteOneOff(id)
        } catch (e: com.rudnam.wallet.core.network.ApiException) {
            if (e.status != 404) throw e
        }
    }

    private companion object {
        const val KEY = "recurring"
        const val UPCOMING = "upcoming"
    }

    override suspend fun create(input: RecurringInput) = change(io) { network.createRecurring(input.asNetwork()) }

    override suspend fun update(id: Long, input: RecurringInput) = change(io) { network.updateRecurring(id, input.asNetwork()) }

    override suspend fun delete(id: Long) = change(io) {
        try {
            network.deleteRecurring(id)
        } catch (e: com.rudnam.wallet.core.network.ApiException) {
            // Deleted already (on the website, say): what the user wanted.
            if (e.status != 404) throw e
        }
    }

    override suspend fun dismiss(key: String) = change(io) { network.dismissRecurring(key) }
}
