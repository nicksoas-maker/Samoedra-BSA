package com.samoedra.bisa.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction

data class CartLine(
    val productId: Long,
    val quantity: Double,
    val unitPrice: Long,
    val discount: Long = 0
)

data class SaleResult(val saleId: Long, val total: Long, val change: Long, val receivable: Long)

@Dao
abstract class TransactionDao {
    @Query("SELECT * FROM products WHERE id = :id AND archived = 0 LIMIT 1")
    abstract suspend fun product(id: Long): Product?

    @Insert
    abstract suspend fun insertSale(sale: Sale): Long

    @Insert
    abstract suspend fun insertSaleItems(items: List<SaleItem>)

    @Insert
    abstract suspend fun insertPayment(payment: Payment): Long

    @Insert
    abstract suspend fun insertMovement(movement: StockMovement): Long

    @Insert
    abstract suspend fun insertDebt(debt: Debt): Long

    @Insert
    abstract suspend fun insertAudit(log: AuditLog): Long

    @Insert
    abstract suspend fun insertRefund(refund: SaleRefund): Long

    @Insert
    abstract suspend fun insertCashMovement(movement: CashMovement): Long

    @Query("SELECT * FROM payments WHERE saleId = :saleId ORDER BY id")
    abstract suspend fun salePayments(saleId: Long): List<Payment>

    @Query("SELECT * FROM debts WHERE partyType = 'CUSTOMER' AND referenceType = 'SALE' AND referenceId = :saleId")
    abstract suspend fun saleDebts(saleId: Long): List<Debt>

    @Query("SELECT * FROM debt_payments WHERE debtId = :debtId ORDER BY id")
    abstract suspend fun debtPayments(debtId: Long): List<DebtPayment>

    @Query("UPDATE debts SET remainingAmount = 0 WHERE id = :debtId")
    abstract suspend fun closeDebt(debtId: Long): Int

    @Query("SELECT * FROM sale_refunds WHERE id = :refundId LIMIT 1")
    abstract suspend fun refund(refundId: Long): SaleRefund?

    @Query("UPDATE sale_refunds SET status = 'DIKEMBALIKAN' WHERE id = :refundId AND status = 'PERLU_DIKEMBALIKAN'")
    abstract suspend fun markRefundPaid(refundId: Long): Int

    @Query("UPDATE products SET stock = stock - :quantity, updatedAt = :now WHERE id = :productId AND stock >= :quantity")
    abstract suspend fun decreaseStock(productId: Long, quantity: Double, now: Long): Int

    @Query("UPDATE products SET stock = stock + :quantity, updatedAt = :now WHERE id = :productId")
    abstract suspend fun increaseStock(productId: Long, quantity: Double, now: Long): Int

    @Query("SELECT * FROM sales WHERE id = :id LIMIT 1")
    abstract suspend fun sale(id: Long): Sale?

    @Query("SELECT * FROM sale_items WHERE saleId = :saleId")
    abstract suspend fun saleItems(saleId: Long): List<SaleItem>

    @Query("UPDATE sales SET status = 'DIBATALKAN', cancelledAt = :now, cancelReason = :reason WHERE id = :saleId AND status != 'DIBATALKAN'")
    abstract suspend fun markCancelled(saleId: Long, now: Long, reason: String): Int

    @Transaction
    open suspend fun checkout(
        code: String,
        customerId: Long?,
        lines: List<CartLine>,
        discount: Long,
        paid: Long,
        method: String
    ): SaleResult {
        require(lines.isNotEmpty()) { "Keranjang masih kosong." }
        require(discount >= 0 && paid >= 0) { "Nilai pembayaran tidak valid." }
        require(method.isNotBlank()) { "Metode pembayaran wajib diisi." }
        val now = System.currentTimeMillis()
        val groupedQty = lines.groupBy { it.productId }.mapValues { (_, rows) -> rows.sumOf { it.quantity } }
        val productCache = groupedQty.mapValues { (id, qty) ->
            val p = product(id) ?: error("Produk tidak ditemukan.")
            require(p.stock >= qty) { "Stok ${p.name} tidak mencukupi." }
            p
        }
        val snapshots = lines.map { line ->
            require(line.quantity > 0 && line.unitPrice >= 0 && line.discount >= 0) { "Detail barang tidak valid." }
            val p = productCache.getValue(line.productId)
            Triple(line, p, BusinessRules.lineTotal(line.quantity, line.unitPrice, line.discount))
        }
        val subtotal = snapshots.fold(0L) { sum, row -> BusinessRules.checkedAdd(sum, row.third) }
        val total = BusinessRules.saleTotal(subtotal, discount)
        require(total > 0) { "Total transaksi harus lebih dari nol." }
        require(paid <= total || method.equals("TUNAI", ignoreCase = true)) { "Pembayaran melebihi tagihan." }
        require(paid >= total || customerId != null) { "Pilih pelanggan untuk transaksi kredit atau pembayaran sebagian." }
        val actualPaid = minOf(paid, total)
        val saleId = insertSale(Sale(
            code = code, customerId = customerId, subtotal = subtotal,
            discount = discount, total = total, paid = actualPaid,
            status = if (actualPaid >= total) "LUNAS" else "KREDIT"
        ))
        insertSaleItems(snapshots.map { (line, p, lineTotal) ->
            SaleItem(saleId = saleId, productId = p.id, productNameSnapshot = p.name,
                unitPriceSnapshot = line.unitPrice, costPriceSnapshot = p.costPrice,
                quantity = line.quantity, lineTotal = lineTotal)
        })
        groupedQty.forEach { (productId, quantity) ->
            val p = productCache.getValue(productId)
            check(decreaseStock(p.id, quantity, now) == 1) { "Stok berubah. Transaksi dibatalkan." }
            insertMovement(StockMovement(productId = p.id, movementType = "PENJUALAN",
                quantityDelta = -quantity, referenceType = "SALE", referenceId = saleId, reason = null))
        }
        if (actualPaid > 0) {
            insertPayment(Payment(saleId = saleId, amount = actualPaid, method = method, paidAt = now))
            if (method.equals("TUNAI", ignoreCase = true)) {
                insertCashMovement(CashMovement(direction = "MASUK", amount = actualPaid,
                    source = "PENJUALAN", referenceId = saleId, method = method, createdAt = now))
            }
        }
        val receivable = total - actualPaid
        if (receivable > 0) insertDebt(Debt(partyType = "CUSTOMER", partyId = requireNotNull(customerId),
            referenceType = "SALE", referenceId = saleId, originalAmount = receivable, remainingAmount = receivable))
        return SaleResult(saleId, total, if (method.equals("TUNAI", ignoreCase = true)) maxOf(0, paid - total) else 0, receivable)
    }

    @Transaction
    open suspend fun cancelSale(saleId: Long, reason: String) {
        require(reason.isNotBlank()) { "Alasan pembatalan wajib diisi." }
        val s = sale(saleId) ?: error("Transaksi tidak ditemukan.")
        check(s.status != "DIBATALKAN") { "Transaksi sudah dibatalkan." }
        val now = System.currentTimeMillis()
        saleItems(saleId).forEach { item ->
            check(increaseStock(item.productId, item.quantity, now) == 1)
            insertMovement(StockMovement(productId = item.productId, movementType = "PEMBATALAN_PENJUALAN",
                quantityDelta = item.quantity, referenceType = "SALE", referenceId = saleId, reason = reason))
        }
        // Record refund obligations for checkout payments and later receivable settlements.
        // Keep original payment rows immutable for audit/history.
        val checkoutPayments = salePayments(saleId)
        val debts = saleDebts(saleId)
        val collectedDebtPayments = debts.flatMap { debtPayments(it.id) }
        require(checkoutPayments.all { it.amount > 0 } && collectedDebtPayments.all { it.amount > 0 }) {
            "Data pembayaran penjualan tidak valid."
        }
        debts.forEach { debt ->
            require(debt.remainingAmount in 0..debt.originalAmount) { "Saldo piutang tidak valid." }
        }
        val settlement = cancellationAmounts(
            salePayments = checkoutPayments.map { it.amount },
            debtPayments = collectedDebtPayments.map { it.amount },
            openReceivables = debts.map { it.remainingAmount }
        )
        checkoutPayments.forEach { payment ->
            insertRefund(SaleRefund(saleId = saleId, sourceType = "SALE_PAYMENT",
                sourceId = payment.id, amount = payment.amount, method = payment.method, createdAt = now))
        }
        collectedDebtPayments.forEach { payment ->
            insertRefund(SaleRefund(saleId = saleId, sourceType = "DEBT_PAYMENT",
                sourceId = payment.id, amount = payment.amount, method = payment.method, createdAt = now))
        }
        debts.forEach { debt ->
            check(closeDebt(debt.id) == 1) { "Piutang gagal ditutup saat pembatalan." }
        }
        check(markCancelled(saleId, now, reason) == 1)
        insertAudit(AuditLog(entityType = "SALE", entityId = saleId, action = "CANCEL",
            reason = reason, payload = "Stok dikembalikan; piutang dibatalkan=${settlement.receivableCancelled}; kewajiban pengembalian dana=${settlement.refundDue}"))
    }
    @Transaction
    open suspend fun completeRefund(refundId: Long) {
        val item = refund(refundId) ?: error("Data refund tidak ditemukan.")
        check(item.status == "PERLU_DIKEMBALIKAN") { "Refund sudah diselesaikan." }
        check(markRefundPaid(refundId) == 1) { "Status refund gagal diperbarui." }
        if (item.method.equals("TUNAI", ignoreCase = true)) {
            insertCashMovement(CashMovement(direction = "KELUAR", amount = item.amount,
                source = "PENGEMBALIAN_PEMBATALAN_PENJUALAN", referenceId = item.saleId,
                method = item.method))
        }
        insertAudit(AuditLog(entityType = "SALE_REFUND", entityId = refundId, action = "REFUND_PAID",
            reason = null, payload = "Pengembalian dana=" + item.amount + "; metode=" + item.method))
    }
}
