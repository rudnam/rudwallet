package com.rudnam.wallet.ui

import android.content.res.Resources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import com.rudnam.wallet.R
import com.rudnam.wallet.core.data.repository.RecordEvent
import com.rudnam.wallet.core.data.repository.SaveResult
import com.rudnam.wallet.core.data.repository.SignOutReason
import com.rudnam.wallet.core.designsystem.component.LocalSeenValues
import com.rudnam.wallet.core.designsystem.component.SeenValues
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.ImportSource
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.LocalPageIsOnTop
import com.rudnam.wallet.core.ui.LocalPageIsOpen
import com.rudnam.wallet.core.ui.LocalSharedTransitionScope
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.ServerText
import com.rudnam.wallet.feature.account.AccountNavigation
import com.rudnam.wallet.feature.account.navigation.accountScreen
import com.rudnam.wallet.feature.activity.ActivityNavigation
import com.rudnam.wallet.feature.activity.navigation.ActivityRoute
import com.rudnam.wallet.feature.activity.navigation.DuplicatesRoute
import com.rudnam.wallet.feature.activity.navigation.activityScreen
import com.rudnam.wallet.feature.check.navigation.checkScreen
import com.rudnam.wallet.feature.check.toCheckItems
import com.rudnam.wallet.feature.goals.GoalsNavigation
import com.rudnam.wallet.feature.goals.navigation.GoalRoute
import com.rudnam.wallet.feature.goals.navigation.goalsScreens
import com.rudnam.wallet.feature.imports.ImportsNavigation
import com.rudnam.wallet.feature.imports.navigation.CardRoute
import com.rudnam.wallet.feature.imports.navigation.ImportReviewRoute
import com.rudnam.wallet.feature.imports.navigation.importsScreens
import com.rudnam.wallet.feature.insights.InsightsNavigation
import com.rudnam.wallet.feature.insights.Repeating
import com.rudnam.wallet.feature.insights.navigation.RecurringRoute
import com.rudnam.wallet.feature.insights.navigation.UpcomingRoute
import com.rudnam.wallet.feature.insights.navigation.insightsScreen
import com.rudnam.wallet.feature.moments.navigation.MonthEndRoute
import com.rudnam.wallet.feature.moments.navigation.PaydayRoute
import com.rudnam.wallet.feature.moments.navigation.momentsScreens
import com.rudnam.wallet.feature.record.navigation.RecordRoute
import com.rudnam.wallet.feature.record.navigation.recordScreens
import com.rudnam.wallet.feature.record.navigation.route
import com.rudnam.wallet.feature.settings.SettingsNavigation
import com.rudnam.wallet.feature.settings.navigation.settingsScreen
import com.rudnam.wallet.feature.signin.navigation.SignInRoute
import com.rudnam.wallet.feature.signin.navigation.signInScreen
import com.rudnam.wallet.feature.start.navigation.startScreens
import com.rudnam.wallet.feature.wallet.WalletNavigation
import com.rudnam.wallet.feature.wallet.navigation.WalletRoute
import com.rudnam.wallet.feature.wallet.navigation.walletScreen
import com.rudnam.wallet.navigation.TopLevelDestination
import com.rudnam.wallet.navigation.enter
import com.rudnam.wallet.navigation.exit
import com.rudnam.wallet.navigation.popEnter
import com.rudnam.wallet.navigation.popExit
import com.rudnam.wallet.navigation.predictivePopExit
import com.rudnam.wallet.navigation.rememberPageIsOnTop
import com.rudnam.wallet.navigation.rememberPageIsOpen
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow

/** The app: the four tabs along the bottom, and the pages above them, each a destination of the NavHost. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun RudWalletApp(
    signedIn: Boolean,
    /** Where they are before the app's own pages; null while that's being set up. */
    gate: Gate?,
    reviewCount: Int,
    links: Flow<String>,
    recordEvents: Flow<RecordEvent>,
    wallet: Wallet?,
    onUndo: suspend (RecordEvent) -> SaveResult,
    signOuts: Flow<SignOutReason> = emptyFlow(),
    appState: RudWalletAppState = rememberRudWalletAppState(),
    /** Update tapped on a copy from the Play Store: Play's own update screen. */
    onPlayUpdate: () -> Unit = {},
) {
    val snackbar = remember { SnackbarHostState() }
    // Kept for as long as someone is signed in, so an amount that changed rolls from what they last saw.
    val seen = remember(signedIn) { SeenValues() }
    RecordMessages(recordEvents, wallet, snackbar, onUndo)
    val tab = appState.currentTab
    val toCheck: @Composable () -> (LazyListScope.(first: Boolean) -> Unit) = { toCheckItems(onCheck = { appState.openPath("review") }) }

    FollowSession(gate, links, appState)
    // An account deleted in Settings: the sign-in page says so.
    LaunchedEffect(signOuts) { signOuts.collect { if (it == SignOutReason.Deleted) appState.showSignIn(deleted = true) } }

    Scaffold(
        containerColor = WalletTheme.colors.ground,
        contentWindowInsets = WindowInsets(0),
        // Off the tabs there's no bar to stand on: over the phone's own, and over what a flow has at its foot.
        snackbarHost = { SnackbarHost(snackbar, if (tab != null) Modifier else Modifier.navigationBarsPadding().padding(bottom = if (appState.onFlow) FlowFoot else 0.dp)) },
        bottomBar = { AnimatedTabBar(tab, reviewCount, appState::navigateToTab, onAddRecord = { appState.openPath("add") }) },
    ) { padding ->
        // Pages can share elements as they change (an account's card grows into its page).
        SharedTransitionLayout(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            // Which pages are open and which is on top, so a page being closed, and Wallet's
            // cards as one goes back into the stack, can tell (core/ui's SharedElements.kt).
            CompositionLocalProvider(
                LocalSeenValues provides seen,
                LocalSharedTransitionScope provides this,
                LocalPageIsOpen provides rememberPageIsOpen(appState.navController),
                LocalPageIsOnTop provides rememberPageIsOnTop(appState.navController),
            ) {
                NavHost(
                    appState.navController,
                    startDestination = WalletRoute,
                    enterTransition = { enter() },
                    exitTransition = { exit() },
                    popEnterTransition = { popEnter() },
                    popExitTransition = { popExit() },
                    // The back gesture plays the same ones as it's dragged, the closing page going
                    // the way the finger does. Left out, Navigation
                    // (2.10) uses its own: the closing page shrinks to 70% as it fades, all of it
                    // around an account's card as the card shrinks back into Wallet.
                    predictivePopEnterTransition = { popEnter() },
                    predictivePopExitTransition = { swipeEdge -> predictivePopExit(swipeEdge) },
                ) {
                    walletScreen(
                        navigation = object : WalletNavigation {
                            override fun openPage(path: String) = appState.openPath(path)
                            override fun openRecord(record: Transaction) = appState.navController.navigate(record.route())
                            override fun addRecord() = appState.openPath("add")
                            override fun openPayday() = appState.navController.navigate(PaydayRoute)
                            override fun openMonthEnd() = appState.navController.navigate(MonthEndRoute)
                            override fun updateFromPlay() = onPlayUpdate()
                        },
                        snackbar = snackbar,
                        toCheck = toCheck,
                    )
                    activityScreen(
                        navigation = object : ActivityNavigation {
                            override fun openRecord(record: Transaction) = appState.navController.navigate(record.route())
                            override fun addRecord() = appState.openPath("add")
                            override fun openDuplicates() = appState.navController.navigate(DuplicatesRoute)
                            override fun back() {
                                appState.navController.popBackStack()
                            }
                        },
                        snackbar = snackbar,
                        toCheck = toCheck,
                    )
                    accountScreen(
                        navigation = object : AccountNavigation {
                            override fun back() {
                                appState.navController.popBackStack()
                            }
                            override fun editAccounts() = appState.openPath("settings?section=accounts")
                            override fun openRecord(record: Transaction) = appState.navController.navigate(record.route())
                        },
                        snackbar = snackbar,
                    )
                    signInScreen(onBack = {
                        val nav = appState.navController
                        if (nav.previousBackStackEntry == null) null else ({ nav.popBackStack() })
                    })
                    startScreens(
                        onSignIn = { appState.navController.navigate(SignInRoute()) },
                        onSignUp = { appState.navController.navigate(SignInRoute(signUp = true)) },
                    )
                    insightsScreen(
                        navigation = object : InsightsNavigation {
                            override fun openRecords(month: YearMonth, categoryId: Long?, accountId: Long?) =
                                appState.navController.navigate(ActivityRoute(month = month.toString(), account = accountId, category = categoryId))
                            override fun openRecurring(of: Repeating) = appState.navController.navigate(RecurringRoute(of.key))
                            override fun openUpcoming() = appState.navController.navigate(UpcomingRoute)
                            override fun back() {
                                appState.navController.popBackStack()
                            }
                        },
                        snackbar = snackbar,
                    )
                    goalsScreens(
                        navigation = object : GoalsNavigation {
                            override fun openGoal(id: Long) = appState.navController.navigate(GoalRoute(id))
                            override fun back() {
                                appState.navController.popBackStack()
                            }
                        },
                        snackbar = snackbar,
                    )
                    settingsScreen(
                        navigation = object : SettingsNavigation {
                            override fun open(path: String) = appState.openPath(path)
                            override fun back() {
                                appState.navController.popBackStack()
                            }
                        },
                        snackbar = snackbar,
                    )
                    importsScreens(
                        navigation = object : ImportsNavigation {
                            override fun back() {
                                appState.navController.popBackStack()
                            }
                            override fun review(source: ImportSource, uri: String?) = appState.navController.navigate(ImportReviewRoute(source.key, uri))
                            override fun card() = appState.navController.navigate(CardRoute)
                            override fun open(path: String) = appState.openPath(path)
                        },
                        snackbar = snackbar,
                    )
                    recordScreens(onEdit = { appState.navController.navigate(RecordRoute(it)) }, onClose = { appState.navController.popBackStack() })
                    checkScreen(onEdit = { appState.navController.navigate(RecordRoute(it.id)) }, onClose = { appState.navController.popBackStack() })
                    momentsScreens(
                        onBills = { appState.openPath("upcoming") },
                        onGoals = { appState.navigateToTab(TopLevelDestination.Goals) },
                        onClose = { appState.navController.popBackStack() },
                    )
                }
            }
        }
    }
}

/** How much a flow has at its foot: a button, and room around it. */
private val FlowFoot = 88.dp

/**
 * The app follows the session: the first screens or the sign-in page without one, what's left
 * to ask of someone new, then Wallet. Links into the app (the widgets: <package>://open/<page>)
 * wait till that's all done: opened before, their page would have nothing to load.
 */
@Composable
internal fun FollowSession(gate: Gate?, links: Flow<String>, appState: RudWalletAppState) {
    LaunchedEffect(gate) { gate?.let(appState::show) }
    val open = gate == Gate.Open
    LaunchedEffect(open, links) {
        if (open) links.collect { appState.openPath(it) }
    }
}

/**
 * The tab bar, on the tabs only: it slides away as a page opens on top of a tab, and back as
 * the page closes, in step with the pages (rather than vanishing in one frame).
 */
@Composable
private fun AnimatedTabBar(
    tab: TopLevelDestination?,
    reviewCount: Int,
    onSelect: (TopLevelDestination) -> Unit,
    onAddRecord: () -> Unit,
) {
    // While it slides away there's no tab any more: it keeps showing the last one.
    val last = remember { object { var tab = TopLevelDestination.Wallet } }
    if (tab != null) last.tab = tab
    val spec = WalletMotion.pageSpring<IntSize>()
    val slide = WalletMotion.pageSpring<IntOffset>()
    AnimatedVisibility(
        visible = tab != null,
        enter = expandVertically(spec, expandFrom = Alignment.Top) + slideInVertically(slide) { it },
        exit = shrinkVertically(spec, shrinkTowards = Alignment.Top) + slideOutVertically(slide) { it },
    ) {
        TabBar(last.tab, reviewCount, onSelect, onAddRecord)
    }
}

/** The bar itself: the four tabs, and between them the button that adds a record. */
@Composable
internal fun TabBar(
    current: TopLevelDestination,
    reviewCount: Int,
    onSelect: (TopLevelDestination) -> Unit,
    onAddRecord: () -> Unit,
) {
    val colors = WalletTheme.colors
    Surface(color = colors.surface, contentColor = colors.text) {
        Column {
            HorizontalDivider(thickness = 1.dp, color = colors.border)
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TopLevelDestination.entries.forEachIndexed { index, tab ->
                    if (index == 2) AddButton(onAddRecord)
                    Tab(tab, selected = tab == current, reviewCount = if (tab == TopLevelDestination.Activity) reviewCount else 0, Modifier.weight(1f)) { if (tab != current) onSelect(tab) }
                }
            }
        }
    }
}

@Composable
private fun Tab(tab: TopLevelDestination, selected: Boolean, reviewCount: Int, modifier: Modifier, onClick: () -> Unit) {
    val colors = WalletTheme.colors
    val tint by animateColorAsState(if (selected) colors.text else colors.muted, label = "tab-tint")
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.86f else 1f, WalletMotion.piece(), label = "tab-press")
    val toReview = if (reviewCount > 0) pluralStringResource(R.plurals.to_review, reviewCount, reviewCount) else null
    Column(
        modifier.height(58.dp)
            .selectable(selected = selected, interactionSource = touch, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { toReview?.let { stateDescription = it } },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Box {
            val icon = tab.chosenIcon?.takeIf { selected }
            LineIcon(icon ?: tab.icon, contentDescription = null, Modifier.scale(scale), tint = tint, size = 24.dp, stroke = 1.9f, filled = icon != null)
            Count(reviewCount, Modifier.align(Alignment.TopCenter))
        }
        Text(
            stringResource(tab.label),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
            maxLines = 1,
        )
    }
}

/** How many payments there are to check, over the icon's corner; it takes no room, so nothing moves as it comes and goes. */
@Composable
private fun Count(count: Int, modifier: Modifier) {
    val colors = WalletTheme.colors
    // While it goes, it keeps the number it had.
    val last = remember { object { var count = 0 } }
    if (count > 0) last.count = count
    AnimatedVisibility(
        visible = count > 0,
        modifier = modifier.wrapContentSize(Alignment.TopStart, unbounded = true).offset(x = 15.dp, y = (-6).dp),
        enter = scaleIn(WalletMotion.piece(), initialScale = 0.6f) + fadeIn(WalletMotion.fadeIn()),
        exit = scaleOut(WalletMotion.piece(), targetScale = 0.6f) + fadeOut(WalletMotion.fadeOut()),
    ) {
        Box(
            Modifier.border(2.dp, colors.surface, CircleShape).padding(2.dp).background(colors.action, CircleShape).height(18.dp).widthIn(min = 18.dp).padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(last.count.toString(), Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelSmall.figures(), fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.onAction, maxLines = 1)
        }
    }
}

/** Adds a record, from any tab. */
@Composable
private fun AddButton(onClick: () -> Unit) {
    val colors = WalletTheme.colors
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, WalletMotion.piece(), label = "add-press")
    Surface(
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 8.dp).scale(scale).size(58.dp),
        shape = CircleShape,
        color = colors.action,
        contentColor = colors.onAction,
        interactionSource = touch,
    ) {
        Box(contentAlignment = Alignment.Center) {
            LineIcon(WalletIcons.plus, contentDescription = stringResource(R.string.tab_add), size = 24.dp, stroke = 2.4f)
        }
    }
}

/** What happened to a record, said in the snackbar, with Undo where there is one (as on the website). */
@Composable
private fun RecordMessages(events: Flow<RecordEvent>, wallet: Wallet?, snackbar: SnackbarHostState, onUndo: suspend (RecordEvent) -> SaveResult) {
    val resources = LocalResources.current
    val current by rememberUpdatedState(wallet)
    LaunchedEffect(events) {
        // The latest one: what came before it is old news.
        events.collectLatest { event ->
            val undo = if (event.undoable) resources.getString(R.string.message_undo) else null
            val result = snackbar.showSnackbar(event.words(resources, current), actionLabel = undo, duration = SnackbarDuration.Short)
            if (result != SnackbarResult.ActionPerformed) return@collectLatest
            val after = when (val r = onUndo(event)) {
                is SaveResult.Saved, SaveResult.Done, SaveResult.Queued ->
                    resources.getString(if (event is RecordEvent.Deleted || event is RecordEvent.Dropped) R.string.message_restored else R.string.message_change_undone)
                is SaveResult.Refused -> resources.getString(R.string.message_undo_failed, ServerText.translate(r.message, resources.configuration.locales[0]))
                else -> resources.getString(R.string.message_undo_failed, resources.getString(R.string.message_offline))
            }
            snackbar.showSnackbar(after)
        }
    }
}

private val RecordEvent.undoable: Boolean
    get() = when (this) {
        is RecordEvent.Added, is RecordEvent.Changed, is RecordEvent.Filed, is RecordEvent.Dropped -> true
        is RecordEvent.Deleted -> restorable
        else -> false
    }

private fun RecordEvent.words(resources: Resources, wallet: Wallet?): String {
    val locale = resources.configuration.locales[0]
    fun payee(record: Transaction) = record.payee.ifEmpty { resources.getString(R.string.message_payment) }
    return when (this) {
        is RecordEvent.Added -> {
            val amount = wallet?.let { MoneyFormat(locale, it.settings).money(record.amount) }.orEmpty()
            val category = wallet?.category(record.categoryId)
            if (category != null) resources.getString(R.string.message_added_under, amount, category.name) else resources.getString(R.string.message_added, amount)
        }
        RecordEvent.Queued -> resources.getString(R.string.message_queued)
        RecordEvent.Confirmed -> resources.getString(R.string.message_confirmed)
        is RecordEvent.Filed -> {
            val category = wallet?.category(categoryId)
            if (category != null) resources.getString(R.string.message_filed, payee(before), category.name) else resources.getString(R.string.message_confirmed_one, payee(before))
        }
        is RecordEvent.Dropped -> resources.getString(if (record.duplicateOfId != null) R.string.message_dropped_twice else R.string.message_dropped, payee(record))
        is RecordEvent.FiledAll -> resources.getQuantityString(R.plurals.message_filed_all, count, count)
        is RecordEvent.ShopFiled -> resources.getQuantityString(R.plurals.message_shop, count, count, wallet?.category(categoryId)?.name.orEmpty())
        is RecordEvent.Changed -> resources.getString(R.string.message_saved)
        is RecordEvent.Deleted -> resources.getString(R.string.message_deleted)
        is RecordEvent.Failed -> message?.let { ServerText.translate(it, locale) } ?: resources.getString(R.string.message_offline)
    }
}
