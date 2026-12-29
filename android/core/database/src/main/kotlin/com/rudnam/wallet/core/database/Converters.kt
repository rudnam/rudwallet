package com.rudnam.wallet.core.database

import androidx.room.TypeConverter
import java.time.Instant
import kotlinx.serialization.json.Json

internal class Converters {
    @TypeConverter
    fun instantToMillis(value: Instant?): Long? = value?.toEpochMilli()

    @TypeConverter
    fun millisToInstant(value: Long?): Instant? = value?.let(Instant::ofEpochMilli)

    @TypeConverter
    fun tagsToJson(value: List<String>): String = Json.encodeToString(value)

    @TypeConverter
    fun jsonToTags(value: String): List<String> = Json.decodeFromString(value)

    @TypeConverter
    fun idsToJson(value: List<Long>): String = Json.encodeToString(value)

    @TypeConverter
    fun jsonToIds(value: String): List<Long> = Json.decodeFromString(value)
}
