package com.rudnam.wallet.feature.activity.navigation

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.rudnam.wallet.core.model.RecordFilter
import com.rudnam.wallet.core.ui.Page
import com.rudnam.wallet.feature.activity.ActivityDestination
import com.rudnam.wallet.feature.activity.ActivityNavigation
import com.rudnam.wallet.feature.activity.DuplicatesDestination
import kotlinx.serialization.Serializable

/**
 * Activity, the second tab: the website's #/records. [month] is "2026-11"; [category] -1 is "no category".
 */
@Serializable
data class ActivityRoute(
    val month: String? = null,
    val account: Long? = null,
    val category: Long? = null,
    val query: String? = null,
    val tag: String? = null,
    /** Opened to search: the field is there, ready to type in. */
    val search: Boolean = false,
) {
    val filter: RecordFilter get() = RecordFilter(account, category, query.orEmpty(), tag.orEmpty())

    companion object {
        /** The route for a website path: "records?account=3&category=none", "review". */
        fun fromPath(path: String): ActivityRoute {
            val params = path.substringAfter('?', "").split('&').filter { '=' in it }
                .associate { java.net.URLDecoder.decode(it.substringBefore('='), "UTF-8") to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }
            return ActivityRoute(
                month = params["month"],
                account = params["account"]?.toLongOrNull(),
                category = params["category"]?.let { if (it == "none") RecordFilter.NO_CATEGORY else it.toLongOrNull() },
                query = params["q"],
                tag = params["tag"],
                search = params["search"] == "1",
            )
        }
    }
}

/** The possible duplicates the server set aside, to bring back any that weren't (the website's #/duplicates). */
@Serializable
data object DuplicatesRoute

/** [toCheck]: what's waiting for a check, above the records (feature:check's, which the app puts there). */
fun NavGraphBuilder.activityScreen(navigation: ActivityNavigation, snackbar: SnackbarHostState, toCheck: @Composable () -> (LazyListScope.(first: Boolean, below: Dp) -> Unit)) {
    composable<ActivityRoute> { Page { ActivityDestination(navigation, snackbar, toCheck(), openSearch = it.toRoute<ActivityRoute>().search) } }
    composable<DuplicatesRoute> { Page { DuplicatesDestination(navigation::back, snackbar) } }
}
