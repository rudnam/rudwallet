package com.rudnam.wallet.feature.record.navigation

import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.dialog
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionStatus
import com.rudnam.wallet.core.ui.Page
import com.rudnam.wallet.feature.record.AddDestination
import com.rudnam.wallet.feature.record.PaymentDestination
import com.rudnam.wallet.feature.record.RecordSheetDestination
import kotlinx.serialization.Serializable

/** Adding a record: the website's #/add. */
@Serializable
data object AddRoute

/** A record, opened: what it was, and what else happened at its shop. */
@Serializable
data class PaymentRoute(val id: Long)

/** The form of the record with [id], to change it, or to check it before it counts. */
@Serializable
data class RecordRoute(val id: Long)

/** Where a tap on a record leads: its page, or for one still to check or not sent yet, its form. */
fun Transaction.route(): Any = if (status == TransactionStatus.Review || pending != null) RecordRoute(id) else PaymentRoute(id)

fun NavGraphBuilder.recordScreens(onEdit: (Long) -> Unit, onClose: () -> Unit) {
    composable<AddRoute> { Page(rises = true) { AddDestination(onClose) } }
    composable<PaymentRoute> { Page { PaymentDestination(onEdit, onClose) } }
    recordSheet(onClose)
}

/**
 * A dialog destination, so the page under it stays on screen, the back
 * gesture closes it, and its ViewModel goes with it. The sheet draws its own
 * scrim and window (Material 3's modal bottom sheet).
 */
private fun NavGraphBuilder.recordSheet(onDone: () -> Unit) {
    dialog<RecordRoute>(dialogProperties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        RecordSheetDestination(onDone)
    }
}
