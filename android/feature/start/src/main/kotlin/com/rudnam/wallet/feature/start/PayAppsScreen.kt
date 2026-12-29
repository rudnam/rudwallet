package com.rudnam.wallet.feature.start

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.component.Cta
import com.rudnam.wallet.core.designsystem.component.FlowHeading
import com.rudnam.wallet.core.designsystem.component.FlowLayout
import com.rudnam.wallet.core.designsystem.component.IconRowInset
import com.rudnam.wallet.core.designsystem.component.QuietCta
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.PhoneApp
import com.rudnam.wallet.core.ui.AddAppSheet
import com.rudnam.wallet.core.ui.AppRow
import com.rudnam.wallet.core.ui.openNotificationAccess
import com.rudnam.wallet.core.ui.rememberAlertPermission
import com.rudnam.wallet.core.ui.rememberNotificationAccess

@Composable
internal fun PayAppsDestination(viewModel: PayAppsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val access = rememberNotificationAccess()
    // It asks which category a payment goes in with a notification of its own: allowed at the same time.
    val alerts = rememberAlertPermission(onAnswer = viewModel::done)
    LaunchedEffect(access) {
        if (access == true) alerts?.invoke() ?: viewModel.done()
    }
    PayAppsScreen(
        state,
        icon = { pkg -> viewModel.icon(pkg)?.toBitmap(96, 96)?.asImageBitmap() },
        onSwitch = viewModel::setOn,
        onTurnOn = { openNotificationAccess(context) },
        onSkip = viewModel::done,
    )
}

@Composable
internal fun PayAppsScreen(state: PayAppsUiState?, icon: (String) -> ImageBitmap?, onSwitch: (PhoneApp, Boolean) -> Unit, onTurnOn: () -> Unit, onSkip: () -> Unit) {
    val colors = WalletTheme.colors
    var adding by rememberSaveable { mutableStateOf(false) }
    FlowLayout(
        foot = {
            Cta(stringResource(R.string.feature_start_turn_on), onTurnOn, enabled = state?.apps?.any { it.second } == true)
            QuietCta(stringResource(R.string.feature_start_by_hand), onSkip)
        },
    ) {
        FlowHeading(stringResource(R.string.feature_start_apps))
        if (state == null) return@FlowLayout
        WalletPanel(Modifier.fillMaxWidth()) {
            state.apps.forEach { (app, on) ->
                AppRow(app, icon, on, onSwitch, Modifier.toggleable(on, role = Role.Switch) { onSwitch(app, it) }, ownSwitch = false)
                RowDivider(start = IconRowInset)
            }
            WalletListItem(
                headline = { Text(stringResource(R.string.feature_start_another_app)) },
                Modifier.clickable(role = Role.Button) { adding = true },
                leading = { Box(Modifier.size(40.dp).background(colors.sunken, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { LineIcon(WalletIcons.plus, contentDescription = null, size = 20.dp) } },
            )
        }
        // What's read, said before it's allowed (Google Play asks for it).
        WalletPanel(Modifier.fillMaxWidth()) {
            WalletListItem(
                headline = { Text(stringResource(R.string.feature_start_reads), style = MaterialTheme.typography.titleSmall) },
                supporting = { Text(stringResource(R.string.feature_start_reads_only), style = MaterialTheme.typography.bodySmall, color = colors.muted) },
            )
        }
    }
    if (adding) {
        AddAppSheet(state?.others, icon, onPick = {
            onSwitch(it, true)
            adding = false
        }, onDismiss = { adding = false })
    }
}
