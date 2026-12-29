package com.rudnam.wallet.feature.start

import com.rudnam.wallet.core.model.PhoneApp
import com.rudnam.wallet.core.testing.MainDispatcherRule
import com.rudnam.wallet.core.testing.TestPaymentApps
import com.rudnam.wallet.core.testing.TestStartRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which apps are offered, and which of them are read. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PayAppsViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @Test
    fun `an app picked is read, one switched off isn't, and it's asked once`() = runTest {
        val apps = TestPaymentApps(listOf(PhoneApp("com.amazon.mShop.android.shopping", "Amazon"), PhoneApp("com.example.notes", "Notes")))
        val start = TestStartRepository().apply { askApps.value = true }
        val vm = PayAppsViewModel(apps, start, UnconfinedTestDispatcher())
        backgroundScope.launch(UnconfinedTestDispatcher()) { vm.uiState.collect {} }
        fun read(name: String) = vm.uiState.value!!.apps.first { it.first.label == name }.second
        val amazon = vm.uiState.value!!.apps.first { it.first.label == "Amazon" }.first
        assertFalse(read("Amazon"))
        assertEquals(listOf("Notes"), vm.uiState.value!!.others.map { it.label })
        vm.setOn(amazon, true)
        assertTrue(read("Amazon"))
        vm.setOn(amazon, false)
        assertFalse(read("Amazon"))
        vm.setOn(amazon, true)
        assertTrue(read("Amazon"))
        vm.done()
        assertFalse(start.askApps.value)
    }
}
