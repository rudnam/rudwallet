package com.rudnam.wallet.feature.check.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.ui.Page
import com.rudnam.wallet.feature.check.CheckDestination
import kotlinx.serialization.Serializable

/** Every payment waiting for a check, one card at a time: the website's #/review. */
@Serializable
data object CheckRoute

fun NavGraphBuilder.checkScreen(onEdit: (Transaction) -> Unit, onClose: () -> Unit) {
    composable<CheckRoute> { Page(rises = true) { CheckDestination(onEdit, onClose) } }
}
