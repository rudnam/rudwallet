package com.rudnam.wallet.navigation

import androidx.annotation.StringRes
import com.rudnam.wallet.R
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.feature.activity.navigation.ActivityRoute
import com.rudnam.wallet.feature.goals.navigation.GoalsRoute
import com.rudnam.wallet.feature.insights.navigation.InsightsRoute
import com.rudnam.wallet.feature.wallet.navigation.WalletRoute

/** The four tabs (docs/design). [chosenIcon]: its icon while it's the one shown; [page]: the website's page each one is. */
enum class TopLevelDestination(@StringRes val label: Int, val icon: String, val chosenIcon: String?, val page: String, val route: Any) {
    Wallet(R.string.tab_wallet, WalletIcons.home, WalletIcons.homeOn, "home", WalletRoute),
    Activity(R.string.tab_activity, WalletIcons.records, WalletIcons.recordsOn, "records", ActivityRoute()),
    Insights(R.string.tab_insights, WalletIcons.stats, WalletIcons.statsOn, "stats", InsightsRoute()),
    Goals(R.string.tab_goals, WalletIcons.goals, WalletIcons.goalsOn, "goals", GoalsRoute()),
    ;
}
