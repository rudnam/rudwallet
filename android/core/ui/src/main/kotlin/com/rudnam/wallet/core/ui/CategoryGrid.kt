package com.rudnam.wallet.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudnam.wallet.core.designsystem.component.Give
import com.rudnam.wallet.core.designsystem.component.IconCircle
import com.rudnam.wallet.core.designsystem.component.gives
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.mixedWith
import com.rudnam.wallet.core.model.Category
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.Wallet

/** The categories to offer first: [first], if any, then the most used, then the main ones in their order. */
fun likelyCategories(wallet: Wallet, kind: CategoryKind, uses: Map<Long, Int>, n: Int, first: List<Long?> = emptyList(), without: Long? = null): List<Category> {
    val all = wallet.categoriesInOrder().filter { it.kind == kind && it.id != without }
    val used = all.filter { it.id in uses }.sortedByDescending { uses.getValue(it.id) }
    val lead = first.mapNotNull { id -> all.firstOrNull { it.id == id } }
    return (lead + used + all.filter { !wallet.isSubcategory(it) }).distinctBy { it.id }.take(n)
}

/** Categories to tap, four across: the likeliest seven, and All, which opens every other (and no category, null). */
@Composable
fun CategoryGrid(
    wallet: Wallet,
    kind: CategoryKind,
    uses: Map<Long, Int>,
    onPick: (Category?) -> Unit,
    modifier: Modifier = Modifier,
    /** The ones to put in front, likeliest first. */
    first: List<Long?> = emptyList(),
    /** Left out: the one it's under now. */
    without: Long? = null,
    enabled: Boolean = true,
) {
    val haptics = rememberHaptics()
    val colors = WalletTheme.colors
    var all by rememberSaveable { mutableStateOf(false) }
    val list = remember(wallet, kind, uses, first, without) { likelyCategories(wallet, kind, uses, 7, first, without) }
    val pick = { c: Category? ->
        haptics.select()
        onPick(c)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        for (row in (list + null).chunked(4)) {
            Row(Modifier.fillMaxWidth()) {
                for (c in row) {
                    if (c != null) {
                        Choice(c.name, enabled, { pick(c) }, Modifier.weight(1f)) { CategoryIcon(c, Modifier.size(52.dp)) }
                    } else {
                        Choice(stringResource(R.string.core_ui_all), enabled, { all = true }, Modifier.weight(1f)) {
                            IconCircle(WalletIcons.more, Color(0xFF8B8781).mixedWith(Color.Black, colors.categoryMix), Modifier.size(52.dp))
                        }
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    if (all) {
        CategoryPickerSheet(
            wallet, kind, selectedId = without,
            onPick = { pick(it) },
            onDismiss = { all = false },
            extras = listOf(CategoryPickerExtra(stringResource(R.string.core_ui_no_category), selected = false) { pick(null) }),
        )
    }
}

@Composable
private fun Choice(name: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier, icon: @Composable () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Column(
        modifier.gives(press, Give.Small).clip(RoundedCornerShape(12.dp)).clickable(press, ripple(), enabled = enabled, role = Role.Button, onClick = onClick).padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        icon()
        Text(
            name,
            Modifier.padding(horizontal = 2.dp),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 13.sp, lineHeight = 16.sp, lineBreak = LineBreak.Heading),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
