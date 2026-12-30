package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudnam.wallet.core.designsystem.R
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
/**
 * One thing at a time, over the page: a payment, payday, adding a record. What it says is in the
 * middle, and what to press stays at the bottom, in the thumb's reach (the website's Flow.tsx).
 */
@Composable
fun FlowLayout(
    modifier: Modifier = Modifier,
    /** A step back, where there is one. */
    onBack: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    /** At the top left, where there's nowhere to go back to. */
    lead: (@Composable () -> Unit)? = null,
    /** In the middle at the top: a few words, or what to choose between. */
    head: (@Composable () -> Unit)? = null,
    /** At the top right: one round button, or a word. */
    action: (@Composable () -> Unit)? = null,
    /** The buttons at the bottom. */
    foot: (@Composable ColumnScope.() -> Unit)? = null,
    /** Under the buttons, edge to edge: the number pad. */
    pad: (@Composable () -> Unit)? = null,
    /** What it says sits in the middle of the room there is, not at the top. */
    centered: Boolean = false,
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) = CompositionLocalProvider(LocalContentColor provides WalletTheme.colors.text) {
    Column(modifier.fillMaxSize().background(WalletTheme.colors.ground).statusBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = PageMargin).padding(top = 10.dp).heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                when {
                    onBack != null -> TopBarIconButton(WalletIcons.back, stringResource(R.string.designsystem_back), onBack)
                    onClose != null -> TopBarIconButton(WalletIcons.close, stringResource(R.string.designsystem_close), onClose)
                    else -> lead?.invoke()
                }
            }
            Box(Modifier.widthIn(max = 240.dp)) { head?.let { ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp), it) } }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { action?.invoke() }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(scroll).heightIn(min = maxHeight).padding(horizontal = PageMargin).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp, if (centered) Alignment.CenterVertically else Alignment.Top),
                content = content,
            )
        }
        foot?.let {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = PageMargin).padding(top = 12.dp, bottom = if (pad == null) 16.dp else 14.dp)
                    .then(if (pad == null) Modifier.navigationBarsPadding() else Modifier),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                content = it,
            )
        }
        pad?.invoke()
    }
}

/** What a step asks or says, over the rest of it. */
@Composable
fun FlowHeading(text: String, modifier: Modifier = Modifier) {
    val japanese = LocalLocale.current.platformLocale.language == "ja"
    Text(
        text,
        modifier.padding(start = 4.dp, end = 4.dp, top = 22.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.headlineLarge.copy(
            fontSize = if (japanese) 26.sp else 31.sp,
            lineHeight = if (japanese) 34.sp else 36.sp,
            lineBreak = LineBreak.Heading,
        ),
    )
}

/** The one thing to press. */
@Composable
fun Cta(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    Button(onClick, modifier.fillMaxWidth().height(54.dp), enabled) {
        // Another thing to press fades in; an amount in it just changes, as fast as it's moved.
        AnimatedContent(
            text,
            contentKey = { it.filterNot(Char::isDigit) },
            transitionSpec = { ContentTransform(fadeIn(WalletMotion.quick()), fadeOut(WalletMotion.quick()), sizeTransform = null) },
            contentAlignment = Alignment.Center,
            label = "cta",
        ) { Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }

/** The way round it. */
@Composable
fun QuietCta(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    TextButton(onClick, modifier.fillMaxWidth().height(46.dp), enabled, colors = ButtonDefaults.textButtonColors(contentColor = WalletTheme.colors.muted), contentPadding = PaddingValues(horizontal = 8.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

/** A small choice under a figure: white on the ground, tinted on a white group. [description]: what TalkBack says, where [text] alone doesn't say what of. */
@Composable
fun Pill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = WalletTheme.colors
    val press = remember { MutableInteractionSource() }
    Surface(
        onClick,
        interactionSource = press,
        modifier = modifier.gives(press).semantics { description?.let { contentDescription = it } },
        shape = CircleShape,
        color = if (LocalOnGroup.current) colors.sunken else colors.surface,
        contentColor = colors.text,
    ) {
        Row(Modifier.height(38.dp).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            leading?.invoke()
            Text(text, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            trailing?.invoke()
        }
    }
}

/** A few pills in a line, in the middle; what doesn't fit goes on the next one. */
@Composable
fun Pills(modifier: Modifier = Modifier, content: @Composable FlowRowScope.() -> Unit) = FlowRow(
    modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    verticalArrangement = Arrangement.spacedBy(8.dp),
    content = content,
)

/** Words to choose between, at the top of a flow (Spent, Got, Moved): the chosen one is black. */
@Composable
fun <T> Words(choices: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, description: String, modifier: Modifier = Modifier) {
    val colors = WalletTheme.colors
    Row(modifier.selectableGroup().semantics { contentDescription = description }) {
        for ((choice, label) in choices) {
            val ink by animateColorAsState(if (choice == selected) colors.text else colors.muted, label = "word")
            Text(
                label,
                Modifier.selectable(choice == selected, remember { MutableInteractionSource() }, indication = null, role = Role.RadioButton) { onSelect(choice) }.padding(horizontal = 11.dp, vertical = 12.dp),
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.5.sp),
                fontWeight = FontWeight.SemiBold,
                color = ink,
                maxLines = 1,
            )
        }
    }
}

/** One thing in a list of them: its name on the left and what it is on the right. */
@Composable
fun FactRow(name: String, value: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = 54.dp).padding(horizontal = PageMargin),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.titleSmall.figures(), color = color)
        trailing?.invoke()
    }
}

/** From one step of a flow to the next: it comes in a short way from the right as the last one fades, and going back, from the left. */
fun stepTransition(forward: Boolean) = ContentTransform(
    slideInHorizontally(WalletMotion.step()) { (if (forward) it else -it) / STEP_SHARE } + fadeIn(WalletMotion.step()),
    fadeOut(tween(STEP_OUT, easing = LinearEasing)),
    sizeTransform = null,
)

private const val STEP_SHARE = 14
private const val STEP_OUT = 90
