package com.rudnam.wallet.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme

/** Each glyph a category or a goal can wear, and its name for TalkBack. */
private val glyphNames = mapOf(
    "food" to R.string.core_ui_glyph_food, "grocery" to R.string.core_ui_glyph_grocery,
    "store" to R.string.core_ui_glyph_store,
    "shopping" to R.string.core_ui_glyph_shopping, "transit" to R.string.core_ui_glyph_transit,
    "home" to R.string.core_ui_glyph_home, "bills" to R.string.core_ui_glyph_bills,
    "health" to R.string.core_ui_glyph_health, "fun" to R.string.core_ui_glyph_fun,
    "travel" to R.string.core_ui_glyph_travel, "other" to R.string.core_ui_glyph_other,
    "salary" to R.string.core_ui_glyph_salary, "money" to R.string.core_ui_glyph_money,
    "coffee" to R.string.core_ui_glyph_coffee, "gift" to R.string.core_ui_glyph_gift,
    "school" to R.string.core_ui_glyph_school, "phone" to R.string.core_ui_glyph_phone,
    "car" to R.string.core_ui_glyph_car, "sport" to R.string.core_ui_glyph_sport,
    "beauty" to R.string.core_ui_glyph_beauty, "card" to R.string.core_ui_glyph_card,
    "bank" to R.string.core_ui_glyph_bank, "savings" to R.string.core_ui_glyph_savings,
    "kids" to R.string.core_ui_glyph_kids, "pet" to R.string.core_ui_glyph_pet,
    "clothes" to R.string.core_ui_glyph_clothes,
    "clean" to R.string.core_ui_glyph_clean,
    "repeat" to R.string.core_ui_glyph_repeat,
    "shield" to R.string.core_ui_glyph_shield,
    "tag" to R.string.core_ui_glyph_tag,
    "laptop" to R.string.core_ui_glyph_laptop,
    "delivery" to R.string.core_ui_glyph_delivery,
    "dining" to R.string.core_ui_glyph_dining,
    "sofa" to R.string.core_ui_glyph_sofa,
    "key" to R.string.core_ui_glyph_key,
    "building" to R.string.core_ui_glyph_building,
    "wrench" to R.string.core_ui_glyph_wrench,
    "bolt" to R.string.core_ui_glyph_bolt,
    "water" to R.string.core_ui_glyph_water,
    "route" to R.string.core_ui_glyph_route,
    "taxi" to R.string.core_ui_glyph_taxi,
    "medical" to R.string.core_ui_glyph_medical,
    "pill" to R.string.core_ui_glyph_pill,
    "palette" to R.string.core_ui_glyph_palette,
    "ticket" to R.string.core_ui_glyph_ticket,
    "play" to R.string.core_ui_glyph_play,
    "luggage" to R.string.core_ui_glyph_luggage,
    "bed" to R.string.core_ui_glyph_bed,
    "camera" to R.string.core_ui_glyph_camera,
    "family" to R.string.core_ui_glyph_family,
    "care" to R.string.core_ui_glyph_care,
    "cap" to R.string.core_ui_glyph_cap,
    "pencil" to R.string.core_ui_glyph_pencil,
    "exam" to R.string.core_ui_glyph_exam,
    "envelope" to R.string.core_ui_glyph_envelope,
    "donate" to R.string.core_ui_glyph_donate,
    "percent" to R.string.core_ui_glyph_percent,
    "umbrella" to R.string.core_ui_glyph_umbrella,
    "growth" to R.string.core_ui_glyph_growth,
    "globe" to R.string.core_ui_glyph_globe,
    "swap" to R.string.core_ui_glyph_swap,
    "lend" to R.string.core_ui_glyph_lend,
    "borrow" to R.string.core_ui_glyph_borrow,
    "return" to R.string.core_ui_glyph_return,
    "split" to R.string.core_ui_glyph_split,
    "medal" to R.string.core_ui_glyph_medal,
    "receipt" to R.string.core_ui_glyph_receipt,
    "pie" to R.string.core_ui_glyph_pie,
)

/** One of the icons to pick from: a glyph by its key. */
@Composable
fun GlyphChoice(key: String, selected: Boolean, onClick: () -> Unit) =
    IconChoice(selected, glyphNames[key]?.let { stringResource(it) } ?: key, onClick) {
        LineIcon(WalletIcons.glyphs.getValue(key), contentDescription = null, size = 22.dp)
    }

/** One of the choices for an icon, whatever it shows. */
@Composable
fun IconChoice(selected: Boolean, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val colors = WalletTheme.colors
    val shape = MaterialTheme.shapes.small
    Box(
        Modifier.size(44.dp)
            .clip(shape)
            .background(if (selected) colors.sunken else Color.Transparent)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.text else colors.border, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}
