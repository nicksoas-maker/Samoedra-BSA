package com.samoedra.bisa.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction

@Dao
abstract class FinanceDao {
    @Insert abstract suspend fun insertExpense(expense: Expense): Long
    @Insert abstract suspend fun insertCashMovement(movement: CashMovement): Long
    @Query("SELECT * FROM expenses ORDER BY createdAt DESC LIMIT 30")
    abstract fun observeRecentExpenses(): kotlinx.coroutines.flow.Flow<List<Expense>>
    @Insert abstract suspend fun insertMovement(movement: StockMovement): Long
    @Query("UPDATE products SET stock = :newStock, updatedAt = :now WHERE id = :id AND archived = 0")
    abstract suspend fun setStock(id: Long, newStock: Double, now: Long): Int
    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    abstract suspend fun product(id: Long): Product?

    @Transaction
    open suspend fun recordExpense(title: String, category: String, amount: Long, method: String = "TUNAI"): Long {
        require(title.isNotBlank() && category.isNotBlank() && amount > 0)
        require(method.isNotBlank()) { "Metode pembayaran wajib diisi." }
        val expenseId = insertExpense(Expense(title = title.trim(), category = category.trim(), amount = amount))
        if (method.equals("TUNAI", ignoreCase = true)) {
            insertCashMovement(CashMovement(direction = "KELUAR", amount = amount,
                source = "BIAYA_OPERASIONAL", referenceId = expenseId, method = method))
        }
        return expenseId
    }

    @Transaction
    open suspend fun stockAdjustment(productId: Long, countedStock: Double, reason: String) {
        require(countedStock >= 0 && reason.isNotBlank())
        val p = product(productId) ?: error("Produk tidak ditemukan.")
        val delta = countedStock - p.stock
        check(setStock(productId, countedStock, System.currentTimeMillis()) == 1)
        if (delta != 0.0) insertMovement(StockMovement(productId = productId,
            movementType = "OPNAME", quantityDelta = delta, referenceType = "MANUAL",
            referenceId = null, reason = reason.trim()))
    }
}
