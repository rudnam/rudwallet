package com.rudnam.wallet.feature.wallet

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudnam.wallet.core.designsystem.component.MiniBars
import com.rudnam.wallet.core.designsystem.component.Ring
import com.rudnam.wallet.core.designsystem.component.RollingAmount
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.bigFigures
import com.rudnam.wallet.core.model.Goal
import com.rudnam.wallet.core.model.Plan
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.goalTileKey
import com.rudnam.wallet.core.ui.sharedPicture
import com.rudnam.wallet.core.ui.whenReady
import kotlin.math.abs

/** Half of the page's width, about one thing, and the way to its page. */
@Composable
private fun Tile(name: String, color: Color, onClick: () -> Unit, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.985f else 1f, label = "tile")
    val colors = WalletTheme.colors
    Surface(
        onClick,
        modifier.graphicsLayer { scaleX = scale; scaleY = scale },
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        contentColor = colors.text,
        interactionSource = press,
    ) {
        Column(Modifier.heightIn(min = 164.dp).padding(horizontal = 16.dp, vertical = 14.dp).semantics(mergeDescendants = true) {}) {
            Text(name, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.5.sp), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            content()
        }
    }
}

/** This month: what the budget for everything still leaves, or else what's spent, beside the five before it. */
@Composable
internal fun MonthTile(month: MonthSoFar, format: MoneyFormat, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = WalletTheme.colors
    val type = MaterialTheme.typography
    val left = month.left
    Tile(format.date(month.month.atDay(1), "MMMM"), colors.spend, onClick, modifier) {
        RollingAmount(if (left != null) abs(left) else month.spent, format::money, type.headlineSmall.bigFigures(), Modifier.padding(top = 5.dp), name = "month")
        val over = left != null && left < 0
        Text(
            stringResource(if (left == null) R.string.feature_wallet_spent else if (over) R.string.feature_wallet_over_budget else R.string.feature_wallet_left_to_spend),
            style = type.bodySmall,
            color = if (over) colors.danger else colors.muted,
        )
        Spacer(Modifier.weight(1f))
        MiniBars("home", month.lastMonths, Modifier.padding(top = 10.dp))
    }
}

/** The next goal: what's saved, when it'll all be there, and how far along that is. */
@Composable
internal fun GoalTile(plan: Plan?, format: MoneyFormat, onOpen: (Goal?) -> Unit, modifier: Modifier = Modifier) {
    val colors = WalletTheme.colors
    val type = MaterialTheme.typography
    val goal = plan?.goals?.firstOrNull { !it.done }
    Tile(goal?.name ?: stringResource(R.string.feature_wallet_goals), colors.goal, { onOpen(goal) }, modifier) {
        if (goal != null) {
            RollingAmount(goal.saved, format::money, type.headlineSmall.bigFigures(), Modifier.padding(top = 5.dp), name = "goal-${goal.id}")
            Text(stringResource(R.string.feature_wallet_of, format.money(goal.amount)), style = type.bodySmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else if (plan != null) {
            Text(stringResource(R.string.feature_wallet_set_a_goal), Modifier.padding(top = 6.dp), style = type.titleSmall)
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            val ready = goal?.ready
            Text(
                when {
                    goal == null -> ""
                    goal.reached -> stringResource(R.string.feature_wallet_ready)
                    ready != null -> whenReady(ready, plan.settings, format)
                    else -> ""
                },
                Modifier.weight(1f),
                style = type.labelMedium,
            )
            Box(if (goal != null) Modifier.sharedPicture(goalTileKey(goal.id)) else Modifier) {
                Ring(if (goal != null) "tile-${goal.id}" else "none", goal?.share ?: 0f, 44.dp, 7.dp)
            }
        }
    }
}
