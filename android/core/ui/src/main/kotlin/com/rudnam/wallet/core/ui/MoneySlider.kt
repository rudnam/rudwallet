package com.rudnam.wallet.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.bigFigures
import kotlin.math.ceil
import kotlin.math.roundToLong

/** An amount on a slider, in round steps, with what it stands for and how much it is over it. [onDone]: once it's let go. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoneySlider(label: String, value: Long, max: Long, step: Long, format: MoneyFormat, onMove: (Long) -> Unit, modifier: Modifier = Modifier, onDone: () -> Unit = {}) {
    val colors = WalletTheme.colors
    val haptics = rememberHaptics()
    val shown = format.money(value)
    val now by rememberUpdatedState(value)
    val slider = remember(max, step) { SliderState(value.toFloat(), 0, 0f..max.coerceAtLeast(1).toFloat()) }
    LaunchedEffect(slider, value) { slider.value = value.toFloat() }
    WalletPanel(modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = PageMargin, top = 15.dp, end = PageMargin, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(shown, style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp).bigFigures())
            }
            Slider(
                state = slider,
                onValueChange = {
                    // The end may not be a round one: near it, it's the end.
                    val to = if (max - it < step / 2f) max else (it / step).roundToLong() * step
                    slider.value = to.toFloat()
                    if (to != now) {
                        haptics.select()
                        onMove(to)
                    }
                },
                onValueChangeFinished = onDone,
                modifier = Modifier.semantics {
                    contentDescription = label
                    stateDescription = shown
                },
                thumb = { Box(Modifier.size(28.dp).shadow(3.dp, CircleShape).background(Color.White, CircleShape)) },
                track = { s ->
                    // Material leaves half a thumb at each end; the line runs to the card's margins all the same.
                    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                        val out = 14.dp.toPx()
                        val round = CornerRadius(size.height / 2)
                        drawRoundRect(colors.fill, Offset(-out, 0f), Size(size.width + out * 2, size.height), round)
                        drawRoundRect(colors.goalFill, Offset(-out, 0f), Size(out + size.width * s.coercedValueAsFraction, size.height), round)
                    }
                },
            )
        }
    }
}

/** How far a slider goes, in what steps. */
data class MoneyScale(val max: Long, val step: Long) {
    companion object {
        /** One that reaches this far, in round steps. */
        fun reaching(reach: Double): MoneyScale {
            val far = maxOf(reach, 40.0)
            val step = roundStep(far / 50)
            return MoneyScale(ceil(far / step).toLong() * step, step)
        }
    }
}

/** The round number (1, 2 or 5 and noughts) no less than this. */
fun roundStep(least: Double): Long {
    var ten = 1L
    while (ten * 10 <= least) ten *= 10
    return listOf(1, 2, 5, 10).map { it * ten }.first { it >= least }
}
