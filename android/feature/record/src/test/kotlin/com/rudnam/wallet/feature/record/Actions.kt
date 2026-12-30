package com.rudnam.wallet.feature.record

import com.rudnam.wallet.core.model.Again
import com.rudnam.wallet.core.model.FundInput
import com.rudnam.wallet.core.model.MarketFund
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.ui.FundSaved
import com.rudnam.wallet.core.ui.PadKey
import java.time.Instant

/** Controls that do nothing, for drawing; a test overrides the ones it's about. */
internal open class NoRecordActions : RecordActions {
    override fun kind(kind: TransactionKind) {}
    override fun amount(amount: String) {}
    override fun pickCategory(id: Long?) {}
    override fun allCategories(show: Boolean) {}
    override fun payee(payee: String) {}
    override fun account(id: Long) {}
    override fun toAccount(id: Long) {}
    override fun fund(id: Long?) {}
    override fun units(units: String) {}
    override suspend fun searchFunds(query: String) = emptyList<MarketFund>()
    override suspend fun addFund(input: FundInput) = FundSaved.Done
    override fun time(at: Instant) {}
    override fun note(note: String) {}
    override fun addTag(text: String) {}
    override fun removeTag(tag: String) {}
    override fun save() {}
    override fun confirmChanges() {}
    override fun cancelChanges() {}
    override fun askDelete() {}
    override fun cancelDelete() {}
    override fun delete() {}
}

internal open class NoAddActions : AddActions {
    override fun kind(kind: TransactionKind) {}
    override fun press(key: PadKey) {}
    override fun account(id: Long) {}
    override fun toAccount(id: Long) {}
    override fun fund(id: Long?) {}
    override fun units(units: String) {}
    override suspend fun searchFunds(query: String) = emptyList<MarketFund>()
    override suspend fun addFund(input: FundInput) = FundSaved.Done
    override fun time(at: Instant) {}
    override fun payee(payee: String) {}
    override fun note(note: String) {}
    override fun addTag(text: String) {}
    override fun removeTag(tag: String) {}
    override fun save(categoryId: Long?) {}
    override fun add(again: Again) {}
}

internal open class NoPaymentActions : PaymentActions {
    override fun change(categoryId: Long?) {}
    override fun answer(all: Boolean) {}
    override fun note(note: String) {}
    override fun open(record: Transaction) {}
}
