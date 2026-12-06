package com.rudnam.wallet.core.database.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

/**
 * A change to records the server has, made on this phone without a
 * connection: kept until it's sent (core:data's OutboxWorker), in order,
 * and shown in the lists and balances meanwhile.
 */
@Entity(tableName = "changes")
data class ChangeEntity(
    /** The order they were made in, and are sent in. */
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    /** "update" or "delete" (one record, [recordId]), or "bulk" (POST /api/transactions/bulk). */
    val action: String,
    val recordId: Long?,
    /** What's sent, as JSON: the record (update) or the bulk change; empty for a delete. */
    val body: String,
    /** Each record it changes, before and after, as JSON (core:data's Touched): what the phone shows meanwhile. */
    val records: String,
    val createdAt: Instant,
    /** Why the server refused it, if it did: then it waits for the user. */
    val error: String? = null,
)
