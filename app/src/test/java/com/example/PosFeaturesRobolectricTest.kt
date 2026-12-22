package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AppMenuCatalog
import com.example.data.model.ProductTransaction
import com.example.data.model.StoreProfile
import com.example.data.model.TransactionLineItem
import com.example.util.DeviceInfoHelper
import com.example.util.ReceiptSharePrinterHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PosFeaturesRobolectricTest {

    @Test
    fun `role hidden menus filter independently and protect owner settings`() {
        val store = StoreProfile(
            roleHiddenMenus = mapOf(
                "OWNER" to listOf(AppMenuCatalog.KEY_PENGATURAN, "HUTANG"),
                "KASIR" to listOf("PEMBELIAN", AppMenuCatalog.KEY_PENGATURAN),
                "GUDANG" to listOf("PENJUALAN", "KAS")
            )
        )

        val ownerHidden = store.hiddenMenusForRole("OWNER")
        assertFalse(AppMenuCatalog.KEY_PENGATURAN in ownerHidden)
        assertTrue("HUTANG" in ownerHidden)

        val kasirHidden = store.hiddenMenusForRole("KASIR")
        assertTrue("PEMBELIAN" in kasirHidden)
        assertTrue(AppMenuCatalog.KEY_PENGATURAN in kasirHidden)

        val gudangHidden = store.hiddenMenusForRole("GUDANG")
        assertTrue("PENJUALAN" in gudangHidden)
        assertFalse("PEMBELIAN" in gudangHidden)
    }

    @Test
    fun `queue number hidden in Kasir Cepat mode and shown in Resto Antrian mode`() {
        val tx = ProductTransaction(
            invoiceNumber = "INV-1001",
            queueNumber = "A-007",
            totalAmount = 25000.0,
            paidAmount = 30000.0,
            changeAmount = 5000.0,
            items = listOf(
                TransactionLineItem(
                    productName = "Nasi Goreng",
                    unitPrice = 25000.0,
                    quantity = 1,
                    subtotal = 25000.0
                )
            )
        )

        val kasirCepat = StoreProfile(posMode = "RETAIL", queueEnabled = true)
        assertFalse(ReceiptSharePrinterHelper.shouldShowQueueNumber(tx, kasirCepat))
        val textKasirCepat = ReceiptSharePrinterHelper.buildReceiptText(tx, kasirCepat)
        assertFalse(textKasirCepat.contains("Antrian"))

        val restoAntrian = StoreProfile(posMode = "RESTO_ANTRIAN", queueEnabled = true)
        assertTrue(ReceiptSharePrinterHelper.shouldShowQueueNumber(tx, restoAntrian))
        val textResto = ReceiptSharePrinterHelper.buildReceiptText(tx, restoAntrian)
        assertTrue(textResto.contains("Antrian  : A-007"))
    }

    @Test
    fun `receipt generates non-empty png image file`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tx = ProductTransaction(
            invoiceNumber = "INV-IMG-01",
            queueNumber = "B-012",
            totalAmount = 18000.0,
            paidAmount = 20000.0,
            changeAmount = 2000.0,
            items = listOf(
                TransactionLineItem(
                    productName = "Kopi Susu Gula Aren",
                    unitPrice = 18000.0,
                    quantity = 1,
                    subtotal = 18000.0
                )
            )
        )
        val store = StoreProfile(storeName = "KasirKu Bistro", posMode = "RESTO_ANTRIAN")

        val imgFile = ReceiptSharePrinterHelper.generateReceiptImageFile(context, tx, store)
        assertTrue(imgFile.exists())
        assertTrue(imgFile.length() > 100L)
        assertTrue(imgFile.name.endsWith(".png"))
    }

    @Test
    fun `shared receipt layout includes queue block height only in Resto Antrian mode`() {
        val tx = ProductTransaction(
            invoiceNumber = "INV-PDF-01",
            queueNumber = "B-012",
            totalAmount = 18000.0,
            paidAmount = 20000.0,
            changeAmount = 2000.0,
            items = listOf(
                TransactionLineItem(
                    productName = "Kopi Susu Gula Aren",
                    unitPrice = 18000.0,
                    quantity = 1,
                    subtotal = 18000.0
                )
            )
        )
        val kasirCepat = StoreProfile(storeName = "KasirKu Bistro", posMode = "RETAIL")
        val restoAntrian = StoreProfile(storeName = "KasirKu Bistro", posMode = "RESTO_ANTRIAN")

        val hKasirCepat = ReceiptSharePrinterHelper.measureReceiptHeight(tx, kasirCepat)
        val hResto = ReceiptSharePrinterHelper.measureReceiptHeight(tx, restoAntrian)
        assertTrue(hKasirCepat > 200f)
        assertTrue(hResto > hKasirCepat)
    }

    @Test
    fun `device info collects device type and android os`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val deviceId = DeviceInfoHelper.getOrCreateDeviceId(context)
        assertTrue(deviceId.startsWith("dev_"))
        assertEquals(deviceId, DeviceInfoHelper.getOrCreateDeviceId(context))

        val info = DeviceInfoHelper.collectDeviceInfo(context)
        assertTrue(info.deviceType in listOf("Handphone", "Tablet"))
        assertEquals("Android", info.osName)
        assertTrue(info.osVersion.startsWith("Android"))
        assertTrue(info.sdkInt >= 1L)
    }
}
