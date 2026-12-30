package com.rudnam.wallet.feature.record

import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.TransactionStatus
import com.rudnam.wallet.core.testing.SampleWallet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordFormTest {
    @Test
    fun `an edit says what it changes, and an untouched date isn't a change`() {
        val record = SampleWallet.records.first { it.id == 18L }
        val form = RecordForm.from(record, 0).copy(amount = "1,500", tags = record.tags + "friday")
        val input = form.toInput(0, record)!!
        assertEquals(record.occurredAt, input.occurredAt)
        assertEquals(TransactionStatus.Confirmed, input.status)
        val changes = describeChanges(record, input)
        assertEquals(listOf(Change.Field.Amount, Change.Field.Tags), changes.map { it.field })
        assertEquals(Change.Value.Money(1500), changes[0].after)
    }

    @Test
    fun `changes are listed in priority order`() {
        val record = SampleWallet.records.first { it.id == 18L }
        val input = RecordForm(
            kind = TransactionKind.Expense,
            amount = "1,500",
            categoryId = 999L,
            accountId = 999L,
            occurredAt = record.occurredAt.plusSeconds(120),
            payee = "Other Shop",
            note = "New note",
            tags = listOf("other"),
        ).toInput(0, record)!!
        val changes = describeChanges(record, input)
        assertEquals(
            listOf(
                Change.Field.Amount,
                Change.Field.Category,
                Change.Field.Account,
                Change.Field.Date,
                Change.Field.Note,
                Change.Field.Payee,
                Change.Field.Tags,
            ),
            changes.map { it.field },
        )
    }

    @Test
    fun `a transfer has no category or payee, and an amount is required`() {
        val form = RecordForm(occurredAt = SampleWallet.now, kind = TransactionKind.Transfer, amount = "10,000", categoryId = 10, payee = "x", accountId = 2, toAccountId = 3)
        val input = form.toInput(0, null)!!
        assertNull(input.categoryId)
        assertEquals("", input.payee)
        assertEquals(3L, input.toAccountId)
        assertNull(form.copy(amount = "").toInput(0, null))
    }

    @Test
    fun `tags are tidied and kept once`() {
        assertEquals(listOf("trip"), addTag(emptyList(), " #trip "))
        assertEquals(listOf("Trip"), addTag(listOf("Trip"), "trip"))
        assertEquals(List(MAX_TAGS) { "t$it" }, addTag(List(MAX_TAGS) { "t$it" }, "more"))
    }
}
