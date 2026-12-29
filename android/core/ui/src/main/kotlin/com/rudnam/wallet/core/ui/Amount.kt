package com.rudnam.wallet.core.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.Cta
import com.rudnam.wallet.core.designsystem.component.Give
import com.rudnam.wallet.core.designsystem.component.WalletSheet
import com.rudnam.wallet.core.designsystem.component.gives
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.bigFigures
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.WalletSettings
import com.rudnam.wallet.core.model.amountInput
import com.rudnam.wallet.core.model.grouped
import kotlinx.coroutines.launch

// Typing an amount: the figure large in the middle, and the app's own number pad under it, so
// the keyboard never covers what it's about (the website's Amount.tsx).

/** A key on the number pad. */
sealed interface PadKey {
    /** A digit, or "000" (round thousands, for currencies without decimals). */
    data class Digits(val digits: String) : PadKey

    data object Point : PadKey

    data object Back : PadKey
}

/** The amount after a key on the pad (web: press() in Amount.tsx). */
fun pressKey(amount: String, key: PadKey, exponent: Int): String {
    val plain = amount.replace(",", "")
    return when (key) {
        PadKey.Back -> grouped(plain.dropLast(1))
        PadKey.Point -> if (exponent == 0 || '.' in plain) amount else grouped(plain.ifEmpty { "0" } + ".")
        is PadKey.Digits -> {
            val fraction = plain.substringAfter('.', missingDelimiterValue = "")
            when {
                '.' in plain && fraction.length + key.digits.length > exponent -> amount
                plain.replace(".", "").length + key.digits.length > 12 -> amount
                // No leading zeros: 0 and 000 on nothing are a 0.
                plain == "0" || plain.isEmpty() -> if (key.digits.all { it == '0' }) "0" else key.digits
                else -> grouped(plain + key.digits)
            }
        }
    }
}

/** An amount as the pad shows it: 1250 is "1,250" (yen) or "12.50" (dollars); nothing for zero. */
fun typedAmount(minor: Long, exponent: Int): String = if (minor > 0) grouped(amountInput(minor, exponent)) else ""

/** What's typed in minor units, or null if nothing is (or it isn't an amount). */
fun typedMinor(typed: String, exponent: Int): Long? {
    val value = typed.replace(",", "").toBigDecimalOrNull() ?: return null
    return if (value.scale() > exponent) null else value.movePointRight(exponent).toLong()
}

/** The amount being typed, its currency beside it; a grey 0 before there's one. It keeps to one line, however long. */
@Composable
fun BigAmount(typed: String, format: MoneyFormat, label: String, modifier: Modifier = Modifier, size: Float = 64f) {
    val colors = WalletTheme.colors
    val text = typed.ifEmpty { "0" }
    val ink by animateColorAsState(if (typed.isEmpty()) colors.muted.copy(alpha = 0.5f) else colors.text, tween(120), label = "amount-ink")
    val fits = size * (9f / (text.length + format.symbol.length).coerceAtLeast(9))
    val style = MaterialTheme.typography.displayLarge.copy(fontSize = fits.sp, lineHeight = (size * 1.1f).sp, letterSpacing = (-0.03).em).bigFigures()
    val measurer = rememberTextMeasurer()
    val width = remember(text, style) { measurer.measure(format.symbol + text, style, softWrap = false, maxLines = 1).size.width }
    val slide = rememberSlide(text, width)
    Text(
        format.symbol + text,
        modifier.fillMaxWidth().graphicsLayer { translationX = slide() }.clearAndSetSemantics {
            contentDescription = "$label ${format.symbol}$text"
            liveRegion = LiveRegionMode.Polite
        },
        style = style,
        color = ink,
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
    )
}

/** In the middle, a digit more moves all the others along: they slide to where they go from where they were. */
@Composable
private fun rememberSlide(text: String, width: Int): () -> Float {
    // Where it's drawn now, for the next digit to carry on from.
    val before = remember { object { var width = width; var at = { 0f } } }
    val slide = remember(text) {
        val from = before.at() + (width - before.width) / 2f
        val progress = Animatable(if (from == 0f) 1f else 0f)
        progress to { from * (1 - progress.value) }
    }
    SideEffect {
        before.width = width
        before.at = slide.second
    }
    LaunchedEffect(slide) { slide.first.animateTo(1f, WalletMotion.quick()) }
    return slide.second
}

/** The number pad, docked at the bottom like the phone's own keyboard. */
@Composable
fun NumberPad(decimal: Boolean, onKey: (PadKey) -> Unit, modifier: Modifier = Modifier) {
    val colors = WalletTheme.colors
    val haptics = rememberHaptics()
    val label = stringResource(R.string.core_ui_number_pad)
    val delete = stringResource(R.string.core_ui_delete_digit)
    val press = { key: PadKey ->
        haptics.key()
        onKey(key)
    }
    Column(
        modifier.fillMaxWidth().background(colors.tray).navigationBarsPadding().padding(7.dp).semantics { contentDescription = label },
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        for (row in listOf("123", "456", "789")) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { for (d in row) DigitKey(d.toString(), Modifier.weight(1f)) { press(PadKey.Digits(d.toString())) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            // Yen amounts are mostly round thousands; other currencies need cents.
            if (decimal) DigitKey(".", Modifier.weight(1f)) { press(PadKey.Point) } else DigitKey("000", Modifier.weight(1f)) { press(PadKey.Digits("000")) }
            DigitKey("0", Modifier.weight(1f)) { press(PadKey.Digits("0")) }
            val back = remember { MutableInteractionSource() }
            Surface({ press(PadKey.Back) }, Modifier.weight(1f).gives(back, Give.Small).height(KeyHeight).semantics { contentDescription = delete }, shape = KeyShape, color = Color.Transparent, contentColor = colors.text, interactionSource = back) {
                Box(contentAlignment = Alignment.Center) { LineIcon(WalletIcons.backspace, contentDescription = null, size = 26.dp) }
            }
        }
    }
}

private val KeyHeight = 54.dp
private val KeyShape = RoundedCornerShape(12.dp)

@Composable
private fun DigitKey(key: String, modifier: Modifier, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Surface(onClick, modifier.gives(press, Give.Small).height(KeyHeight), shape = KeyShape, color = WalletTheme.colors.key, contentColor = WalletTheme.colors.text, interactionSource = press) {
        Box(contentAlignment = Alignment.Center) { Text(key, style = MaterialTheme.typography.titleLarge.figures(), fontSize = 24.sp, fontWeight = FontWeight.Medium) }
    }
}

/**
 * One amount to give, in a sheet: what an account holds, a goal's part of the pay.
 * [max] is the most it can be; [onDone] gets null when it's left empty.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmountSheet(title: String, amount: Long?, settings: WalletSettings, onDone: (Long?) -> Unit, onDismiss: () -> Unit, max: Long? = null) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    WalletSheet(onDismiss, sheet, contentWindowInsets = { WindowInsets(0) }) {
        AmountSheetContent(title, amount, settings, max) { typed ->
            onDone(typed)
            scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() }
        }
    }
}

/** [AmountSheet]'s insides, apart from its window, so they can be drawn on their own (screenshots). */
@Composable
fun AmountSheetContent(title: String, amount: Long?, settings: WalletSettings, max: Long? = null, onDone: (Long?) -> Unit) {
    val exponent = settings.currencyExponent
    var typed by rememberSaveable { mutableStateOf(if (amount == 0L) "0" else typedAmount(amount ?: 0, exponent)) }
    Column(Modifier.fillMaxWidth()) {
        Text(title, Modifier.padding(horizontal = 20.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        BigAmount(typed, rememberMoneyFormat(settings), title, Modifier.padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 24.dp), size = 48f)
        Cta(stringResource(DesignSystemR.string.designsystem_done), { onDone(typedMinor(typed, exponent)?.let { minOf(it, max ?: it) }) }, Modifier.padding(horizontal = 20.dp).padding(bottom = 14.dp))
        NumberPad(exponent > 0, { typed = pressKey(typed, it, exponent) })
    }
}
