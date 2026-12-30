package com.rudnam.wallet.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.rudnam.wallet.core.database.model.AccountEntity
import com.rudnam.wallet.core.database.model.BudgetEntity
import com.rudnam.wallet.core.database.model.CategoryEntity
import com.rudnam.wallet.core.database.model.FundEntity
import com.rudnam.wallet.core.database.model.TransactionEntity
import com.rudnam.wallet.core.database.model.WalletEntity
import java.time.Instant
import kotlinx.coroutines.flow.Flow

@Dao
interface WalletDao {
    @Query("SELECT * FROM wallet WHERE id = 0")
    fun observeWallet(): Flow<WalletEntity?>

    @Query("SELECT * FROM accounts ORDER BY position")
    fun observeAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM categories ORDER BY position")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM funds ORDER BY position")
    fun observeFunds(): Flow<List<FundEntity>>

    /** Replaces the settings, accounts, categories and funds with the server's, in one go. */
    @Transaction
    suspend fun replaceWallet(wallet: WalletEntity, accounts: List<AccountEntity>, categories: List<CategoryEntity>, funds: List<FundEntity>) {
        upsertWallet(wallet)
        deleteAccounts()
        insertAccounts(accounts)
        deleteCategories()
        insertCategories(categories)
        deleteFunds()
        insertFunds(funds)
    }

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun upsertWallet(wallet: WalletEntity)

    /** Puts the accounts in this order, the first first, at once (Wallet's card stack). */
    @Transaction
    suspend fun reorderAccounts(ids: List<Long>) {
        ids.forEachIndexed { i, id -> setPosition(id, i) }
    }

    @Query("UPDATE accounts SET position = :position WHERE id = :id")
    suspend fun setPosition(id: Long, position: Int)

    @Query("DELETE FROM accounts")
    suspend fun deleteAccounts()

    @Insert
    suspend fun insertAccounts(accounts: List<AccountEntity>)

    @Query("DELETE FROM categories")
    suspend fun deleteCategories()

    @Insert
    suspend fun insertCategories(categories: List<CategoryEntity>)

    @Query("DELETE FROM funds")
    suspend fun deleteFunds()

    @Insert
    suspend fun insertFunds(funds: List<FundEntity>)
}

@Dao
interface TransactionDao {
    /** Records in [from, to), newest first, as the server lists them. */
    @Query("SELECT * FROM transactions WHERE occurredAt >= :from AND occurredAt < :to ORDER BY occurredAt DESC, id DESC")
    fun observeRange(from: Instant, to: Instant): Flow<List<TransactionEntity>>

    /**
     * Makes [from, to) what the server says it is: records deleted or moved
     * out of the period elsewhere go, and the rest are replaced.
     */
    @Transaction
    suspend fun replaceRange(from: Instant, to: Instant, records: List<TransactionEntity>) {
        deleteRange(from, to)
        upsert(records)
    }

    @Query("DELETE FROM transactions WHERE occurredAt >= :from AND occurredAt < :to")
    suspend fun deleteRange(from: Instant, to: Instant)

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun upsert(records: List<TransactionEntity>)

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun get(id: Long): TransactionEntity?

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun delete(id: Long)

    /** Records waiting for a check, from any month, newest first. */
    @Query("SELECT * FROM transactions WHERE status = 'review' ORDER BY occurredAt DESC, id DESC")
    fun observeReview(): Flow<List<TransactionEntity>>

    /** Makes the records to review what the server says they are (some were confirmed or deleted elsewhere). */
    @Transaction
    suspend fun replaceReview(records: List<TransactionEntity>) {
        deleteReview()
        upsert(records)
    }

    @Query("DELETE FROM transactions WHERE status = 'review'")
    suspend fun deleteReview()

    @Query("DELETE FROM transactions WHERE id IN (:ids)")
    suspend fun deleteAll(ids: List<Long>)

    /**
     * The server confirmed these (POST /api/transactions/bulk, "confirm"): the
     * ones it confirms, records to review that are ready (BulkConfirm in
     * internal/wallet). They stay on the phone as confirmed records, so they
     * show in their month at once, whichever month it is.
     */
    @Query(
        """UPDATE transactions SET status = 'confirmed'
           WHERE id IN (:ids) AND status = 'review' AND kind <> 'transfer'
             AND categoryId IS NOT NULL AND amount > 0 AND duplicateOfId IS NULL""",
    )
    suspend fun confirmAll(ids: List<Long>)

    /** The server gave these a category, or none ("categorize"): only records of the category's kind, never transfers. */
    @Query(
        """UPDATE transactions SET categoryId = :categoryId
           WHERE id IN (:ids) AND kind <> 'transfer'
             AND (:categoryId IS NULL OR kind = (SELECT kind FROM categories WHERE id = :categoryId))""",
    )
    suspend fun categorizeAll(ids: List<Long>, categoryId: Long?)

    /** The user put a shop's records under a category (PUT /api/shops/category). */
    @Query(
        """UPDATE transactions SET categoryId = :categoryId
           WHERE payee = :payee AND status = 'confirmed' AND kind = (SELECT kind FROM categories WHERE id = :categoryId)""",
    )
    suspend fun categorizeShop(payee: String, categoryId: Long)

    /** Every record of [accountId]'s the phone has, newest first. */
    @Query("SELECT * FROM transactions WHERE accountId = :accountId OR toAccountId = :accountId ORDER BY occurredAt DESC, id DESC")
    fun observeAccount(accountId: Long): Flow<List<TransactionEntity>>

    /** Makes [accountId]'s records what the server says they are. */
    @Transaction
    suspend fun replaceAccount(accountId: Long, records: List<TransactionEntity>) {
        deleteForAccount(accountId)
        upsert(records)
    }

    /** An account was deleted, and every record in it with it. */
    @Query("DELETE FROM transactions WHERE accountId = :accountId OR toAccountId = :accountId")
    suspend fun deleteForAccount(accountId: Long)

    /** A category was deleted: its records have none now. */
    @Query("UPDATE transactions SET categoryId = NULL WHERE categoryId = :categoryId")
    suspend fun uncategorize(categoryId: Long)

    /** Records since [from] the phone has, newest first. */
    @Query("SELECT * FROM transactions WHERE occurredAt >= :from ORDER BY occurredAt DESC, id DESC")
    suspend fun since(from: Instant): List<TransactionEntity>
}

@Dao
interface BudgetDao {
    // The server lists budgets by id, so a budget made here goes last without renumbering the rest.
    @Query("SELECT * FROM budgets ORDER BY id")
    fun observeBudgets(): Flow<List<BudgetEntity>>

    /** A budget made or changed here. */
    @Upsert
    suspend fun upsert(budget: BudgetEntity)

    @Query("DELETE FROM budgets WHERE id = :id")
    suspend fun delete(id: Long)

    /** A category was deleted, and its budgets with it. */
    @Query("DELETE FROM budgets WHERE categoryId = :categoryId")
    suspend fun deleteForCategory(categoryId: Long)

    @Transaction
    suspend fun replaceAll(budgets: List<BudgetEntity>) {
        deleteAll()
        insert(budgets)
    }

    @Query("DELETE FROM budgets")
    suspend fun deleteAll()

    @Insert
    suspend fun insert(budgets: List<BudgetEntity>)
}
