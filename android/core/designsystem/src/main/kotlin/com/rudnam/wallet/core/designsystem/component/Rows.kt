package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key as composeKey
import androidx.compose.runtime.remember
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.rudnam.wallet.core.designsystem.theme.WalletMotion

/**
 * The rows of a group (in a [WalletPanel]), a hairline between them starting at [divider]. One
 * that's added opens its place and fades in; one that's gone fades and the rest close up. Those
 * there from the start are simply there.
 */
@Composable
fun <T> Rows(items: List<T>, key: (T) -> Any, divider: Dp = PageMargin, row: @Composable (T) -> Unit) {
    val now = items.associateBy(key)
    val rows = remember { items.map { ShownRow<T>(key(it), it, there = true) }.toMutableStateList() }
    // The rows as they are now, each one that left still in its old place until it's gone.
    LaunchedEffect(items) {
        val before = rows.toList()
        val next = items.map { item -> before.firstOrNull { it.key == key(item) } ?: ShownRow(key(item), item, there = false) }.toMutableList()
        before.forEachIndexed { i, r -> if (r.key !in now) next.add(i.coerceAtMost(next.size), r) }
        next.forEach { it.shown.targetState = it.key in now }
        if (next != before) {
            rows.clear()
            rows.addAll(next)
        }
    }
    Column(Modifier.fillMaxWidth()) {
        rows.forEachIndexed { i, r ->
            composeKey(r.key) {
                // One that's going stays as it last was.
                val item = now[r.key] ?: r.item
                SideEffect { r.item = item }
                AnimatedVisibility(
                    r.shown,
                    enter = expandVertically(WalletMotion.step()) + fadeIn(WalletMotion.fadeIn()),
                    exit = shrinkVertically(WalletMotion.step()) + fadeOut(WalletMotion.quick()),
                ) {
                    Column {
                        if (i > 0) RowDivider(start = divider)
                        row(item)
                    }
                }
                if (r.shown.isIdle && !r.shown.currentState && !r.shown.targetState && r.key !in now) LaunchedEffect(r) { rows.remove(r) }
            }
        }
    }
}

private class ShownRow<T>(val key: Any, var item: T, there: Boolean) {
    val shown = MutableTransitionState(there)
}
