package com.samoedra.bisa.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class DebtRow(
    val id: Long,
    val partyType: String,
    val partyId: Long,
    val referenceType: String,
    val referenceId: Long,
    val originalAmount: Long,
    val remainingAmount: Long,
    val createdAt: Long
)

data class DashboardTotals(
    val salesToday: Long,
    val expenseToday: Long,
    val transactionCount: Int,
    val lowStockCount: Int
)

@Dao
abstract class OperationsDao {
    @Insert
    abstract suspend fun insertPurchase(purchase: Purchase): Long
    @Insert
    abstract suspend fun insertPurchaseItems(items: List<PurchaseItem>)
    @Insert
    abstract suspend fun insertStockMovement(movement: StockMovement): Long
    @Insert
    abstract suspend fun insertAuditLog(log: AuditLog): Long
    @Insert
    abstract suspend fun insertCashMovement(movement: CashMovement): Long
    @Query("SELECT EXISTS(SELECT 1 FROM suppliers WHERE id = :id)")
    abstract suspend fun supplierExists(id: Long): Boolean

    @Query("SELECT * FROM products WHERE id = :id AND archived = 0 LIMIT 1")
    abstract suspend fun getProduct(id: Long): Product?
    @Query("UPDATE products SET stock = stock + :qty, costPrice = :cost, updatedAt = :now WHERE id = :id")
    abstract suspend fun addStock(id: Long, qty: Double, cost: Long, now: Long): Int

    @Transaction
    open suspend fun receivePurchase(supplierId: Long?, lines: List<PurchaseLine>, paidAmount: Long = 0L, method: String = "TUNAI", note: String? = null): Long {
        require(lines.isNotEmpty()) { "Belum ada barang pembelian." }
        require(method.isNotBlank()) { "Metode pembayaran wajib diisi." }
        require(lines.all { it.quantity > 0 && it.quantity.isFinite() && it.unitCost >= 0 }) { "Jumlah atau harga modal tidak valid." }
        val products = lines.map { line ->
            val product = getProduct(line.productId) ?: error("Produk pembelian tidak ditemukan.")
            line to product
        }
        val total = lines.fold(0L) { sum, line -> BusinessRules.checkedAdd(sum, (line.quantity * line.unitCost).toLong()) }
        require(paidAmount in 0L..total) { "Jumlah dibayar tidak valid." }
        val remaining = total - paidAmount
        if (remaining > 0L) require(supplierId != null) { "Supplier wajib dipilih jika pembelian belum lunas." }
        if (supplierId != null) require(supplierExists(supplierId)) { "Supplier tidak ditemukan." }
        val id = insertPurchase(Purchase(supplierId = supplierId, total = total, paid = paidAmount))
        insertPurchaseItems(lines.map { PurchaseItem(purchaseId = id, productId = it.productId, quantity = it.quantity, unitCost = it.unitCost) })
        val now = System.currentTimeMillis()
        products.forEach { (line, product) ->
            check(addStock(product.id, line.quantity, line.unitCost, now) == 1)
            insertStockMovement(StockMovement(productId = product.id, movementType = "PEMBELIAN",
                quantityDelta = line.quantity, referenceType = "PURCHASE", referenceId = id, reason = note))
        }
        if (paidAmount > 0L && method.equals("TUNAI", ignoreCase = true)) {
            insertCashMovement(CashMovement(direction = "KELUAR", amount = paidAmount,
                source = "PEMBAYARAN_PEMBELIAN", referenceId = id, method = method, createdAt = now))
        }
        if (remaining > 0L) {
            insertDebt(Debt(partyType = "SUPPLIER", partyId = requireNotNull(supplierId),
                referenceType = "PURCHASE", referenceId = id, originalAmount = remaining,
                remainingAmount = remaining, createdAt = now))
        }
        insertAuditLog(AuditLog(entityType = "PURCHASE", entityId = id, action = "RECEIVE",
            reason = note, payload = "Penerimaan pembelian; total=$total; dibayar=$paidAmount; sisa=$remaining"))
        return id
    }

    @Query("SELECT * FROM debts WHERE remainingAmount > 0 ORDER BY createdAt")
    abstract fun observeOpenDebts(): Flow<List<Debt>>

    @Query("SELECT * FROM debts WHERE id = :id LIMIT 1")
    abstract suspend fun getDebt(id: Long): Debt?
    @Insert
    abstract suspend fun insertDebtPayment(payment: DebtPayment): Long
    @Insert
    abstract suspend fun insertDebt(debt: Debt): Long
    @Query("UPDATE debts SET remainingAmount = remainingAmount - :amount WHERE id = :id AND remainingAmount >= :amount")
    abstract suspend fun reduceDebt(id: Long, amount: Long): Int

    @Query("""
        UPDATE sales SET paid = paid + :amount,
        status = CASE WHEN paid + :amount >= total THEN 'LUNAS' ELSE 'KREDIT' END
        WHERE id = :saleId AND status != 'DIBATALKAN' AND paid + :amount <= total
    """)
    abstract suspend fun addSalePayment(saleId: Long, amount: Long): Int

    @Transaction
    open suspend fun recordDebtPayment(debtId: Long, amount: Long, method: String): Long {
        require(amount > 0) { "Nominal pembayaran harus lebih dari nol." }
        require(method == "TUNAI" || method == "TRANSFER") { "Metode pembayaran harus TUNAI atau TRANSFER." }
        val debt = getDebt(debtId) ?: error("Utang/piutang tidak ditemukan.")
        require(debt.partyType == "CUSTOMER" || debt.partyType == "SUPPLIER") { "Jenis pihak utang/piutang tidak dikenal." }
        require(debt.remainingAmount >= amount) { "Pembayaran melebihi sisa tagihan." }
        check(reduceDebt(debtId, amount) == 1) { "Saldo tagihan berubah. Coba ulangi." }
        if (debt.partyType == "CUSTOMER" && debt.referenceType == "SALE") {
            check(addSalePayment(debt.referenceId, amount) == 1) { "Status penjualan tidak dapat diperbarui; pembayaran dibatalkan." }
        }
        val paymentId = insertDebtPayment(DebtPayment(debtId = debtId, amount = amount, method = method))
        if (method.equals("TUNAI", ignoreCase = true)) {
            val direction = if (debt.partyType == "CUSTOMER") "MASUK" else "KELUAR"
            insertCashMovement(CashMovement(direction = direction, amount = amount,
                source = if (debt.partyType == "CUSTOMER") "CICILAN_PIUTANG" else "CICILAN_UTANG",
                referenceId = debtId, method = method))
        }
        insertAuditLog(AuditLog(entityType = "DEBT", entityId = debtId, action = "PAYMENT",
            reason = null, payload = "Pembayaran=$amount; pihak=" + debt.partyType + "; metode=$method"))
        return paymentId
    }

    @Query("""
        SELECT
          COALESCE((SELECT SUM(total) FROM sales WHERE status != 'DIBATALKAN' AND createdAt >= :start AND createdAt < :end), 0) AS salesToday,
          COALESCE((SELECT SUM(amount) FROM expenses WHERE createdAt >= :start AND createdAt < :end), 0) AS expenseToday,
          (SELECT COUNT(*) FROM sales WHERE status != 'DIBATALKAN' AND createdAt >= :start AND createdAt < :end) AS transactionCount,
          (SELECT COUNT(*) FROM products WHERE archived = 0 AND stock <= minimumStock) AS lowStockCount
    """)
    abstract fun observeDashboard(start: Long, end: Long): Flow<DashboardTotals>
}

data class PurchaseLine(val productId: Long, val quantity: Double, val unitCost: Long)
