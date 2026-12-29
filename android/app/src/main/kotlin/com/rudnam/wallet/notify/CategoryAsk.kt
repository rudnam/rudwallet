package com.rudnam.wallet.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.rudnam.wallet.MainActivity
import com.rudnam.wallet.R
import com.rudnam.wallet.core.data.notify.PaymentAsker
import com.rudnam.wallet.core.data.repository.RecordRepository
import com.rudnam.wallet.core.data.repository.SaveResult
import com.rudnam.wallet.core.data.repository.WalletRepository
import com.rudnam.wallet.core.model.PaymentAsk
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.widget.WidgetUpdater
import dagger.Binds
import dagger.Module
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Asks where a payment goes the moment it's read: a notification with up to three categories,
 * each filing it with one tap, without opening the app. Tapping the notification itself opens
 * what's waiting for a check.
 */
@Singleton
class CategoryAsk @Inject constructor(
    @ApplicationContext private val context: Context,
    private val wallet: WalletRepository,
) : PaymentAsker {
    private val manager = NotificationManagerCompat.from(context)

    override suspend fun ask(payment: PaymentAsk) {
        val w = wallet.wallet.first() ?: return
        val categories = payment.categoryIds.mapNotNull(w::category).take(3)
        if (categories.isEmpty() || payment.amount <= 0) return
        val format = MoneyFormat(context.resources.configuration.locales[0], w.settings)
        val amount = format.money(payment.amount)
        val title = when {
            payment.payee.isEmpty() -> amount
            payment.kind == TransactionKind.Income -> context.getString(R.string.notify_ask_from, amount, payment.payee)
            else -> context.getString(R.string.notify_ask_at, amount, payment.payee)
        }
        val open = Intent(Intent.ACTION_VIEW, "${context.packageName}://open/review".toUri(), context, MainActivity::class.java)
        val builder = builder(context)
            .setContentTitle(title)
            .setContentText(w.account(payment.accountId)?.name)
            .setContentIntent(PendingIntent.getActivity(context, ID, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
        for (category in categories) {
            builder.addAction(0, category.name, CategoryReceiver.tap(context, payment.transactionId, category.id, context.getString(R.string.notify_ask_filed, amount, category.name)))
        }
        show(context, payment.transactionId, builder)
    }

    /** It's been filed (or dropped) in the app: nothing left to ask. */
    fun answered(transactionId: Long) = manager.cancel(tag(transactionId), ID)

    /** All of them were, at once. */
    fun allAnswered() {
        for (n in manager.activeNotifications) if (n.id == ID) manager.cancel(n.tag, ID)
    }

    companion object {
        private const val CHANNEL = "payment-category"

        /** With a tag of the record's own; AccessWatch's is 1. */
        private const val ID = 2

        private fun tag(transactionId: Long) = "payment-$transactionId"

        private fun builder(context: Context) = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setColor(ContextCompat.getColor(context, R.color.notification))
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setOnlyAlertOnce(true)

        /** In the place of the question, for a moment: where it went. */
        internal fun showFiled(context: Context, transactionId: Long, text: String) =
            show(context, transactionId, builder(context).setContentTitle(text).setTimeoutAfter(FILED_SHOWS_MS))

        private fun show(context: Context, transactionId: Long, notification: NotificationCompat.Builder) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return // Asked for as someone new turns their apps on, and in Settings › Payment notifications.
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // The payment app has just made its own sound: this one only appears.
                val channel = NotificationChannel(CHANNEL, context.getString(R.string.notify_ask_channel), NotificationManager.IMPORTANCE_DEFAULT)
                channel.setSound(null, null)
                channel.enableVibration(false)
                context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
            }
            NotificationManagerCompat.from(context).notify(tag(transactionId), ID, notification.build())
        }

        private const val FILED_SHOWS_MS = 4_000L
    }
}

/** A category tapped on the notification. It says where the payment went at once; the server hears as soon as it can. */
class CategoryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(RECORD, 0)
        val categoryId = intent.getLongExtra(CATEGORY, 0)
        if (id <= 0 || categoryId <= 0) return
        CategoryAsk.showFiled(context, id, intent.getStringExtra(FILED).orEmpty())
        val request = OneTimeWorkRequestBuilder<CategoryWorker>()
            .setInputData(workDataOf(RECORD to id, CATEGORY to categoryId))
            .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("payment-category-$id", ExistingWorkPolicy.REPLACE, request)
    }

    companion object {
        internal const val RECORD = "record"
        internal const val CATEGORY = "category"
        private const val FILED = "filed"

        /** What tapping a category sends. The address tells one button's from another's: extras alone don't. */
        internal fun tap(context: Context, transactionId: Long, categoryId: Long, filed: String): PendingIntent {
            val intent = Intent(context, CategoryReceiver::class.java)
                .setData("payment:$transactionId/$categoryId".toUri())
                .putExtra(RECORD, transactionId).putExtra(CATEGORY, categoryId).putExtra(FILED, filed)
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }
}

/** Files the payment, with the app closed too. One that's been dealt with since stays as it is. */
@HiltWorker
class CategoryWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val records: RecordRepository,
    private val widgets: WidgetUpdater,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when (records.file(inputData.getLong(CategoryReceiver.RECORD, 0), inputData.getLong(CategoryReceiver.CATEGORY, 0))) {
        SaveResult.Offline -> Result.retry()
        else -> {
            widgets.refresh()
            Result.success()
        }
    }

    // Before Android 12, expedited work runs as a foreground service, which says what it's doing.
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val id = inputData.getLong(CategoryReceiver.RECORD, 0)
        return ForegroundInfo(id.hashCode(), NotificationCompat.Builder(applicationContext, "payment-category").setSmallIcon(R.drawable.ic_launcher_monochrome).build())
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface NotifyModule {
    @Binds
    fun paymentAsker(ask: CategoryAsk): PaymentAsker
}
