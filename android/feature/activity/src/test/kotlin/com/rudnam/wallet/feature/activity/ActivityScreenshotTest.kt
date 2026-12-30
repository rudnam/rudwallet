package com.rudnam.wallet.feature.activity

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.unit.Dp
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.BulkChange
import com.rudnam.wallet.core.model.RecordFilter
import com.rudnam.wallet.core.model.SetAsideRecord
import com.rudnam.wallet.core.model.Tag
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionStatus
import com.rudnam.wallet.core.testing.SampleWallet
import java.time.YearMonth
import java.util.TimeZone
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Activity at phone size, into build/outputs/roborazzi (CI's native-screenshots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h1600dp-xxhdpi")
class ActivityScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun tokyo() = TimeZone.setDefault(TimeZone.getTimeZone(SampleWallet.zone))

    private val nothing = object : ActivityActions {
        override fun refresh(userAsked: Boolean) {}
        override fun previousMonth() {}
        override fun nextMonth() {}
        override fun setAccount(id: Long?) {}
        override fun setCategory(id: Long?) {}
        override fun search(query: String) {}
        override fun setTag(tag: String?) {}
        override fun clearSearch() {}
        override fun startChoosing() {}
        override fun toggle(id: Long) {}
        override fun chooseAll(all: Boolean) {}
        override fun bulk(change: BulkChange) {}
    }
    private val navigation = object : ActivityNavigation {
        override fun openRecord(record: Transaction) {}
        override fun addRecord() {}
        override fun openDuplicates() {}
        override fun back() {}
    }

    /** Where the app puts what's waiting for a check (feature:check). */
    private fun waiting(): LazyListScope.(Boolean, Dp) -> Unit = { _, _ ->
        item(key = "to-check") { Box(Modifier.animateItem().fillMaxWidth().height(200.dp)) { Text("To check") } }
    }

    private fun state(selected: Set<Long>? = null, filter: RecordFilter = RecordFilter(), caught: Int = 0, world: Boolean = false, japanese: Boolean = false) = ActivityUiState.Ready(
        wallet = if (world) SampleWallet.World.wallet else if (japanese) SampleWallet.InJapanese.wallet else SampleWallet.wallet,
        month = YearMonth.of(2026, 11),
        filter = filter,
        records = (if (world) SampleWallet.World.records else SampleWallet.records).filter { it.confirmed || it.status != TransactionStatus.Review },
        capped = false,
        searchOffline = false,
        spent = 19_570,
        income = 280_000,
        tags = listOf(Tag("dinner", 4), Tag("trip", 2)),
        selected = selected,
        refreshing = false,
        busy = false,
        caught = caught,
    )

    private fun shot(name: String, state: ActivityUiState.Ready, dark: Boolean = false) {
        compose.setContent { WalletTheme(darkTheme = dark) { ActivityScreen(state, nothing, navigation, now = SampleWallet.now) } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/activity-$name.png")
    }

    @Test
    fun month() = shot("month", state())

    // The store listing's screenshots (android/store): 9:16, the English one in
    // dollars (SampleWallet.World), the Japanese one in yen.
    @Test
    @Config(qualifiers = "w411dp-h731dp-xxhdpi")
    fun store() = shot("store", state(world = true))

    @Test
    @Config(qualifiers = "ja-w411dp-h731dp-xxhdpi")
    fun storeJapanese() = shot("store-ja", state(japanese = true))

    @Test
    fun dark() = shot("month-dark", state(), dark = true)

    @Test
    @Config(qualifiers = "ja-w411dp-h1600dp-xxhdpi")
    fun japanese() = shot("month-ja", state())

    @Test
    fun choosing() = shot("choosing", state(selected = setOf(18L, 16L)))

    /** The last payment dealt with: its card goes, and the records glide up to where it was. */
    @Test
    fun closingUp() {
        val waiting = mutableStateOf(true)
        compose.setContent { WalletTheme { ActivityScreen(state(), nothing, navigation, toCheck = if (waiting.value) waiting() else { { _, _ -> } }, now = SampleWallet.now) } }
        fun top() = compose.onNodeWithText("Today").fetchSemanticsNode().positionInRoot.y
        val before = top()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { waiting.value = false }
        val seen = List(60) { compose.mainClock.advanceTimeBy(16); top() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val after = top()
        assertTrue("Today went from $before to $after", after < before - 100)
        assertTrue("jumped: $seen", seen.any { it < before - 20 && it > after + 20 })
        assertTrue("went back down: $seen", seen.zipWithNext().all { (a, b) -> b <= a + 1f })
    }

    @Test
    fun tag() = shot("tag", state(filter = RecordFilter(tag = "dinner")))

    @Test
    fun caught() = shot("caught", state(caught = 2))

    private val original = SampleWallet.records.first { it.id == 16L }
    private val duplicates = DuplicatesUiState.Ready(
        wallet = SampleWallet.wallet,
        records = listOf(
            SetAsideRecord(original.copy(id = 40, status = TransactionStatus.Review, duplicateOfId = 16, sourceLabel = "PayPay"), SampleWallet.now, original),
            SetAsideRecord(original.copy(id = 41, status = TransactionStatus.Review, duplicateOfId = 99, payee = "Lawson", amount = 640), SampleWallet.now, null),
        ),
        offline = false,
        busy = false,
    )
    private val noDuplicateActions = object : DuplicatesActions {
        override fun load() {}
        override fun bringBack(record: SetAsideRecord) {}
    }

    private fun duplicatesShot(name: String, dark: Boolean = false) {
        compose.setContent { WalletTheme(darkTheme = dark) { DuplicatesScreen(duplicates, noDuplicateActions, onBack = {}, now = SampleWallet.now) } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/activity-$name.png")
    }

    @Test
    fun duplicatesPage() = duplicatesShot("duplicates")

    @Test
    fun duplicatesDark() = duplicatesShot("duplicates-dark", dark = true)

    @Test
    @Config(qualifiers = "ja-w411dp-h1600dp-xxhdpi")
    fun duplicatesJapanese() = duplicatesShot("duplicates-ja")
}
