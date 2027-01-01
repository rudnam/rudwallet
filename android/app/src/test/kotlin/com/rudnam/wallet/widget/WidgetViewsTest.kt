package com.rudnam.wallet.widget

import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.rudnam.wallet.R
import com.rudnam.wallet.core.data.widget.WidgetData
import com.rudnam.wallet.core.model.WidgetAccount
import com.rudnam.wallet.core.model.WidgetBudget
import com.rudnam.wallet.core.model.WidgetGoal
import com.rudnam.wallet.core.model.WidgetSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The widgets as drawn from a summary (their RemoteViews applied to real views). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en")
class WidgetViewsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val summary = WidgetSummary(
        currency = "JPY", currencyExponent = 0, spent = 19_570, balance = 1_011_600,
        budget = WidgetBudget("Everything", 60_000, 19_570),
        budgets = listOf(WidgetBudget("Everything", 60_000, 19_570), WidgetBudget("Eating out", 8_000, 9_100)),
        reviewCount = 2,
        accounts = listOf(WidgetAccount("MUFG", "bank", 1_000_000, "#3b6ea8"), WidgetAccount("Cash", "cash", 11_600, "#4f8a4c")),
        goals = listOf(WidgetGoal("Emergency", 500_000, 320_000), WidgetGoal("Travel", 100_000, 100_000)),
    )

    private fun View.text(id: Int) = findViewById<TextView>(id).text.toString()

    @Test
    fun `this month shows what's spent, and payments to check`() {
        val view = WidgetViews.month(context, WidgetData.Summary(summary)).apply(context, FrameLayout(context))
        assertEquals("¥19,570", view.text(R.id.spent))
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.review).visibility)
        assertTrue(view.text(R.id.review).contains("2"))
    }

    @Test
    fun `one row tall, it shows the figure, payments to check and the meter, no line or add button`() {
        val view = WidgetViews.month(context, WidgetData.Summary(summary), full = false, pace = 0.5f).apply(context, FrameLayout(context))
        assertEquals("¥19,570", view.text(R.id.spent))
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.content).visibility)
        assertNull(view.findViewById<View>(R.id.detail))
        assertNull(view.findViewById<View>(R.id.add))
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.meter).visibility)
        assertEquals(View.GONE, view.findViewById<View>(R.id.meter_ahead).visibility)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.meter_pace).visibility)
        assertEquals(context.getColor(R.color.widget_text), view.findViewById<TextView>(R.id.spent).currentTextColor)
        assertTrue(view.text(R.id.review).contains("2"))
    }

    @Test
    fun `ahead of pace shows the orange meter and pace notch`() {
        val ahead = summary.copy(spent = 45_000, budget = WidgetBudget("Everything", 60_000, 45_000))
        val view = WidgetViews.month(context, WidgetData.Summary(ahead), full = false, pace = 0.5f).apply(context, FrameLayout(context))
        assertEquals(View.GONE, view.findViewById<View>(R.id.meter).visibility)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.meter_ahead).visibility)
        assertEquals(View.GONE, view.findViewById<View>(R.id.meter_over).visibility)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.meter_pace).visibility)
    }

    @Test
    fun `one row tall, the label shows only when there's room for it`() {
        val short = WidgetViews.month(context, WidgetData.Summary(summary), full = false).apply(context, FrameLayout(context))
        assertEquals(View.GONE, short.findViewById<View>(R.id.eyebrow).visibility)
        val tall = WidgetViews.month(context, WidgetData.Summary(summary), full = false, labelled = true).apply(context, FrameLayout(context))
        assertEquals(View.VISIBLE, tall.findViewById<View>(R.id.eyebrow).visibility)
    }

    @Test
    fun `one row tall and over budget, the figure turns red`() {
        val over = summary.copy(spent = 61_000, budget = WidgetBudget("Everything", 60_000, 61_000))
        val view = WidgetViews.month(context, WidgetData.Summary(over), full = false).apply(context, FrameLayout(context))
        assertEquals(context.getColor(R.color.widget_danger), view.findViewById<TextView>(R.id.spent).currentTextColor)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.meter_over).visibility)
    }

    @Test
    fun `signed out, one line says so`() {
        val view = WidgetViews.month(context, WidgetData.SignedOut).apply(context, FrameLayout(context))
        assertEquals(View.GONE, view.findViewById<View>(R.id.content).visibility)
        assertEquals(context.getString(R.string.widget_sign_in), view.text(R.id.message))
    }

    @Test
    fun `budgets show as many as fit, an overspent one says by how much`() {
        val options = Bundle().apply { putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 200) }
        val view = WidgetViews.budgets(context, WidgetData.Summary(summary), options, pace = 0.5f).apply(context, FrameLayout(context))
        val rows = view.findViewById<LinearLayout>(R.id.rows)
        assertEquals(2, rows.childCount)
        assertEquals(View.VISIBLE, rows.getChildAt(0).findViewById<View>(R.id.meter).visibility)
        assertEquals(View.VISIBLE, rows.getChildAt(0).findViewById<View>(R.id.meter_pace).visibility)
        assertEquals(View.VISIBLE, rows.getChildAt(1).findViewById<View>(R.id.meter_over).visibility)
        assertEquals(context.getString(R.string.widget_over, "¥1,100"), rows.getChildAt(1).text(R.id.left))
    }

    @Test
    fun `net worth shows total balance and accounts`() {
        val options = Bundle().apply { putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 200) }
        val view = WidgetViews.netWorth(context, WidgetData.Summary(summary), options).apply(context, FrameLayout(context))
        assertEquals("¥1,011,600", view.text(R.id.balance))
        val rows = view.findViewById<LinearLayout>(R.id.rows)
        assertEquals(2, rows.childCount)
        assertEquals("MUFG", rows.getChildAt(0).text(R.id.name))
    }

    @Test
    fun `goals show progress percentage and ready state`() {
        val options = Bundle().apply { putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 200) }
        val view = WidgetViews.goals(context, WidgetData.Summary(summary), options).apply(context, FrameLayout(context))
        val rows = view.findViewById<LinearLayout>(R.id.rows)
        assertEquals(2, rows.childCount)
        assertEquals("64%", rows.getChildAt(0).text(R.id.progress_text))
        assertEquals(context.getString(R.string.widget_goal_ready), rows.getChildAt(1).text(R.id.progress_text))
    }

    @Test
    fun `widget headers follow the app language even when the launcher uses another locale`() {
        val jaConfig = android.content.res.Configuration(context.resources.configuration).apply {
            setLocale(java.util.Locale.JAPANESE)
        }
        val jaContext = context.createConfigurationContext(jaConfig)

        // Apply each Japanese-built RemoteViews into the English `context` (simulating an English launcher).
        val monthFull = WidgetViews.month(jaContext, WidgetData.Summary(summary), full = true).apply(context, FrameLayout(context))
        assertEquals("今月の支出", monthFull.text(R.id.eyebrow))
        assertEquals("新しい記録", monthFull.findViewById<View>(R.id.add).contentDescription)

        val monthRow = WidgetViews.month(jaContext, WidgetData.Summary(summary), full = false, labelled = true).apply(context, FrameLayout(context))
        assertEquals("今月の支出", monthRow.text(R.id.eyebrow))

        val monthSignedOut = WidgetViews.month(jaContext, WidgetData.SignedOut, full = true).apply(context, FrameLayout(context))
        assertEquals("今月の支出", monthSignedOut.text(R.id.eyebrow))

        val netWorth = WidgetViews.netWorth(jaContext, WidgetData.Summary(summary)).apply(context, FrameLayout(context))
        assertEquals("純資産", netWorth.text(R.id.eyebrow))

        val goals = WidgetViews.goals(jaContext, WidgetData.Summary(summary)).apply(context, FrameLayout(context))
        assertEquals("目標", goals.text(R.id.eyebrow))

        val newRecord = WidgetViews.newRecord(jaContext).apply(context, FrameLayout(context))
        assertEquals("新しい記録", newRecord.contentDescription)
    }
}
