package com.samoedra.bisa.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import kotlin.math.roundToLong

data class SaleDraftLine(
    val productId: Long,
    val productName: String,
    val qty: Double,
    val unitPrice: Long
)

@Dao
abstract class SalesDao {
    @Query("SELECT stock FROM products WHERE id = :productId AND isActive = 1")
    abstract suspend fun stockFor(productId: Long): Double?

    @Query("UPDATE products SET stock = stock - :qty, updatedAt = :now WHERE id = :productId AND isActive = 1 AND stock >= :qty")
    abstract suspend fun decrementStock(productId: Long, qty: Double, now: Long): Int

    @Insert
    abstract suspend fun insertSale(sale: Sale): Long

    @Insert
    abstract suspend fun insertSaleItems(items: List<SaleItem>)

    @Insert
    abstract suspend fun insertPayment(payment: Payment)

    @Insert
    abstract suspend fun insertMovement(movement: StockMovement)

    @Insert
    abstract suspend fun insertAudit(log: AuditLog)

    @Insert
    abstract suspend fun insertDebt(debt: Debt): Long

    @Transaction
    open suspend fun completeCashSale(lines: List<SaleDraftLine>, paid: Long, customerId: Long? = null, paymentMethod: String = "TUNAI"): Long {
        require(lines.isNotEmpty()) { "Keranjang masih kosong." }
        require(lines.all { it.qty > 0.0 && it.unitPrice >= 0L && it.productId > 0L }) { "Qty atau harga tidak valid." }
        val grouped = lines.groupBy { it.productId }.mapValues { (_, rows) -> rows.sumOf { it.qty } }
        val total = lines.sumOf { (it.qty * it.unitPrice.toDouble()).roundToLong() }
        require(total > 0L && paid in 0L..total) { "Nominal pembayaran tidak valid." }
        grouped.forEach { (id, qty) ->
            val available = stockFor(id) ?: error("Produk tidak ditemukan atau nonaktif: $id")
            require(available >= qty) { "Stok tidak cukup untuk produk ID $id." }
        }
        require(paid == total || customerId != null) { "Penjualan kredit wajib memilih pelanggan." }
        val saleId = insertSale(Sale(customerId = customerId, total = total, paid = paid, status = if (paid == total) "COMPLETED" else "PARTIAL"))
        insertSaleItems(lines.map { line ->
            SaleItem(saleId = saleId, productId = line.productId, productName = line.productName, qty = line.qty,
                unitPrice = line.unitPrice, lineTotal = (line.qty * line.unitPrice.toDouble()).roundToLong())
        })
        if (paid > 0L) insertPayment(Payment(saleId = saleId, amount = paid, method = paymentMethod))
        val outstanding = total - paid
        if (outstanding > 0L) {
            insertDebt(Debt(partyType = "RECEIVABLE", partyId = customerId!!, amount = outstanding,
                note = "Penjualan kredit #$saleId"))
        }
        val now = System.currentTimeMillis()
        grouped.forEach { (id, qty) ->
            check(decrementStock(id, qty, now) == 1) { "Stok berubah saat transaksi. Silakan ulangi." }
            insertMovement(StockMovement(productId = id, qtyDelta = -qty, reason = "PENJUALAN", referenceId = saleId, createdAt = now))
        }
        insertAudit(AuditLog(action = "CREATE", entity = "SALE", entityId = saleId, detail = "Penjualan total=$total dibayar=$paid", createdAt = now))
        return saleId
    }
}
