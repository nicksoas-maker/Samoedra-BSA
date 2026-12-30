package com.samoedra.bisa.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlin.math.roundToLong

data class PurchaseDraftLine(val productId: Long, val productName: String, val qty: Double, val unitCost: Long)

@Dao
abstract class PurchasesDao {
    @Query("SELECT stock FROM products WHERE id = :productId AND isActive = 1")
    abstract suspend fun stockFor(productId: Long): Double?

    @Query("UPDATE products SET stock = stock + :qty, buyPrice = :unitCost, updatedAt = :now WHERE id = :productId AND isActive = 1")
    abstract suspend fun increaseStock(productId: Long, qty: Double, unitCost: Long, now: Long): Int

    @Insert
    abstract suspend fun insertPurchase(purchase: Purchase): Long
    @Insert
    abstract suspend fun insertItems(items: List<PurchaseItem>)
    @Insert
    abstract suspend fun insertMovement(movement: StockMovement)
    @Insert
    abstract suspend fun insertDebt(debt: Debt): Long
    @Insert
    abstract suspend fun insertAudit(log: AuditLog)

    @Transaction
    open suspend fun receivePurchase(
        supplierId: Long?,
        lines: List<PurchaseDraftLine>,
        paid: Long
    ): Long {
        require(lines.isNotEmpty()) { "Daftar pembelian masih kosong." }
        require(lines.all { it.productId > 0 && it.qty > 0.0 && it.qty.isFinite() && it.unitCost >= 0L }) {
            "Jumlah atau harga beli tidak valid."
        }
        val total = lines.fold(0L) { sum, line ->
            Math.addExact(sum, (line.qty * line.unitCost.toDouble()).roundToLong())
        }
        require(total > 0L && paid in 0L..total) { "Pembayaran pembelian tidak valid." }
        lines.forEach { line ->
            require(stockFor(line.productId) != null) { "Produk tidak ditemukan: ${line.productId}" }
        }
        val now = System.currentTimeMillis()
        val purchaseId = insertPurchase(Purchase(supplierId = supplierId, total = total, paid = paid, createdAt = now))
        insertItems(lines.map { line ->
            PurchaseItem(purchaseId = purchaseId, productId = line.productId, productName = line.productName,
                qty = line.qty, unitCost = line.unitCost,
                lineTotal = (line.qty * line.unitCost.toDouble()).roundToLong())
        })
        lines.groupBy { it.productId }.forEach { (id, entries) ->
            val qty = entries.sumOf { it.qty }
            val latestCost = entries.last().unitCost
            check(increaseStock(id, qty, latestCost, now) == 1) { "Gagal memperbarui stok produk $id." }
            insertMovement(StockMovement(productId = id, qtyDelta = qty, reason = "PEMBELIAN",
                referenceId = purchaseId, createdAt = now))
        }
        val outstanding = total - paid
        if (outstanding > 0L && supplierId != null) {
            insertDebt(Debt(partyType = "SUPPLIER", partyId = supplierId, amount = outstanding,
                note = "Sisa pembayaran pembelian #$purchaseId"))
        }
        insertAudit(AuditLog(action = "CREATE", entity = "PURCHASE", entityId = purchaseId,
            detail = "Pembelian total=$total dibayar=$paid", createdAt = now))
        return purchaseId
    }
}
