package com.rudnam.wallet.feature.insights.navigation

import androidx.compose.material3.SnackbarHostState
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.rudnam.wallet.core.ui.Page
import com.rudnam.wallet.feature.insights.InsightsDestination
import com.rudnam.wallet.feature.insights.InsightsNavigation
import com.rudnam.wallet.feature.insights.RecurringDestination
import com.rudnam.wallet.feature.insights.Repeating
import kotlinx.serialization.Serializable

/**
 * Insights, the third tab: the website's #/stats. [span] is week, month,
 * year or custom; [start] the period's first day (2026-11-01) and, for a
 * range, [end] its last. Without them, this month.
 */
@Serializable
data class InsightsRoute(
    val span: String? = null,
    val start: String? = null,
    val end: String? = null,
    val account: Long? = null,
    /** Opened to change the budgets: the page starts at them. */
    val budgets: Boolean = false,
) {
    companion object {
        /** The route for a website path: "stats?span=week&start=2026-11-02&account=3". */
        fun fromPath(path: String): InsightsRoute {
            val params = path.substringAfter('?', "").split('&').filter { '=' in it }
                .associate { java.net.URLDecoder.decode(it.substringBefore('='), "UTF-8") to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }
            return InsightsRoute(params["span"], params["start"], params["end"], params["account"]?.toLongOrNull())
        }
    }
}

/** Everything due, by date: the website's #/upcoming, opened from Home and Insights. */
@Serializable
data object UpcomingRoute

/** Recurring payments of one [kind] (a [Repeating]'s key), the website's #/recurring?kind=bill, opened from Insights. */
@Serializable
data class RecurringRoute(val kind: String = Repeating.Subscriptions.key)

fun NavGraphBuilder.insightsScreen(navigation: InsightsNavigation, snackbar: SnackbarHostState) {
    composable<InsightsRoute> { Page { InsightsDestination(navigation, snackbar) } }
    composable<UpcomingRoute> { Page { RecurringDestination(null, navigation, snackbar) } }
    composable<RecurringRoute> { Page { RecurringDestination(Repeating.fromKey(it.toRoute<RecurringRoute>().kind), navigation, snackbar) } }
}
