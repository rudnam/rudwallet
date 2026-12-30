package com.rudnam.wallet.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.rudnam.wallet.core.model.Me
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Light, dark, or whatever the phone uses. */
enum class Appearance(val key: String) {
    System("auto"),
    Light("light"),
    Dark("dark"),
    ;

    companion object {
        fun fromKey(key: String?): Appearance = entries.firstOrNull { it.key == key } ?: System
    }
}

data class UserPreferences(
    val appearance: Appearance,
    /** The newest update the user said "Later" to: not offered again until a newer one. */
    val updateLaterVersion: Int,
    /** The account the last record was added to: a new one starts there. */
    val lastAccountId: Long? = null,
    /** Mask displayed money values until shown again. */
    val hideAmounts: Boolean = false,
    /** Group Home's accounts by type as coloured cards. */
    val accountsByType: Boolean = false,
)

/** The user's choices about this phone's app, kept on the phone (not part of the wallet). */
@Singleton
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val preferences: Flow<UserPreferences> = dataStore.data.map { p ->
        UserPreferences(
            appearance = Appearance.fromKey(p[APPEARANCE]),
            updateLaterVersion = p[UPDATE_LATER] ?: 0,
            lastAccountId = p[LAST_ACCOUNT],
            hideAmounts = p[HIDE_AMOUNTS] ?: false,
            accountsByType = p[ACCOUNTS_BY_TYPE] ?: false,
        )
    }

    suspend fun setAppearance(appearance: Appearance) {
        dataStore.edit { it[APPEARANCE] = appearance.key }
    }

    suspend fun updateLater(versionCode: Int) {
        dataStore.edit { it[UPDATE_LATER] = versionCode }
    }

    suspend fun setLastAccount(id: Long) {
        dataStore.edit { it[LAST_ACCOUNT] = id }
    }

    suspend fun setHideAmounts(hide: Boolean) {
        dataStore.edit { it[HIDE_AMOUNTS] = hide }
    }

    suspend fun setAccountsByType(byType: Boolean) {
        dataStore.edit { it[ACCOUNTS_BY_TYPE] = byType }
    }

    /** What was answered on the first screens, as it's sent, and when (epoch millis); null once it's sent. */
    data class KeptStart(val body: String, val at: Long)

    val start: Flow<KeptStart?> = dataStore.data.map { p -> p[START]?.let { KeptStart(it, p[START_AT] ?: 0) } }

    /** The apps the user pays with are still to ask about. */
    val askApps: Flow<Boolean> = dataStore.data.map { it[ASK_APPS] ?: false }

    /** Someone has signed in here before. */
    val knownHere: Flow<Boolean> = dataStore.data.map { it[KNOWN_HERE] ?: false }

    suspend fun keepStart(body: String, at: Long) {
        dataStore.edit {
            it[START] = body
            it[START_AT] = at
            it[ASK_APPS] = true
        }
    }

    suspend fun clearStart() {
        dataStore.edit {
            it.remove(START)
            it.remove(START_AT)
        }
    }

    suspend fun appsAsked() {
        dataStore.edit { it.remove(ASK_APPS) }
    }

    /** Who was signed in when the server last said, so Settings can show it offline; null once they sign out. */
    val me: Flow<Me?> = dataStore.data.map { p ->
        p[ME_EMAIL]?.let { Me(it, hasPassword = p[ME_PASSWORD] ?: true, confirmEmail = p[ME_CONFIRM] ?: false) }
    }

    suspend fun setMe(me: Me?) {
        dataStore.edit {
            if (me == null) {
                it.remove(ME_EMAIL)
                it.remove(ME_PASSWORD)
                it.remove(ME_CONFIRM)
            } else {
                it[ME_EMAIL] = me.email
                it[KNOWN_HERE] = true
                it[ME_PASSWORD] = me.hasPassword
                it[ME_CONFIRM] = me.confirmEmail
            }
        }
    }

    private companion object {
        val START = stringPreferencesKey("start")
        val START_AT = longPreferencesKey("start_at")
        val ASK_APPS = booleanPreferencesKey("ask_apps")
        val KNOWN_HERE = booleanPreferencesKey("known_here")
        val LAST_ACCOUNT = longPreferencesKey("last_account")
        val ME_EMAIL = stringPreferencesKey("me_email")
        val ME_PASSWORD = booleanPreferencesKey("me_has_password")
        val ME_CONFIRM = booleanPreferencesKey("me_confirm_email")
        val APPEARANCE = stringPreferencesKey("appearance")
        val UPDATE_LATER = intPreferencesKey("update_later")
        val HIDE_AMOUNTS = booleanPreferencesKey("hide_amounts")
        val ACCOUNTS_BY_TYPE = booleanPreferencesKey("accounts_by_type")
    }
}
