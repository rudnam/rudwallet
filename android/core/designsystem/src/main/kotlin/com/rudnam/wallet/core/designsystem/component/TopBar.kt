package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudnam.wallet.core.designsystem.R
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme

/**
 * Every page's top bar. A tab's has its name, large; a page opened from another has a way back
 * (always called "Back", since the same page can be opened from more than one place), its name
 * in the middle, and its actions. It stays the page's own colour as the page scrolls under it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletTopBar(
    title: @Composable () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val ground = WalletTheme.colors.ground
    val barColors = TopAppBarDefaults.topAppBarColors(containerColor = ground, scrolledContainerColor = ground)
    val type = MaterialTheme.typography
    if (onBack == null) {
        TopAppBar(
            title = { ProvideTextStyle(type.headlineLarge, title) },
            actions = { actions(); Spacer(Modifier.width(TopBarEnd)) },
            scrollBehavior = scrollBehavior,
            colors = barColors,
        )
    } else {
        CenterAlignedTopAppBar(
            title = { ProvideTextStyle(type.titleMedium.copy(fontSize = 18.sp), title) },
            navigationIcon = { TopBarIconButton(WalletIcons.back, stringResource(R.string.designsystem_back), onBack, Modifier.padding(start = TopBarEnd)) },
            actions = { actions(); Spacer(Modifier.width(TopBarEnd)) },
            scrollBehavior = scrollBehavior,
            colors = barColors,
        )
    }
}

/** What Material's top bar leaves to where a button's icon, not its edge, ends at the page's margin. */
private val TopBarEnd = 4.dp

/** A button at the top of a page: its icon alone, on black while [active]. */
@Composable
fun TopBarIconButton(
    glyph: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    badgeDot: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = WalletTheme.colors
    val containerColor by animateColorAsState(if (active) colors.action else Color.Transparent, label = "topbar-bg")
    val contentColor by animateColorAsState(if (active) colors.onAction else colors.text, label = "topbar-fg")
    val press = remember { MutableInteractionSource() }
    Box(modifier) {
        Surface(
            onClick = onClick,
            interactionSource = press,
            // Its touch area is 48 whatever it's drawn at.
            modifier = Modifier.gives(press, Give.Small).size(40.dp).alpha(if (enabled) 1f else 0.4f),
            enabled = enabled,
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
        ) {
            Box(contentAlignment = Alignment.Center) {
                LineIcon(glyph, contentDescription = contentDescription, tint = contentColor, size = 24.dp)
            }
        }
        AnimatedVisibility(
            visible = badgeDot && !active,
            enter = scaleIn() + fadeIn(),
            exit = scaleOut() + fadeOut(),
            modifier = Modifier.align(Alignment.TopEnd).offset(x = (-9).dp, y = 9.dp),
        ) {
            Box(Modifier.size(12.dp).offset(2.dp, (-2).dp).background(colors.ground, CircleShape).padding(2.dp).background(colors.action, CircleShape))
        }
    }
}
