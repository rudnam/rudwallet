package com.rudnam.wallet.core.data.repository

import com.rudnam.wallet.core.common.Dispatcher
import com.rudnam.wallet.core.common.WalletDispatchers
import com.rudnam.wallet.core.database.dao.WalletDao
import com.rudnam.wallet.core.datastore.UserPreferencesRepository
import com.rudnam.wallet.core.model.Start
import com.rudnam.wallet.core.network.WalletNetworkDataSource
import com.rudnam.wallet.core.network.model.NetworkStart
import com.rudnam.wallet.core.network.model.asModel
import com.rudnam.wallet.core.network.model.asNetwork
import java.time.Clock
import java.time.Duration
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/**
 * What someone answers on the first screens, before they have an account: kept on the phone
 * while they sign up (Google's sign-in leaves the app and comes back), and sent once they're in.
 */
interface StartRepository {
    /** Something is answered and not sent yet. */
    val waiting: Flow<Boolean>

    /** Signed up from the first screens, and not asked yet which apps they pay with. */
    val askApps: Flow<Boolean>

    /** Someone has signed in on this phone before: it starts at the sign-in page. */
    val knownHere: Flow<Boolean>

    suspend fun keep(start: Start)

    /** Sets the wallet up from what was answered. Kept for the next time without a connection. */
    suspend fun send(): ChangeResult

    suspend fun appsAsked()
}

internal class ServerStartRepository @Inject constructor(
    private val network: WalletNetworkDataSource,
    private val preferences: UserPreferencesRepository,
    private val walletDao: WalletDao,
    private val json: Json,
    private val clock: Clock,
    @Dispatcher(WalletDispatchers.IO) private val io: CoroutineDispatcher,
) : StartRepository {
    override val waiting: Flow<Boolean> = preferences.start.map { it != null }

    override val askApps: Flow<Boolean> = preferences.askApps

    override val knownHere: Flow<Boolean> = preferences.knownHere

    override suspend fun keep(start: Start) = preferences.keepStart(json.encodeToString(start.asNetwork()), clock.millis())

    override suspend fun send(): ChangeResult {
        val kept = preferences.start.first() ?: return ChangeResult.Saved
        val input = kept.takeIf { clock.millis() - it.at < LASTS.toMillis() }?.let { runCatching { json.decodeFromString<NetworkStart>(it.body) }.getOrNull() }
        if (input == null) {
            preferences.clearStart()
            return ChangeResult.Saved
        }
        val result = change(io) {
            network.start(input)
            walletDao.save(network.wallet().asModel())
        }
        // Refused, it would be again: the app asks for a currency instead.
        if (result is ChangeResult.Saved || result is ChangeResult.Refused) preferences.clearStart()
        return result
    }

    override suspend fun appsAsked() = preferences.appsAsked()

    private companion object {
        /** A day later it's most likely someone else's. */
        val LASTS: Duration = Duration.ofDays(1)
    }
}
