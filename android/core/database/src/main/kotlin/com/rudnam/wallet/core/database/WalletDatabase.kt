package com.rudnam.wallet.core.database

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.rudnam.wallet.core.database.dao.AnswerDao
import com.rudnam.wallet.core.database.dao.BudgetDao
import com.rudnam.wallet.core.database.dao.OutboxDao
import com.rudnam.wallet.core.database.dao.TransactionDao
import com.rudnam.wallet.core.database.dao.WalletDao
import com.rudnam.wallet.core.database.model.AccountEntity
import com.rudnam.wallet.core.database.model.AnswerEntity
import com.rudnam.wallet.core.database.model.BudgetEntity
import com.rudnam.wallet.core.database.model.CategoryEntity
import com.rudnam.wallet.core.database.model.OutboxEntity
import com.rudnam.wallet.core.database.model.TransactionEntity
import com.rudnam.wallet.core.database.model.WalletEntity

/**
 * The phone's copy of the signed-in user's wallet. Everything in it but
 * the outbox (records not sent yet) can be fetched again; it's all emptied
 * on signing out. Each version's schema is
 * kept in schemas/ (exportSchema): a new version adds a migration, tested
 * against them, rather than dropping what's there.
 */
@Database(
    entities = [
        WalletEntity::class, AccountEntity::class, CategoryEntity::class, TransactionEntity::class, BudgetEntity::class,
        OutboxEntity::class, AnswerEntity::class,
    ],
    version = 5,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), // 2: the outbox
        AutoMigration(from = 3, to = 4), // 4: the server's answers (Insights, recurring)
    ],
)
@TypeConverters(Converters::class)
abstract class WalletDatabase : RoomDatabase() {
    companion object {
        /** 3: subcategories. Written out, as a nullable column needs nothing else. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `categories` ADD COLUMN `parentId` INTEGER")
            }
        }

        /** 5: whether the wallet's currency was chosen (the welcome step). */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `wallet` ADD COLUMN `currencyChosen` INTEGER NOT NULL DEFAULT 1")
            }
        }
    }

    abstract fun walletDao(): WalletDao

    abstract fun transactionDao(): TransactionDao

    abstract fun budgetDao(): BudgetDao

    abstract fun outboxDao(): OutboxDao

    abstract fun answerDao(): AnswerDao
}
