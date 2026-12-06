package com.rudnam.wallet.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.rudnam.wallet.core.database.model.ChangeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChangeDao {
    @Query("SELECT * FROM changes ORDER BY seq")
    fun observeAll(): Flow<List<ChangeEntity>>

    @Query("SELECT * FROM changes ORDER BY seq")
    suspend fun all(): List<ChangeEntity>

    /** Changes that can still go: not refused. */
    @Query("SELECT COUNT(*) FROM changes WHERE error IS NULL")
    suspend fun waiting(): Int

    @Insert
    suspend fun insert(change: ChangeEntity): Long

    @Update
    suspend fun update(change: ChangeEntity)

    @Query("DELETE FROM changes WHERE seq = :seq")
    suspend fun delete(seq: Long)

    /** Changes to record [recordId] alone (not those to many at once). */
    @Query("DELETE FROM changes WHERE recordId = :recordId")
    suspend fun deleteFor(recordId: Long)

    @Query("UPDATE changes SET error = :error WHERE seq = :seq")
    suspend fun refuse(seq: Long, error: String)
}
