package com.rudnam.wallet.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.rudnam.wallet.core.database.model.AnswerEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AnswerDao {
    @Query("SELECT body FROM answers WHERE `key` = :key")
    suspend fun get(key: String): String?

    @Query("SELECT body FROM answers WHERE `key` = :key")
    fun observe(key: String): Flow<String?>

    @Upsert
    suspend fun save(answer: AnswerEntity)

    /** Keeps the [keep] newest answers whose key starts with [prefix]. */
    @Query(
        "DELETE FROM answers WHERE `key` LIKE :prefix || '%' AND `key` NOT IN " +
            "(SELECT `key` FROM answers WHERE `key` LIKE :prefix || '%' ORDER BY savedAt DESC LIMIT :keep)",
    )
    suspend fun trim(prefix: String, keep: Int)
}
