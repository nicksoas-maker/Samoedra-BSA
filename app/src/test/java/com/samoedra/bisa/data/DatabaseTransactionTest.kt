package com.samoedra.bisa.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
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
        db = Room.inMemoryDatabaseBuilder(context, BisaDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() { db.close() }

    private suspend fun product(stock: Double = 10.0): Long =
        db.productDao().insert(Product(name = "Produk uji", costPrice = 50, sellPrice = 100, stock = stock))

    private fun cashRows(): List<Pair<String, Long>> {
        val cursor = db.openHelper.readableDatabase.query("SELECT direction, amount FROM cash_movements ORDER BY id")
        return cursor.use { buildList { while (it.moveToNext()) add(it.getString(0) to it.getLong(1)) } }
    }

    @Test fun legacyDatabaseImportPreservesProductsDebtPaymentsAndCashDirection() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val oldFile = context.getDatabasePath("samoedra_bisa.db")
        oldFile.parentFile?.mkdirs()
        context.deleteDatabase("samoedra_bisa.db")
        val legacy = SQLiteDatabase.openOrCreateDatabase(oldFile, null)
        try {
            legacy.execSQL("CREATE TABLE products (id INTEGER PRIMARY KEY, name TEXT, categoryId INTEGER, barcode TEXT, unit TEXT, buyPrice INTEGER, sellPrice INTEGER, stock REAL, minStock REAL, isActive INTEGER, updatedAt INTEGER)")
            legacy.execSQL("INSERT INTO products VALUES (7,'Produk Lama',NULL,NULL,'pcs',55,90,12,2,1,1234)")
            legacy.execSQL("CREATE TABLE debts (id INTEGER PRIMARY KEY, partyType TEXT, partyId INTEGER, amount INTEGER, dueAt INTEGER, note TEXT)")
            legacy.execSQL("INSERT INTO debts VALUES (8,'RECEIVABLE',9,100,4567,'Catatan utang lama')")
            legacy.execSQL("CREATE TABLE debt_payments (id INTEGER PRIMARY KEY, debtId INTEGER, amount INTEGER, paidAt INTEGER)")
            legacy.execSQL("INSERT INTO debt_payments VALUES (11,8,30,2000)")
            legacy.execSQL("CREATE TABLE cash_movements (id INTEGER PRIMARY KEY, direction TEXT, amount INTEGER, source TEXT, referenceId INTEGER, createdAt INTEGER)")
            legacy.execSQL("INSERT INTO cash_movements VALUES (12,'IN',30,'PEMBAYARAN_TAGIHAN',8,2000)")
        } finally {
            legacy.close()
        }

        LegacyDatabaseMigrator.importIfNeeded(context, db)
        val importedProduct = db.productDao().find(7)!!
        assertEquals(55L, importedProduct.costPrice)
        assertEquals(12.0, importedProduct.stock, 0.001)
        val debt = db.operationsDao().getDebt(8)!!
        assertEquals("CUSTOMER", debt.partyType)
        assertEquals(100L, debt.originalAmount)
        assertEquals(70L, debt.remainingAmount)
        assertEquals(4567L, debt.dueAt)
        assertEquals("Catatan utang lama", debt.note)
        assertTrue("Tanggal utang lama yang tidak memiliki createdAt harus diberi waktu migrasi yang valid.", debt.createdAt > 0L)
        assertEquals(listOf("MASUK" to 30L), cashRows())
        LegacyDatabaseMigrator.importIfNeeded(context, db)
        val productCount = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM products")
        productCount.use { assertTrue(it.moveToFirst()); assertEquals(1, it.getInt(0)) }
        val paymentCount = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM debt_payments")
        paymentCount.use { assertTrue(it.moveToFirst()); assertEquals(1, it.getInt(0)) }
        context.deleteDatabase("samoedra_bisa.db")
        Unit
    }

    @Test fun cashSaleRecordsCashIn() = runBlocking {
        val id = product()
        val sale = db.transactionDao().checkout("SALE-1", null, listOf(CartLine(id, 2.0, 100)), 0, 200, "TUNAI")
        assertEquals(200L, sale.total)
        assertEquals(listOf("MASUK" to 200L), cashRows())
    }

    @Test fun finalCustomerInstallmentMarksSalePaidAndLunas() = runBlocking {
        val id = product()
        val customer = db.partyDao().addCustomer(Customer(name = "Customer lunas"))
        val sale = db.transactionDao().checkout("LUNAS", customer, listOf(CartLine(id, 1.0, 100)), 0, 40, "TRANSFER")
        val c = db.openHelper.readableDatabase.query("SELECT id FROM debts WHERE referenceId=?", arrayOf(sale.saleId))
        val debt = c.use { assertTrue(it.moveToFirst()); it.getLong(0) }
        db.operationsDao().recordDebtPayment(debt, 60, "TRANSFER")
        val updated = db.transactionDao().sale(sale.saleId)!!
        assertEquals(100L, updated.paid)
        assertEquals("LUNAS", updated.status)
        assertTrue(cashRows().isEmpty())
    }

    @Test fun nonCashSaleAndCancellationDoNotChangeCashLedger() = runBlocking {
        val id = product()
        val sale = db.transactionDao().checkout("SALE-NONCASH", null, listOf(CartLine(id, 1.0, 100)), 0, 100, "TRANSFER")
        db.transactionDao().cancelSale(sale.saleId, "Batal transfer")
        assertTrue(cashRows().isEmpty())
        val c = db.openHelper.readableDatabase.query("SELECT status FROM sale_refunds WHERE saleId=?", arrayOf(sale.saleId))
        c.use { assertTrue(it.moveToFirst()); assertEquals("PERLU_DIKEMBALIKAN", it.getString(0)) }
    }

    @Test fun nonCashPurchaseDoesNotChangeCashLedger() = runBlocking {
        val id = product(0.0)
        db.operationsDao().receivePurchase(null, listOf(PurchaseLine(id, 1.0, 100)), 100, "TRANSFER")
        assertTrue(cashRows().isEmpty())
    }

    @Test fun recordExpenseWritesExpenseAndCashOutAtomically() = runBlocking {
        db.financeDao().recordExpense("Biaya kirim", "Operasional", 25_000, "TUNAI")
        assertEquals(listOf("KELUAR" to 25_000L), cashRows())
        val c = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM expenses")
        c.use { assertTrue(it.moveToFirst()); assertEquals(1, it.getInt(0)) }
    }

    @Test fun purchaseRecordsPaidAmountAndSupplierDebt() = runBlocking {
        val id = product(0.0)
        val supplier = db.partyDao().addSupplier(Supplier(name = "Supplier Uji"))
        val purchase = db.operationsDao().receivePurchase(supplier, listOf(PurchaseLine(id, 2.0, 50)), 40, "TUNAI")
        assertEquals(listOf("KELUAR" to 40L), cashRows())
        val p = db.openHelper.readableDatabase.query("SELECT paid,total FROM purchases WHERE id=?", arrayOf(purchase))
        p.use { assertTrue(it.moveToFirst()); assertEquals(40L, it.getLong(0)); assertEquals(100L, it.getLong(1)) }
        val d = db.openHelper.readableDatabase.query("SELECT partyType,remainingAmount FROM debts WHERE referenceId=?", arrayOf(purchase))
        d.use { assertTrue(it.moveToFirst()); assertEquals("SUPPLIER", it.getString(0)); assertEquals(60L, it.getLong(1)) }
    }

    @Test fun fullyPaidPurchaseCreatesNoSupplierDebt() = runBlocking {
        val id = product(0.0)
        val purchase = db.operationsDao().receivePurchase(null, listOf(PurchaseLine(id, 2.0, 50)), 100, "TUNAI")
        val c = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM debts WHERE referenceId=?", arrayOf(purchase))
        c.use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
        assertEquals(listOf("KELUAR" to 100L), cashRows())
    }

    @Test fun purchaseOverpaymentIsRejectedWithoutMutation() = runBlocking {
        val id = product(0.0)
        try {
            db.operationsDao().receivePurchase(null, listOf(PurchaseLine(id, 1.0, 100)), 101)
            fail("Pembayaran pembelian berlebih harus ditolak.")
        } catch (e: IllegalArgumentException) { assertTrue(e.message!!.contains("Jumlah dibayar tidak valid")) }
        assertEquals(0.0, db.productDao().find(id)!!.stock, 0.001)
        val c = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM purchases")
        c.use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
    }

    @Test fun cancellationCreatesPendingRefundClosesReceivableAndRestoresStock() = runBlocking {
        val id = product(8.0)
        val customer = db.partyDao().addCustomer(Customer(name = "Pelanggan Uji"))
        val sale = db.transactionDao().checkout("SALE-2", customer, listOf(CartLine(id, 2.0, 100)), 0, 40, "TUNAI")
        val c = db.openHelper.readableDatabase.query("SELECT id FROM debts WHERE referenceId=?", arrayOf(sale.saleId))
        val debt = c.use { assertTrue(it.moveToFirst()); it.getLong(0) }
        db.operationsDao().recordDebtPayment(debt, 20, "TUNAI")
        val before = db.transactionDao().sale(sale.saleId)!!
        assertEquals(60L, before.paid)
        assertEquals("KREDIT", before.status)
        db.transactionDao().cancelSale(sale.saleId, "Uji pembatalan")
        assertEquals(8.0, db.productDao().find(id)!!.stock, 0.001)
        assertEquals(listOf("MASUK" to 40L, "MASUK" to 20L), cashRows())
        val debtCursor = db.openHelper.readableDatabase.query("SELECT remainingAmount FROM debts WHERE id=?", arrayOf(debt))
        debtCursor.use { assertTrue(it.moveToFirst()); assertEquals(0L, it.getLong(0)) }
        val refunds = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM sale_refunds WHERE saleId=?", arrayOf(sale.saleId))
        refunds.use { assertTrue(it.moveToFirst()); assertEquals(2, it.getInt(0)) }
    }

    @Test fun secondCancellationIsRejected() = runBlocking {
        val id = product(5.0)
        val sale = db.transactionDao().checkout("SALE-3", null, listOf(CartLine(id, 2.0, 100)), 0, 200, "TUNAI")
        db.transactionDao().cancelSale(sale.saleId, "Pembatalan pertama")
        try {
            db.transactionDao().cancelSale(sale.saleId, "Pembatalan kedua")
            fail("Pembatalan kedua harus ditolak.")
        } catch (e: IllegalStateException) { assertTrue(e.message!!.contains("sudah dibatalkan")) }
        assertEquals(5.0, db.productDao().find(id)!!.stock, 0.001)
    }

    @Test fun installmentAfterCancellationIsRejected() = runBlocking {
        val id = product()
        val customer = db.partyDao().addCustomer(Customer(name = "Customer"))
        val sale = db.transactionDao().checkout("SALE-4", customer, listOf(CartLine(id, 1.0, 100)), 0, 0, "TUNAI")
        val c = db.openHelper.readableDatabase.query("SELECT id FROM debts WHERE referenceId=?", arrayOf(sale.saleId))
        val debt = c.use { assertTrue(it.moveToFirst()); it.getLong(0) }
        db.transactionDao().cancelSale(sale.saleId, "Batal")
        try {
            db.operationsDao().recordDebtPayment(debt, 10, "TUNAI")
            fail("Cicilan setelah pembatalan harus ditolak.")
        } catch (e: IllegalArgumentException) { assertTrue(e.message!!.contains("melebihi sisa")) }
    }

    @Test fun overpaymentInstallmentIsRejected() = runBlocking {
        val customer = db.partyDao().addCustomer(Customer(name = "Customer"))
        val debt = db.operationsDao().insertDebt(Debt(
            partyType = "CUSTOMER", partyId = customer, referenceType = "MANUAL",
            referenceId = 1, originalAmount = 100, remainingAmount = 100
        ))
        try {
            db.operationsDao().recordDebtPayment(debt, 101, "TUNAI")
            fail("Cicilan berlebih harus ditolak.")
        } catch (e: IllegalArgumentException) { assertTrue(e.message!!.contains("melebihi sisa")) }
    }

    @Test fun debtPaymentDirectionComesFromPartyType() = runBlocking {
        val customer = db.partyDao().addCustomer(Customer(name = "Customer"))
        val supplier = db.partyDao().addSupplier(Supplier(name = "Supplier"))
        val customerDebt = db.operationsDao().insertDebt(Debt(
            partyType = "CUSTOMER", partyId = customer, referenceType = "MANUAL",
            referenceId = 1, originalAmount = 100, remainingAmount = 100
        ))
        val supplierDebt = db.operationsDao().insertDebt(Debt(
            partyType = "SUPPLIER", partyId = supplier, referenceType = "MANUAL",
            referenceId = 2, originalAmount = 100, remainingAmount = 100
        ))
        db.operationsDao().recordDebtPayment(customerDebt, 30, "TUNAI")
        db.operationsDao().recordDebtPayment(supplierDebt, 40, "TUNAI")
        assertEquals(listOf("MASUK" to 30L, "KELUAR" to 40L), cashRows())
    }

    @Test fun unpaidPurchaseWithoutSupplierIsRejected() = runBlocking {
        val id = product(0.0)
        try {
            db.operationsDao().receivePurchase(null, listOf(PurchaseLine(id, 1.0, 100)), 0)
            fail("Pembelian belum lunas tanpa supplier harus ditolak.")
        } catch (e: IllegalArgumentException) { assertTrue(e.message!!.contains("Supplier wajib dipilih")) }
        val c = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM purchases")
        c.use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
    }

    @Test fun rollbackLeavesSaleStockAndCashUnchanged() = runBlocking {
        val id = product(5.0)
        db.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER reject_stock_movement BEFORE INSERT ON stock_movements
            BEGIN SELECT RAISE(ABORT, 'forced stock movement failure'); END
        """.trimIndent())
        try {
            db.transactionDao().checkout("ROLLBACK", null, listOf(CartLine(id, 2.0, 100)), 0, 200, "TUNAI")
            fail("Trigger seharusnya membatalkan transaksi.")
        } catch (e: Exception) { assertTrue(e.message.orEmpty().contains("forced stock movement failure")) }
        assertEquals(5.0, db.productDao().find(id)!!.stock, 0.001)
        val c = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM sales")
        c.use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
        assertTrue(cashRows().isEmpty())
    }

    @Test fun duplicateProductsInCartDeductAggregatedStockOnce() = runBlocking {
        val id = product(5.0)
        db.transactionDao().checkout(
            "DUP", null, listOf(CartLine(id, 2.0, 100), CartLine(id, 1.0, 100)), 0, 300, "TUNAI"
        )
        assertEquals(2.0, db.productDao().find(id)!!.stock, 0.001)
        val c = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM stock_movements WHERE movementType='PENJUALAN'")
        c.use { assertTrue(it.moveToFirst()); assertEquals(1, it.getInt(0)) }
    }

    @Test fun refundCashOutIsRecordedOnlyWhenRefundIsPaid() = runBlocking {
        val id = product()
        val sale = db.transactionDao().checkout("REFUND", null, listOf(CartLine(id, 1.0, 100)), 0, 100, "TUNAI")
        db.transactionDao().cancelSale(sale.saleId, "Batal")
        val c = db.openHelper.readableDatabase.query("SELECT id FROM sale_refunds WHERE saleId=?", arrayOf(sale.saleId))
        val refundId = c.use { assertTrue(it.moveToFirst()); it.getLong(0) }
        assertEquals(listOf("MASUK" to 100L), cashRows())
        db.transactionDao().completeRefund(refundId)
        assertEquals(listOf("MASUK" to 100L, "KELUAR" to 100L), cashRows())
        try {
            db.transactionDao().completeRefund(refundId)
            fail("Refund yang sudah dibayar tidak boleh diproses ulang.")
        } catch (e: IllegalStateException) { assertTrue(e.message!!.contains("sudah diselesaikan")) }
    }
    @Test fun debtPaymentAcceptsTunaiAndTransferOnly() = runBlocking {
        val customer = db.partyDao().addCustomer(Customer(name = "Pelanggan metode"))
        val tunaiDebt = db.operationsDao().insertDebt(Debt(
            partyType = "CUSTOMER", partyId = customer, referenceType = "MANUAL",
            referenceId = 10, originalAmount = 100, remainingAmount = 100
        ))
        val transferDebt = db.operationsDao().insertDebt(Debt(
            partyType = "CUSTOMER", partyId = customer, referenceType = "MANUAL",
            referenceId = 11, originalAmount = 100, remainingAmount = 100
        ))
        db.operationsDao().recordDebtPayment(tunaiDebt, 30, "TUNAI")
        db.operationsDao().recordDebtPayment(transferDebt, 40, "TRANSFER")
        assertEquals(listOf("MASUK" to 30L), cashRows())
        assertEquals(70L, db.operationsDao().getDebt(tunaiDebt)!!.remainingAmount)
        assertEquals(60L, db.operationsDao().getDebt(transferDebt)!!.remainingAmount)
    }

    @Test fun debtPaymentRejectsUnknownMethodWithoutMutation() = runBlocking {
        val customer = db.partyDao().addCustomer(Customer(name = "Pelanggan metode salah"))
        val debtId = db.operationsDao().insertDebt(Debt(
            partyType = "CUSTOMER", partyId = customer, referenceType = "MANUAL",
            referenceId = 12, originalAmount = 100, remainingAmount = 100
        ))
        try {
            db.operationsDao().recordDebtPayment(debtId, 25, "CASH")
            fail("Metode selain TUNAI/TRANSFER harus ditolak.")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("TUNAI atau TRANSFER"))
        }
        assertEquals(100L, db.operationsDao().getDebt(debtId)!!.remainingAmount)
        assertTrue(cashRows().isEmpty())
        val c = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM debt_payments WHERE debtId=?", arrayOf(debtId))
        c.use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
    }

    @Test fun reportTotalsIncludeMoreThanOneHundredRowsAndExcludeCancelledSales() = runBlocking {
        repeat(105) { index ->
            db.transactionDao().insertSale(Sale(
                code = "LAPORAN-$index", subtotal = 100, discount = 0, total = 100,
                paid = 100, status = if (index == 0) "DIBATALKAN" else "LUNAS"
            ))
            db.operationsDao().insertPurchase(Purchase(
                supplierId = null, total = 50, paid = 50
            ))
        }
        val supplier = db.partyDao().addSupplier(Supplier(name = "Supplier laporan"))
        val customer = db.partyDao().addCustomer(Customer(name = "Pelanggan laporan"))
        db.operationsDao().insertDebt(Debt(
            partyType = "SUPPLIER", partyId = supplier, referenceType = "MANUAL",
            referenceId = 201, originalAmount = 900, remainingAmount = 375
        ))
        db.operationsDao().insertDebt(Debt(
            partyType = "CUSTOMER", partyId = customer, referenceType = "MANUAL",
            referenceId = 202, originalAmount = 500, remainingAmount = 125
        ))

        val totals = db.referenceDao().observeReportTotals().first()
        assertEquals(104, totals.salesCount)
        assertEquals(10_400L, totals.salesTotal)
        assertEquals(105, totals.purchaseCount)
        assertEquals(5_250L, totals.purchaseTotal)
        // Keep supplier payables and customer receivables independently verified.
        assertEquals(375L, totals.openSupplierDebtTotal)
        assertEquals(125L, totals.openCustomerReceivableTotal)
    }

}
