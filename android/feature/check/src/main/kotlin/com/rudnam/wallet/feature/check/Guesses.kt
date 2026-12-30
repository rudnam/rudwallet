package com.rudnam.wallet.feature.check

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudnam.wallet.core.designsystem.component.Button
import com.rudnam.wallet.core.designsystem.component.gives
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Category
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.CategoryPickerSheet
import com.rudnam.wallet.core.ui.OneOrAllSheet

/**
 * Where a waiting payment goes: the best guess first, then the next ones, and every other
 * category. Against what the shop is known for, it asks whether that's for good, so a one-off
 * doesn't move every later payment there. [large]: on the stack's card, the best one has a line
 * of its own.
 */
@Composable
internal fun Guesses(item: Waiting, wallet: Wallet, more: Int, large: Boolean, onFile: (categoryId: Long, remember: Boolean?) -> Unit) {
    val r = item.record
    val name = nameOf(r)
    var picking by rememberSaveable(r.id) { mutableStateOf(false) }
    var asking by rememberSaveable(r.id) { mutableStateOf<Long?>(null) }
    val list = item.guesses(wallet).take(more + 1)
    val pick = { c: Category -> if (item.against(c)) asking = c.id else onFile(c.id, null) }
    val best = list.firstOrNull()
    val under = @Composable { c: Category -> stringResource(R.string.feature_check_file_under, name, c.name) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (large && best != null) {
            val spoken = under(best)
            Button({ pick(best) }, Modifier.fillMaxWidth().height(54.dp).semantics { contentDescription = spoken }, contentPadding = PaddingValues(horizontal = 14.dp)) {
                WalletIcons.glyph(best.icon)?.let {
                    LineIcon(it, contentDescription = null, size = 21.dp, stroke = 2f)
                    Spacer(Modifier.width(10.dp))
                }
                Text(best.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        GuessLine(fill = large, gap = if (large) 9.dp else 8.dp) {
            val height = if (large) 48.dp else 38.dp
            if (!large && best != null) Guess(best.name, { pick(best) }, height, spoken = under(best), main = true)
            for (c in list.drop(1)) Guess(c.name, { pick(c) }, height, spoken = under(c))
            Guess(
                stringResource(if (best != null) R.string.feature_check_other else R.string.feature_check_choose_category), { picking = true }, height,
                spoken = stringResource(R.string.feature_check_category_for, name),
            )
        }
    }
    if (picking) {
        CategoryPickerSheet(
            wallet = wallet,
            kind = CategoryKind.entries.firstOrNull { it.apiName == r.kind.apiName },
            selectedId = r.categoryId,
            onPick = pick,
            onDismiss = { picking = false },
            title = stringResource(R.string.feature_check_category_for, name),
        )
    }
    wallet.category(asking)?.let { c ->
        OneOrAllSheet(
            question = stringResource(R.string.feature_check_from_now_on, c.name),
            payee = r.payee,
            onAnswer = { all -> onFile(c.id, all) },
            onDismiss = { asking = null },
        )
    }
}

/** One of the buttons: [main] is the best guess, black. */
@Composable
internal fun Guess(text: String, onClick: () -> Unit, height: Dp, modifier: Modifier = Modifier, spoken: String? = null, main: Boolean = false) {
    val colors = WalletTheme.colors
    val press = remember { MutableInteractionSource() }
    Surface(
        onClick,
        interactionSource = press,
        modifier = modifier.gives(press).semantics { spoken?.let { contentDescription = it } },
        shape = CircleShape,
        color = if (main) colors.action else colors.sunken,
        contentColor = if (main) colors.onAction else colors.text,
    ) {
        Box(Modifier.height(height).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Buttons in one line. The last is always there, and the first gives way to it if it has to;
 * one between them that doesn't fit isn't offered. [fill]: they share what's left of the line.
 */
@Composable
private fun GuessLine(fill: Boolean, gap: Dp, content: @Composable () -> Unit) = Layout(content, Modifier.fillMaxWidth()) { measurables, constraints ->
    val space = gap.roundToPx()
    val wants = measurables.map { it.maxIntrinsicWidth(constraints.maxHeight) }
    var shown = measurables.indices.toList()
    fun width() = shown.sumOf { wants[it] } + space * (shown.size - 1)
    while (shown.size > 2 && width() > constraints.maxWidth) shown = shown - shown[shown.size - 2]
    if (shown.size == 2 && fill && width() > constraints.maxWidth) shown = listOf(shown.last())
    val left = constraints.maxWidth - width()
    val placeables = shown.mapIndexed { i, at ->
        val w = when {
            fill && left > 0 -> wants[at] + left / shown.size
            i == 0 && left < 0 -> (wants[at] + left).coerceAtLeast(0)
            else -> wants[at]
        }.coerceAtMost(constraints.maxWidth)
        measurables[at].measure(Constraints(minWidth = w, maxWidth = w))
    }
    layout(constraints.maxWidth, placeables.maxOf { it.height }) {
        var x = 0
        for (p in placeables) {
            p.placeRelative(x, 0)
            x += p.width + space
        }
    }
}
