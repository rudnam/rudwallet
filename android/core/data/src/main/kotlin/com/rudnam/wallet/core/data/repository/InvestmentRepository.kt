package com.rudnam.wallet.core.data.repository

import com.rudnam.wallet.core.common.Dispatcher
import com.rudnam.wallet.core.common.WalletDispatchers
import com.rudnam.wallet.core.database.dao.AnswerDao
import com.rudnam.wallet.core.database.dao.TransactionDao
import com.rudnam.wallet.core.database.dao.WalletDao
import com.rudnam.wallet.core.database.model.AnswerEntity
import com.rudnam.wallet.core.database.model.asEntity
import com.rudnam.wallet.core.model.Fund
import com.rudnam.wallet.core.model.FundInput
import com.rudnam.wallet.core.model.Investments
import com.rudnam.wallet.core.model.MarketFund
import com.rudnam.wallet.core.network.WalletNetworkDataSource
import com.rudnam.wallet.core.network.model.NetworkInvestments
import com.rudnam.wallet.core.network.model.asModel
import com.rudnam.wallet.core.network.model.asNetwork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.time.Clock
import java.time.ZoneId
import javax.inject.Inject

/**
 * Investment accounts: what each is worth and was, and the funds it holds.
 * The server works it out from the records and the funds' prices; its last
 * answer is kept, to show at once, offline too, while it's asked again.
 */
interface InvestmentRepository {
    /** The server's last answer for [accountId], or null if it never answered. */
    fun investments(accountId: Long): Flow<Investments?>

    /** Asks the server again, and for every record of the account's. */
    suspend fun refresh(accountId: Long, zone: ZoneId): Fetched<Investments>

    /** Funds whose price can be looked up, by words of their name; none if the server can't be reached. */
    suspend fun search(query: String): List<MarketFund>

    /** Adds a fund to an investment account; the wallet has it at once. */
    suspend fun create(accountId: Long, input: FundInput): Fetched<Fund>

    /** Changes a fund; [value], if any, is what it's worth now. */
    suspend fun update(id: Long, input: FundInput, value: Long?): ChangeResult

    suspend fun delete(id: Long): ChangeResult
}

internal class ServerInvestmentRepository @Inject constructor(
    private val network: WalletNetworkDataSource,
    private val answers: AnswerDao,
    private val walletDao: WalletDao,
    private val transactionDao: TransactionDao,
    private val json: Json,
    private val clock: Clock,
    @Dispatcher(WalletDispatchers.IO) private val io: CoroutineDispatcher,
) : InvestmentRepository {
    override fun investments(accountId: Long): Flow<Investments?> = answers.observe(key(accountId)).distinctUntilChanged().map { body ->
        body?.let { runCatching { json.decodeFromString<NetworkInvestments>(it).asModel() }.getOrNull() }
    }

    override suspend fun refresh(accountId: Long, zone: ZoneId): Fetched<Investments> = fetch(io) {
        coroutineScope {
            val answer = async { network.investments(accountId, zone.id) }
            val records = async { network.search(accountId = accountId).map { it.asModel().asEntity() } }
            transactionDao.replaceAccount(accountId, records.await())
            answers.save(AnswerEntity(key(accountId), json.encodeToString(answer.await()), clock.millis()))
            answer.await().asModel()
        }
    }

    override suspend fun search(query: String): List<MarketFund> =
        (fetch(io) { network.searchFunds(query).map { it.asModel() } } as? Fetched.Done)?.value.orEmpty()

    override suspend fun create(accountId: Long, input: FundInput): Fetched<Fund> = fetch(io) {
        network.createFund(accountId, input.asNetwork()).asModel().also { reload() }
    }

    override suspend fun update(id: Long, input: FundInput, value: Long?): ChangeResult = change(io) {
        network.updateFund(id, input.asNetwork())
        if (value != null) network.setFundValue(id, value)
        reload()
    }

    override suspend fun delete(id: Long): ChangeResult = change(io) {
        network.deleteFund(id)
        reload()
    }

    /** The funds and the balances they change; the change itself is saved already if this can't be reached. */
    private suspend fun reload() {
        runCatching { walletDao.save(network.wallet().asModel()) }.onFailure { if (it is CancellationException) throw it }
    }

    private fun key(accountId: Long) = "investments-$accountId"
}
