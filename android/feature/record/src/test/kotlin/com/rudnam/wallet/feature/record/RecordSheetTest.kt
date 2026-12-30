package com.rudnam.wallet.feature.record

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.testing.SampleWallet
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class RecordSheetTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun tokyo() = TimeZone.setDefault(TimeZone.getTimeZone(SampleWallet.zone))

    private fun actions(onKind: (TransactionKind) -> Unit = {}) = object : NoRecordActions() {
        override fun kind(kind: TransactionKind) = onKind(kind)
    }

    private fun readyState(kind: TransactionKind = TransactionKind.Expense) = RecordUiState.Ready(
        wallet = SampleWallet.wallet,
        form = RecordForm(kind = kind, occurredAt = SampleWallet.now, amount = "550", categoryId = 10, accountId = 1, toAccountId = 3),
        record = SampleWallet.records.first { it.id == 18L },
        payeeSuggestions = emptyList(),
        tagSuggestions = emptyList(),
        busy = false,
        problem = null,
        serverMessage = null,
        confirming = null,
        confirmingDelete = false,
    )

    @Test
    fun `tapping close button calls onClose`() {
        var closed = false
        compose.setContent {
            WalletTheme {
                RecordSheetContent(readyState(), actions(), onClose = { closed = true })
            }
        }
        compose.onNodeWithContentDescription("Close").performClick()
        assertTrue(closed)
    }

    @Test
    fun `kind picker selects expense income and transfer`() {
        var chosen: TransactionKind? = null
        compose.setContent {
            WalletTheme {
                RecordSheetContent(readyState(TransactionKind.Income), actions(onKind = { chosen = it }))
            }
        }
        compose.onNodeWithText("Income").assertIsSelected()
        compose.onNodeWithText("Transfer").performClick()
        assertEquals(TransactionKind.Transfer, chosen)
    }

    @Test
    fun `a small downward swipe does not dismiss the sheet`() {
        var dismissed = false
        compose.setContent {
            WalletTheme {
                RecordSheet(readyState(), actions(), onDismiss = { dismissed = true })
            }
        }
        compose.waitForIdle()
        // Small downward swipe (60px) on the sheet title should not dismiss.
        compose.onNodeWithText("Edit record").performTouchInput {
            swipeDown(startY = centerY, endY = centerY + 60f)
        }
        compose.waitForIdle()
        assertFalse(dismissed)
    }

    @Test
    fun `gentle downward flick on scrollable body snaps back quickly without stalling`() {
        var dismissed = false
        compose.setContent {
            WalletTheme {
                RecordSheet(readyState(), actions(), onDismiss = { dismissed = true })
            }
        }
        compose.waitForIdle()
        val initialTop = compose.onNodeWithText("Edit record").fetchSemanticsNode().boundsInWindow.top

        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Payee").performTouchInput {
            swipeDown(startY = centerY, endY = centerY + 60f, durationMillis = 200L)
        }
        // Advance 500ms: well under the 1-2s decay stall if SideEffect deltas were consumed.
        compose.mainClock.advanceTimeBy(500L)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        assertFalse(dismissed)
        val settledTop = compose.onNodeWithText("Edit record").fetchSemanticsNode().boundsInWindow.top
        assertEquals(initialTop, settledTop, 2f)
    }

    @Test
    fun `downward swipe on header dismisses sheet`() {
        var dismissed = false
        compose.setContent {
            WalletTheme {
                RecordSheet(readyState(), actions(), onDismiss = { dismissed = true })
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Edit record").performTouchInput {
            swipeDown(startY = centerY, endY = centerY + 240f, durationMillis = 200L)
        }
        compose.waitForIdle()
        assertTrue(dismissed)
    }

    @Test
    fun `downward swipe on scrollable body at top dismisses sheet`() {
        var dismissed = false
        compose.setContent {
            WalletTheme {
                RecordSheet(readyState(), actions(), onDismiss = { dismissed = true })
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Payee").performTouchInput {
            swipeDown(startY = centerY, endY = centerY + 240f, durationMillis = 200L)
        }
        compose.waitForIdle()
        assertTrue(dismissed)
    }
}
