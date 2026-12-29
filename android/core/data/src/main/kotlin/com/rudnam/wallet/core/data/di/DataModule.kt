package com.rudnam.wallet.core.data.di

import com.rudnam.wallet.core.data.notify.PaymentApps
import com.rudnam.wallet.core.data.notify.PhonePaymentApps
import com.rudnam.wallet.core.data.repository.AccountRepository
import com.rudnam.wallet.core.data.repository.ActivityRepository
import com.rudnam.wallet.core.data.repository.AuthRepository
import com.rudnam.wallet.core.data.repository.GoalRepository
import com.rudnam.wallet.core.data.repository.ImportRepository
import com.rudnam.wallet.core.data.repository.InsightsRepository
import com.rudnam.wallet.core.data.repository.InvestmentRepository
import com.rudnam.wallet.core.data.repository.MomentsRepository
import com.rudnam.wallet.core.data.repository.OfflineFirstActivityRepository
import com.rudnam.wallet.core.data.repository.OfflineFirstRecordRepository
import com.rudnam.wallet.core.data.repository.OfflineFirstWalletRepository
import com.rudnam.wallet.core.data.repository.RecordRepository
import com.rudnam.wallet.core.data.repository.RecurringRepository
import com.rudnam.wallet.core.data.repository.ServerAccountRepository
import com.rudnam.wallet.core.data.repository.ServerAuthRepository
import com.rudnam.wallet.core.data.repository.ServerGoalRepository
import com.rudnam.wallet.core.data.repository.ServerImportRepository
import com.rudnam.wallet.core.data.repository.ServerInsightsRepository
import com.rudnam.wallet.core.data.repository.ServerInvestmentRepository
import com.rudnam.wallet.core.data.repository.ServerMomentsRepository
import com.rudnam.wallet.core.data.repository.ServerRecurringRepository
import com.rudnam.wallet.core.data.repository.ServerSettingsRepository
import com.rudnam.wallet.core.data.repository.ServerStartRepository
import com.rudnam.wallet.core.data.repository.ServerUpdateRepository
import com.rudnam.wallet.core.data.repository.ServerUserRepository
import com.rudnam.wallet.core.data.repository.SettingsRepository
import com.rudnam.wallet.core.data.repository.StartRepository
import com.rudnam.wallet.core.data.repository.UpdateRepository
import com.rudnam.wallet.core.data.repository.UserRepository
import com.rudnam.wallet.core.data.repository.WalletRepository
import com.rudnam.wallet.core.data.sync.OutboxScheduler
import com.rudnam.wallet.core.data.sync.WorkManagerOutboxScheduler
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface DataModule {
    @Binds
    fun paymentApps(impl: PhonePaymentApps): PaymentApps

    @Binds
    fun walletRepository(impl: OfflineFirstWalletRepository): WalletRepository

    @Binds
    fun updateRepository(impl: ServerUpdateRepository): UpdateRepository

    @Binds
    fun recordRepository(impl: OfflineFirstRecordRepository): RecordRepository

    @Binds
    fun activityRepository(impl: OfflineFirstActivityRepository): ActivityRepository

    @Binds
    fun accountRepository(impl: ServerAccountRepository): AccountRepository

    @Binds
    fun investmentRepository(impl: ServerInvestmentRepository): InvestmentRepository

    @Binds
    fun insightsRepository(impl: ServerInsightsRepository): InsightsRepository

    @Binds
    fun goalRepository(impl: ServerGoalRepository): GoalRepository

    @Binds
    fun momentsRepository(impl: ServerMomentsRepository): MomentsRepository

    @Binds
    fun startRepository(impl: ServerStartRepository): StartRepository

    @Binds
    fun recurringRepository(impl: ServerRecurringRepository): RecurringRepository

    @Binds
    fun settingsRepository(impl: ServerSettingsRepository): SettingsRepository

    @Binds
    fun userRepository(impl: ServerUserRepository): UserRepository

    @Binds
    fun importRepository(impl: ServerImportRepository): ImportRepository

    @Binds
    fun authRepository(impl: ServerAuthRepository): AuthRepository

    @Binds
    fun outboxScheduler(impl: WorkManagerOutboxScheduler): OutboxScheduler
}
