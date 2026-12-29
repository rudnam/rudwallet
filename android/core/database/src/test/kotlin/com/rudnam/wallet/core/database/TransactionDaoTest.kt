package com.rudnam.wallet.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.rudnam.wallet.core.database.model.TransactionEntity
import com.rudnam.wallet.core.database.model.asEntity
import com.rudnam.wallet.core.database.model.asModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TransactionDaoTest {
    private lateinit var db: WalletDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), WalletDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun close() = db.close()

    private fun record(id: Long, at: String, tags: List<String> = emptyList()) = TransactionEntity(
        id, "expense", 100, 1, null, null, Instant.parse(at), "Shop", "", "confirmed", "manual", "", null, Instant.parse(at), tags,
    )

    @Test
    fun `replacing a month leaves the others alone and drops what the server no longer has`() = runTest {
        val dao = db.transactionDao()
        val nov = Instant.parse("2026-11-01T00:00:00Z")
        val dec = Instant.parse("2026-12-01T00:00:00Z")
        dao.upsert(listOf(record(1, "2026-10-31T12:00:00Z"), record(2, "2026-11-02T12:00:00Z"), record(3, "2026-11-03T12:00:00Z")))

        dao.replaceRange(nov, dec, listOf(record(3, "2026-11-03T12:00:00Z", tags = listOf("dinner")), record(4, "2026-11-05T12:00:00Z")))

        assertEquals(listOf(4L, 3L), dao.observeRange(nov, dec).first().map { it.id })
        assertEquals(listOf("dinner"), dao.observeRange(nov, dec).first()[1].tags)
        assertEquals(listOf(1L), dao.observeRange(Instant.EPOCH, nov).first().map { it.id })
    }

    @Test
    fun `a record to review keeps the category the server suggests`() = runTest {
        val dao = db.transactionDao()
        dao.replaceReview(listOf(record(1, "2026-11-02T12:00:00Z").copy(status = "review", suggestedCategoryId = 7)))

        val kept = dao.observeRange(Instant.EPOCH, Instant.parse("2027-01-01T00:00:00Z")).first().single()
        assertEquals(7L, kept.suggestedCategoryId)
        assertEquals(null, kept.categoryId)
        assertEquals(kept, kept.asModel().asEntity())
    }

    @Test
    fun `records confirmed at once stay in their month when the records to review are replaced`() = runTest {
        val dao = db.transactionDao()
        val oct = Instant.parse("2026-10-01T00:00:00Z")
        val nov = Instant.parse("2026-11-01T00:00:00Z")
        db.walletDao().insertCategories(
            listOf(com.rudnam.wallet.core.database.model.CategoryEntity(7, 0, "Food", "expense", "", "", null)),
        )
        fun review(id: Long, duplicateOf: Long? = null) =
            record(id, "2026-10-${10 + id}T12:00:00Z").copy(status = "review", duplicateOfId = duplicateOf)
        // 3 is a possible duplicate: the server doesn't confirm it.
        dao.upsert(listOf(review(1), review(2), review(3, duplicateOf = 1)))

        dao.categorizeAll(listOf(1, 2, 3), 7)
        dao.confirmAll(listOf(1, 2, 3))
        dao.replaceReview(listOf(review(3, duplicateOf = 1).copy(categoryId = 7)))

        val october = dao.observeRange(oct, nov).first().associateBy { it.id }
        assertEquals(setOf(1L, 2L, 3L), october.keys)
        assertEquals(listOf("confirmed", "confirmed", "review"), listOf(1L, 2L, 3L).map { october.getValue(it).status })
        assertEquals(7L, october.getValue(2).categoryId)
    }

    @Test
    fun `an investment account's records are those into and out of it, and are replaced alone`() = runTest {
        val dao = db.transactionDao()
        fun buy(id: Long, from: Long, to: Long) = record(id, "2026-11-0${id}T12:00:00Z").copy(kind = "transfer", accountId = from, toAccountId = to, fundId = 61, units = 100)
        dao.upsert(listOf(buy(1, from = 2, to = 6), buy(2, from = 6, to = 2), record(3, "2026-11-03T12:00:00Z")))
        assertEquals(listOf(2L, 1L), dao.observeAccount(6).first().map { it.id })
        assertEquals(61L to 100L, dao.observeAccount(6).first().last().asModel().let { it.fundId to it.units })

        // One was deleted elsewhere.
        dao.replaceAccount(6, listOf(buy(1, from = 2, to = 6)))
        assertEquals(listOf(1L), dao.observeAccount(6).first().map { it.id })
        assertEquals(listOf(3L, 1L), dao.observeRange(Instant.EPOCH, Instant.parse("2027-01-01T00:00:00Z")).first().map { it.id })
    }
}
