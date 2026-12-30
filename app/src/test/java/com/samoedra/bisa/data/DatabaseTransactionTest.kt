package com.samoedra.bisa.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DatabaseTransactionTest {
    private lateinit var db: BisaDatabase

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, BisaDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() { db.close() }

    private suspend fun product(stock: Double = 10.0): Long =
        db.productDao().insert(Product(name = "Produk uji", costPrice = 50, sellPrice = 100, stock = stock))

    private fun cashRows(): List<Pair<String, Long>> {
        val cursor = db.openHelper.readableDatabase.query("SELECT direction, amount FROM cash_movements ORDER BY id")
        return cursor.use { buildList { while (it.moveToNext()) add(it.getString(0) to it.getLong(1)) } }
    }

    @Test fun cashSaleRecordsCashIn() = runBlocking {
        val productId = product()
        val result = db.transactionDao().checkout("SALE-1", null, listOf(CartLine(productId, 2.0, 100)), 0, 200, "TUNAI")
        assertEquals(listOf("MASUK" to 200L), cashRows())
        assertEquals(200L, result.total)
    }

    @Test fun purchaseRecordsPaidAmountAndSupplierDebt() = runBlocking {
        val productId = product(0.0)
        val supplierId = db.partyDao().addSupplier(Supplier(name = "Supplier Uji"))
        val purchaseId = db.operationsDao().receivePurchase(supplierId, listOf(PurchaseLine(productId, 2.0, 50)), paidAmount = 40, method = "TUNAI")
        assertEquals(listOf("KELUAR" to 40L), cashRows())
        val cursor = db.openHelper.readableDatabase.query("SELECT paid, total FROM purchases WHERE id = " + purchaseId)
        cursor.use { assertTrue(it.moveToFirst()); assertEquals(40L, it.getLong(0)); assertEquals(100L, it.getLong(1)) }
        val debtCursor = db.openHelper.readableDatabase.query("SELECT partyType, remainingAmount FROM debts WHERE referenceType='PURCHASE' AND referenceId=" + purchaseId)
        debtCursor.use { assertTrue(it.moveToFirst()); assertEquals("SUPPLIER", it.getString(0)); assertEquals(60L, it.getLong(1)) }
    }

    @Test fun cancellationRestoresStockClosesReceivableAndRecordsRefund() = runBlocking {
        val productId = product(8.0)
        val customerId = db.partyDao().addCustomer(Customer(name = "Pelanggan Uji"))
        val result = db.transactionDao().checkout("SALE-2", customerId, listOf(CartLine(productId, 2.0, 100)), 0, 40, "TUNAI")
        assertEquals(6.0, db.productDao().find(productId)!!.stock, 0.001)
        val debtIdCursor = db.openHelper.readableDatabase.query("SELECT id FROM debts WHERE referenceId=" + result.saleId)
        val debtId = debtIdCursor.use { assertTrue(it.moveToFirst()); it.getLong(0) }
        db.operationsDao().recordDebtPayment(debtId, 20, "TUNAI")
        db.transactionDao().cancelSale(result.saleId, "Uji pembatalan")
        assertEquals(8.0, db.productDao().find(productId)!!.stock, 0.001)
        assertEquals(listOf("MASUK" to 40L, "MASUK" to 20L, "KELUAR" to 40L, "KELUAR" to 20L), cashRows())
        val debtCursor = db.openHelper.readableDatabase.query("SELECT remainingAmount FROM debts WHERE referenceId=" + result.saleId)
        debtCursor.use { assertTrue(it.moveToFirst()); assertEquals(0L, it.getLong(0)) }
        val refundCursor = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM sale_refunds WHERE saleId=" + result.saleId)
        refundCursor.use { assertTrue(it.moveToFirst()); assertEquals(2, it.getInt(0)) }
    }

    @Test fun debtPaymentCashDirectionComesFromPartyType() = runBlocking {
        val customerId = db.partyDao().addCustomer(Customer(name = "Customer"))
        val supplierId = db.partyDao().addSupplier(Supplier(name = "Supplier"))
        val customerDebt = db.operationsDao().insertDebt(Debt("CUSTOMER", customerId, "MANUAL", 1, 100, 100))
        val supplierDebt = db.operationsDao().insertDebt(Debt("SUPPLIER", supplierId, "MANUAL", 2, 100, 100))
        db.operationsDao().recordDebtPayment(customerDebt, 30, "TUNAI")
        db.operationsDao().recordDebtPayment(supplierDebt, 40, "TUNAI")
        assertEquals(listOf("MASUK" to 30L, "KELUAR" to 40L), cashRows())
    }

    @Test fun unpaidPurchaseWithoutSupplierIsRejected() = runBlocking {
        val productId = product(0.0)
        try {
            db.operationsDao().receivePurchase(null, listOf(PurchaseLine(productId, 1.0, 100)), paidAmount = 0)
            fail("Pembelian belum lunas tanpa supplier seharusnya ditolak.")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("Supplier wajib dipilih"))
        }
        val count = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM purchases")
        count.use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
    }
}
