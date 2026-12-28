package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.R
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme

/**
 * Every page's top bar: its title, a way back on pages below a tab (always called "Back",
 * since the same page can be opened from more than one place), and the page's actions.
 * It stays the page's own colour as the page scrolls under it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletTopBar(
    title: @Composable () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = title,
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) { LineIcon(WalletIcons.back, contentDescription = stringResource(R.string.designsystem_back)) }
            }
        },
        actions = actions,
        scrollBehavior = scrollBehavior,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = WalletTheme.colors.ground, scrolledContainerColor = WalletTheme.colors.ground),
    )
}

/** A top bar's icon button: a line icon on the bar itself, on a circle of the accent's tint while [active]. */
@Composable
fun TopBarIconButton(
    glyph: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    badgeDot: Boolean = false,
    tint: Color = WalletTheme.colors.text,
) {
    val colors = WalletTheme.colors
    val containerColor by animateColorAsState(if (active) colors.actionSoft else Color.Transparent, label = "topbar-bg")
    val contentColor by animateColorAsState(if (active) colors.action else tint, label = "topbar-fg")
    Box(modifier.padding(end = 2.dp)) {
        Surface(
            onClick = onClick,
            modifier = Modifier.size(42.dp),
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
        ) {
            Box(contentAlignment = Alignment.Center) {
                LineIcon(glyph, contentDescription = contentDescription, tint = contentColor, size = 22.dp)
            }
        }
        AnimatedVisibility(
            visible = badgeDot,
            enter = scaleIn() + fadeIn(),
            exit = scaleOut() + fadeOut(),
            modifier = Modifier.align(Alignment.TopEnd).offset(x = (-6).dp, y = 6.dp),
        ) {
            Box(Modifier.size(8.dp).background(colors.attention, CircleShape))
        }
    }
}
