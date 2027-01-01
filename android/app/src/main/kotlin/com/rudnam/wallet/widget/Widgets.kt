package com.rudnam.wallet.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.net.toUri
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.rudnam.wallet.MainActivity
import com.rudnam.wallet.R
import com.rudnam.wallet.core.data.widget.WidgetData
import com.rudnam.wallet.core.data.widget.WidgetSummaries
import com.rudnam.wallet.core.model.WidgetSummary
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Currency
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** This month: spent so far, what's left of the overall budget, and payments to check. */
class MonthWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = WidgetUpdater.refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        // Resized: before Android 12 the widget picks its layout here (one row tall, or more); redraw from the saved summary.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return
        val saved = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java).summaries().saved()
        manager.updateAppWidget(id, WidgetViews.month(context, saved?.let { WidgetData.Summary(it) } ?: WidgetData.Offline, options))
    }
}

/** Budgets: each monthly budget with a meter, as many as the widget is tall enough for. */
class BudgetsWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = WidgetUpdater.refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        // Resized: redraw from the saved summary, so it's instant.
        val saved = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java).summaries().saved()
        manager.updateAppWidget(id, WidgetViews.budgets(context, saved?.let { WidgetData.Summary(it) } ?: WidgetData.Offline, options))
    }
}

/** Net worth: total balance and active accounts. */
class NetWorthWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = WidgetUpdater.refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        val saved = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java).summaries().saved()
        manager.updateAppWidget(id, WidgetViews.netWorth(context, saved?.let { WidgetData.Summary(it) } ?: WidgetData.Offline, options))
    }
}

/** Goals: active goals and how far along each one is. */
class GoalsWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = WidgetUpdater.refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        val saved = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java).summaries().saved()
        manager.updateAppWidget(id, WidgetViews.goals(context, saved?.let { WidgetData.Summary(it) } ?: WidgetData.Offline, options))
    }
}

/** New record: one button that opens the app on the record sheet. Needs no connecting. */
class NewRecordWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, WidgetViews.newRecord(context))
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun summaries(): WidgetSummaries
}

/** Fetches the summary and redraws every data widget; WorkManager runs it, so it may outlive the broadcast. */
@HiltWorker
class WidgetsWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val summaries: WidgetSummaries,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val data = summaries.fetch()
        val manager = AppWidgetManager.getInstance(applicationContext)
        for (id in manager.getAppWidgetIds(ComponentName(applicationContext, MonthWidget::class.java))) {
            manager.updateAppWidget(id, WidgetViews.month(applicationContext, data, manager.getAppWidgetOptions(id)))
        }
        for (id in manager.getAppWidgetIds(ComponentName(applicationContext, BudgetsWidget::class.java))) {
            manager.updateAppWidget(id, WidgetViews.budgets(applicationContext, data, manager.getAppWidgetOptions(id)))
        }
        for (id in manager.getAppWidgetIds(ComponentName(applicationContext, NetWorthWidget::class.java))) {
            manager.updateAppWidget(id, WidgetViews.netWorth(applicationContext, data, manager.getAppWidgetOptions(id)))
        }
        for (id in manager.getAppWidgetIds(ComponentName(applicationContext, GoalsWidget::class.java))) {
            manager.updateAppWidget(id, WidgetViews.goals(applicationContext, data, manager.getAppWidgetOptions(id)))
        }
        val newRecordIds = manager.getAppWidgetIds(ComponentName(applicationContext, NewRecordWidget::class.java))
        if (newRecordIds.isNotEmpty()) {
            manager.updateAppWidget(newRecordIds, WidgetViews.newRecord(applicationContext))
        }
        return Result.success()
    }
}

/** Asks the widgets to redraw: when the app is left, and after signing in or out. */
@Singleton
class WidgetUpdater @Inject constructor(@ApplicationContext private val context: Context) {
    fun refresh() = refresh(context)

    companion object {
        fun refresh(context: Context) {
            val work = WorkManager.getInstance(context)
            // WorkManager turns a receiver of its own off when no work is left, and on again when
            // work comes; each switch is a PACKAGE_CHANGED, on which the launcher reloads the
            // widgets (drawing their layouts bare) and asks them to update, which enqueued work
            // again: a loop, redrawing the widgets every second. Work that's always pending (as
            // Glance does) keeps the receiver on, so there's no switch.
            work.enqueueUniqueWork(
                "widgets-keep-alive",
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<KeepAliveWorker>().setInitialDelay(3650, TimeUnit.DAYS).build(),
            )
            work.enqueueUniqueWork("widgets", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<WidgetsWorker>().build())
        }
    }
}

/** Never runs (see [WidgetUpdater.refresh]); if ten years pass, it does nothing. */
class KeepAliveWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork() = Result.success()
}

/** Draws the widgets into their layouts (res/layout/widget_*.xml). */
internal object WidgetViews {
    /** From this height (dp) the month widget is drawn in full; below it, in one row (widget_month_row.xml). */
    private const val FULL_DP = 100

    /** From this height (dp) the one-row widget has room for its label ("Spent this month") above the figure. */
    private const val LABELLED_DP = 80

    /**
     * The month widget at the size it is ([options]). From Android 12 it carries every layout and
     * the launcher shows the one that fits, as it's resized; before, it's drawn for its height.
     */
    fun month(c: Context, data: WidgetData, options: Bundle? = null): RemoteViews =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RemoteViews(
                mapOf(
                    SizeF(0f, 0f) to month(c, data, full = false),
                    SizeF(0f, LABELLED_DP.toFloat()) to month(c, data, full = false, labelled = true),
                    SizeF(0f, FULL_DP.toFloat()) to month(c, data, full = true),
                ),
            )
        } else {
            val height = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0
            month(c, data, full = height == 0 || height >= FULL_DP, labelled = height >= LABELLED_DP)
        }

    /**
     * Says what Wallet's month line says: spent so far, the overall budget's meter and what it means today, else the total balance.
     * One row tall, the figure (red when over budget), payments to check and the meter: no line under it, no add button;
     * [labelled], with the label above the figure too.
     */
    internal fun month(c: Context, data: WidgetData, full: Boolean, labelled: Boolean = false, pace: Float = monthProgress()): RemoteViews {
        val lc = localized(c)
        val v = RemoteViews(lc.packageName, if (full) R.layout.widget_month else R.layout.widget_month_row)
        v.setTextViewText(R.id.eyebrow, lc.getString(R.string.widget_spent_this_month))
        if (full) {
            v.setOnClickPendingIntent(R.id.add, open(lc, "add"))
            v.setContentDescription(R.id.add, lc.getString(R.string.widget_add))
        }
        val s = (data as? WidgetData.Summary)?.summary ?: return v.also { message(it, lc, data) }
        v.setViewVisibility(R.id.content, View.VISIBLE)
        v.setViewVisibility(R.id.message, View.GONE)
        v.setOnClickPendingIntent(R.id.root, open(lc, "home"))
        v.setTextViewText(R.id.spent, money(lc, s, s.spent))
        if (!full && labelled) v.setViewVisibility(R.id.eyebrow, View.VISIBLE)
        val budget = s.budget
        if (!full) {
            // One row tall, there's the figure and the meter, no line: the figure turns red when over budget.
            val over = budget?.let { meter(v, lc, s.spent, it.amount, pace) }
            if (budget == null) v.setViewVisibility(R.id.meter_box, View.GONE)
            v.setTextColor(R.id.spent, lc.getColor(if (over == true) R.color.widget_danger else R.color.widget_text))
        } else if (budget != null) {
            val over = meter(v, lc, s.spent, budget.amount, pace)
            v.setTextColor(R.id.detail, lc.getColor(if (over) R.color.widget_danger else R.color.widget_muted))
            v.setTextViewText(
                R.id.detail,
                if (over) {
                    lc.getString(R.string.widget_over_budget, money(lc, s, s.spent - budget.amount))
                } else {
                    lc.getString(R.string.widget_left, money(lc, s, budget.amount - s.spent))
                },
            )
        } else {
            v.setViewVisibility(R.id.meter_box, View.GONE)
            v.setTextColor(R.id.detail, lc.getColor(R.color.widget_muted))
            v.setTextViewText(R.id.detail, lc.getString(R.string.widget_balance, money(lc, s, s.balance)))
        }
        if (s.reviewCount > 0) {
            v.setViewVisibility(R.id.review, View.VISIBLE)
            v.setTextViewText(R.id.review, lc.getString(R.string.widget_to_check, s.reviewCount))
            v.setOnClickPendingIntent(R.id.review, open(lc, "review"))
        } else {
            v.setViewVisibility(R.id.review, View.GONE)
        }
        return v
    }

    /** Each budget row is about this tall, and the title takes the rest. */
    private const val ROW_DP = 40
    private const val TITLE_DP = 42

    fun budgets(c: Context, data: WidgetData, options: Bundle?, pace: Float = monthProgress()): RemoteViews {
        val lc = localized(c)
        val v = RemoteViews(lc.packageName, R.layout.widget_budgets)
        v.setTextViewText(R.id.eyebrow, lc.getString(R.string.widget_budgets_in, YearMonth.now().month.getDisplayName(TextStyle.FULL_STANDALONE, locale(lc))))
        v.removeAllViews(R.id.rows)
        val s = (data as? WidgetData.Summary)?.summary ?: return v.also { message(it, lc, data) }
        v.setOnClickPendingIntent(R.id.root, open(lc, "budgets"))
        if (s.budgets.isEmpty()) {
            v.setViewVisibility(R.id.content, View.GONE)
            v.setViewVisibility(R.id.message, View.VISIBLE)
            v.setTextViewText(R.id.message, lc.getString(R.string.widget_no_budgets))
            return v
        }
        v.setViewVisibility(R.id.content, View.VISIBLE)
        v.setViewVisibility(R.id.message, View.GONE)
        // As many rows as the widget is tall enough for.
        val height = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0
        val fits = if (height > 0) maxOf(1, (height - TITLE_DP) / ROW_DP) else 3
        for (b in s.budgets.take(fits)) {
            val row = RemoteViews(lc.packageName, R.layout.widget_budget_row)
            row.setTextViewText(R.id.name, b.name)
            val over = meter(row, lc, b.spent, b.amount, pace)
            row.setTextViewText(
                R.id.left,
                if (over) lc.getString(R.string.widget_over, money(lc, s, b.spent - b.amount)) else lc.getString(R.string.widget_left, money(lc, s, b.amount - b.spent)),
            )
            row.setTextColor(R.id.left, lc.getColor(if (over) R.color.widget_danger else R.color.widget_text))
            v.addView(R.id.rows, row)
        }
        return v
    }

    /** Net worth: total balance and as many accounts as fit. */
    fun netWorth(c: Context, data: WidgetData, options: Bundle? = null): RemoteViews {
        val lc = localized(c)
        val v = RemoteViews(lc.packageName, R.layout.widget_net_worth)
        v.setTextViewText(R.id.eyebrow, lc.getString(R.string.widget_net_worth_label))
        v.removeAllViews(R.id.rows)
        val s = (data as? WidgetData.Summary)?.summary ?: return v.also { message(it, lc, data) }
        v.setViewVisibility(R.id.content, View.VISIBLE)
        v.setViewVisibility(R.id.message, View.GONE)
        v.setOnClickPendingIntent(R.id.root, open(lc, "home"))
        v.setTextViewText(R.id.balance, money(lc, s, s.balance))
        val height = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0
        val fits = if (height > 0) maxOf(1, (height - 76) / 28) else 3
        for (a in s.accounts.take(fits)) {
            val row = RemoteViews(lc.packageName, R.layout.widget_account_row)
            row.setTextViewText(R.id.name, a.name)
            row.setTextViewText(R.id.amount, money(lc, s, a.balance))
            v.addView(R.id.rows, row)
        }
        return v
    }

    /** Goals: active goals and how far along each one is. */
    fun goals(c: Context, data: WidgetData, options: Bundle? = null): RemoteViews {
        val lc = localized(c)
        val v = RemoteViews(lc.packageName, R.layout.widget_goals)
        v.setTextViewText(R.id.eyebrow, lc.getString(R.string.widget_goals_label))
        v.removeAllViews(R.id.rows)
        val s = (data as? WidgetData.Summary)?.summary ?: return v.also { message(it, lc, data) }
        v.setOnClickPendingIntent(R.id.root, open(lc, "goals"))
        if (s.goals.isEmpty()) {
            v.setViewVisibility(R.id.content, View.GONE)
            v.setViewVisibility(R.id.message, View.VISIBLE)
            v.setTextViewText(R.id.message, lc.getString(R.string.widget_no_goals))
            return v
        }
        v.setViewVisibility(R.id.content, View.VISIBLE)
        v.setViewVisibility(R.id.message, View.GONE)
        val height = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0
        val fits = if (height > 0) maxOf(1, (height - TITLE_DP) / ROW_DP) else 3
        for (g in s.goals.take(fits)) {
            val row = RemoteViews(lc.packageName, R.layout.widget_goal_row)
            row.setTextViewText(R.id.name, g.name)
            val pct = if (g.amount <= 0) 100 else ((g.saved * 100) / g.amount).toInt().coerceIn(0, 100)
            val progress = if (g.amount <= 0) 1000 else minOf(1000L, g.saved * 1000 / g.amount).toInt().coerceAtLeast(0)
            row.setProgressBar(R.id.meter, 1000, progress, false)
            row.setTextViewText(R.id.progress_text, if (g.saved >= g.amount) lc.getString(R.string.widget_goal_ready) else "$pct%")
            v.addView(R.id.rows, row)
        }
        return v
    }

    /** New record: one button that opens the record sheet. */
    fun newRecord(c: Context): RemoteViews {
        val lc = localized(c)
        val v = RemoteViews(lc.packageName, R.layout.widget_new_record)
        v.setOnClickPendingIntent(R.id.root, open(lc, "add"))
        v.setContentDescription(R.id.root, lc.getString(R.string.widget_add))
        return v
    }

    /**
     * A Context in the app's own language (AppCompat per-app locale), when one is set.
     * The launcher inflates widget layouts in the phone's language, and on Android 12 and older
     * applicationContext also stays in the phone's language, so widget strings are resolved here.
     */
    private fun localized(c: Context): Context {
        val tags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if (tags.isEmpty()) return c
        val config = Configuration(c.resources.configuration)
        config.setLocales(LocaleList.forLanguageTags(tags))
        return c.createConfigurationContext(config)
    }

    private fun locale(c: Context): Locale = c.resources.configuration.locales[0] ?: Locale.getDefault()

    /** Signed out, or offline with nothing saved: one line, and a tap opens the app. */
    private fun message(v: RemoteViews, c: Context, data: WidgetData) {
        v.setViewVisibility(R.id.content, View.GONE)
        v.setViewVisibility(R.id.message, View.VISIBLE)
        v.setTextViewText(R.id.message, c.getString(if (data == WidgetData.Offline) R.string.widget_offline else R.string.widget_sign_in))
        v.setOnClickPendingIntent(R.id.root, open(c, "home"))
    }

    /** How far along the current month today is, 0..1. */
    internal fun monthProgress(today: LocalDate = LocalDate.now()): Float =
        (today.dayOfMonth.toFloat() / today.lengthOfMonth().toFloat()).coerceIn(0f, 1f)

    /**
     * Fills the budget's bar (green behind pace, orange ahead of pace, red over budget) and draws
     * a vertical "today" pace notch over it. Returns whether spending is over budget.
     */
    private fun meter(v: RemoteViews, c: Context, spent: Long, amount: Long, pace: Float): Boolean {
        val over = spent > amount
        val share = if (amount <= 0) 1f else spent.toFloat() / amount.toFloat()
        val ahead = !over && share > pace
        // ProgressBar takes ints; per mille keeps any amount in range.
        val progress = if (amount <= 0) 1000 else minOf(1000L, spent * 1000 / amount).toInt()
        v.setViewVisibility(R.id.meter_box, View.VISIBLE)
        v.setViewVisibility(R.id.meter, if (!over && !ahead) View.VISIBLE else View.GONE)
        v.setViewVisibility(R.id.meter_ahead, if (ahead) View.VISIBLE else View.GONE)
        v.setViewVisibility(R.id.meter_over, if (over) View.VISIBLE else View.GONE)
        val active = when {
            over -> R.id.meter_over
            ahead -> R.id.meter_ahead
            else -> R.id.meter
        }
        v.setProgressBar(active, 1000, progress, false)
        v.setImageViewBitmap(R.id.meter_pace, paceBitmap(c, pace))
        return over
    }

    /** Crisp vertical "today" tick drawn onto a transparent bitmap so it overlays cleanly on any launcher. */
    private fun paceBitmap(c: Context, pace: Float): Bitmap {
        val width = 400
        val height = 28
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val x = (pace.coerceIn(0f, 1f) * width).coerceIn(8f, width - 8f)
        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c.getColor(R.color.widget_bg) }
        val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c.getColor(R.color.widget_text) }
        canvas.drawRoundRect(RectF(x - 5f, 0f, x + 5f, height.toFloat()), 4f, 4f, halo)
        canvas.drawRoundRect(RectF(x - 2.5f, 2f, x + 2.5f, height - 2f), 2.5f, 2.5f, tick)
        return bmp
    }

    /** Days left in the month, today included, as the app counts them. */

    /** Opens the app at a page, e.g. "add" for the record sheet (MainActivity's <package>://open/<page>). */
    fun open(c: Context, page: String): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, "${c.packageName}://open/$page".toUri(), c, MainActivity::class.java)
        // One PendingIntent per page: the request code tells them apart.
        return PendingIntent.getActivity(c, page.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun money(c: Context, s: WidgetSummary, minor: Long): String {
        val format = NumberFormat.getCurrencyInstance(locale(c)).apply {
            runCatching { currency = Currency.getInstance(s.currency) }
            minimumFractionDigits = s.currencyExponent
            maximumFractionDigits = s.currencyExponent
        }
        return format.format(BigDecimal.valueOf(minor, s.currencyExponent)).replace('￥', '¥').replace('-', '−')
    }
}
