package com.rudnam.wallet.feature.goals.navigation

import androidx.compose.material3.SnackbarHostState
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.rudnam.wallet.core.ui.Page
import com.rudnam.wallet.feature.goals.GoalDestination
import com.rudnam.wallet.feature.goals.GoalsDestination
import com.rudnam.wallet.feature.goals.GoalsNavigation
import kotlinx.serialization.Serializable

/** Goals, the fourth tab: the website's #/goals. [new]: opened to set one. */
@Serializable
data class GoalsRoute(val new: Boolean = false)

/** One goal, the website's #/goal?id=…, opened from Goals or from Home. */
@Serializable
data class GoalRoute(val id: Long)

fun NavGraphBuilder.goalsScreens(navigation: GoalsNavigation, snackbar: SnackbarHostState) {
    composable<GoalsRoute> { Page { GoalsDestination(it.toRoute<GoalsRoute>().new, navigation, snackbar) } }
    composable<GoalRoute> { Page { GoalDestination(it.toRoute<GoalRoute>().id, navigation, snackbar) } }
}
