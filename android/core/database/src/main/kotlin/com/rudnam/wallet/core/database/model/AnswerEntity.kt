package com.rudnam.wallet.core.database.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The server's last answer to a question the phone can't work out itself
 * (Insights' totals over a period, recurring payments), as the JSON it came
 * in: shown at once next time, offline too, while it's asked again.
 */
@Entity(tableName = "answers")
data class AnswerEntity(
    /** What was asked, e.g. "stats:<from>:<to>:<zone>:<account>". */
    @PrimaryKey val key: String,
    val body: String,
    /** When it came, in milliseconds: the oldest go first when there are too many. */
    val savedAt: Long,
)
