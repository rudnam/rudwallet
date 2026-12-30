package com.rudnam.wallet.feature.moments.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.rudnam.wallet.core.ui.Page
import com.rudnam.wallet.feature.moments.MonthEndDestination
import com.rudnam.wallet.feature.moments.PaydayDestination
import kotlinx.serialization.Serializable

/** The pay, shared out between the goals. */
@Serializable
data object PaydayRoute

/** The month that just ended, looked back on. */
@Serializable
data object MonthEndRoute

fun NavGraphBuilder.momentsScreens(onBills: () -> Unit, onGoals: () -> Unit, onClose: () -> Unit) {
    composable<PaydayRoute> { Page(rises = true) { PaydayDestination(onBills, onClose) } }
    composable<MonthEndRoute> { Page(rises = true) { MonthEndDestination(onGoals, onClose) } }
}
