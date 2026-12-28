package com.rudnam.wallet.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.rudnam.wallet.core.database.di.DatabaseModule
import java.io.File
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A phone that last ran an older build opens its database in this one, with what it hadn't sent yet still there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val schemas = File("schemas/com.rudnam.wallet.core.database.WalletDatabase")

    @Test
    fun `every past version opens in this one`() = runTest {
        val versions = schemas.list()!!.map { it.removeSuffix(".json").toInt() }.sorted()
        assertEquals((1..versions.last()).toList(), versions)
        for (version in versions.dropLast(1)) {
            context.deleteDatabase("wallet.db")
            SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath("wallet.db").apply { parentFile!!.mkdirs() }, null).use { old ->
                val schema = Json.parseToJsonElement(File(schemas, "$version.json").readText()).jsonObject["database"]!!.jsonObject
                fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
                for (table in schema["entities"]!!.jsonArray.map { it.jsonObject }) {
                    val name = table.text("tableName")
                    old.execSQL(table.text("createSql").replace("\${TABLE_NAME}", name))
                    for (index in table["indices"]?.jsonArray.orEmpty()) old.execSQL(index.jsonObject.text("createSql").replace("\${TABLE_NAME}", name))
                }
                for (query in schema["setupQueries"]!!.jsonArray) old.execSQL(query.jsonPrimitive.content)
                old.execSQL(
                    """INSERT INTO transactions (id, kind, amount, accountId, occurredAt, payee, note, status, source, sourceLabel, createdAt, tags)
                       VALUES (1, 'expense', 640, 1, 0, 'Matsuya', '', 'confirmed', 'manual', '', 0, '[]')""",
                )
                if (version >= 2) {
                    old.execSQL(
                        """INSERT INTO outbox (localId, clientId, kind, amount, accountId, occurredAt, payee, note, status, tags, createdAt, version)
                           VALUES (1, 'c1', 'expense', 720, 1, 0, 'Not sent', '', 'confirmed', '[]', 0, 0)""",
                    )
                }
                old.version = version
            }

            // As the app opens it. Room checks every table against the schema it expects.
            val db = DatabaseModule.database(context)
            val record = db.transactionDao().observeRange(Instant.EPOCH, Instant.now()).first().single()
            assertEquals("from version $version", "Matsuya", record.payee)
            assertNull(record.fundId)
            assertEquals("from version $version", if (version >= 2) listOf("Not sent") else emptyList<String>(), db.outboxDao().all().map { it.payee })
            db.close()
        }
    }
}
