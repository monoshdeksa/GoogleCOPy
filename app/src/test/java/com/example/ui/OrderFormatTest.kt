package com.example.ui

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OrderFormatTest {

    @Test
    fun `formatOrderText toggles label prefix without duplicating it`() {
        assertEquals("2411188X9K2M1P", formatOrderText("2411188X9K2M1P", includeLabelPrefix = false))
        assertEquals(
            "No Pesanan Penerima: 2411188X9K2M1P",
            formatOrderText("2411188X9K2M1P", includeLabelPrefix = true)
        )
        assertEquals(
            "No Pesanan Penerima: 2411188X9K2M1P",
            formatOrderText("No Pesanan Penerima: 2411188X9K2M1P", includeLabelPrefix = true)
        )
        assertEquals(
            "2411188X9K2M1P",
            formatOrderText("No Pesanan Penerima: 2411188X9K2M1P", includeLabelPrefix = false)
        )
        assertEquals("", formatOrderText("   ", includeLabelPrefix = true))
        assertEquals("", formatOrderText("No Pesanan Penerima: ", includeLabelPrefix = false))
    }

    @Test
    fun `copyPrimaryOrder writes formatted text to clipboard for both modes`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val vm = MainViewModel(app)

        vm.onOrderDraftChanged("2411188X9K2M1P")

        vm.setIncludeLabelPrefix(true)
        vm.copyPrimaryOrder()
        assertEquals(
            "No Pesanan Penerima: 2411188X9K2M1P",
            clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        )

        vm.setIncludeLabelPrefix(false)
        vm.copyPrimaryOrder()
        assertEquals(
            "2411188X9K2M1P",
            clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        )
    }
}
