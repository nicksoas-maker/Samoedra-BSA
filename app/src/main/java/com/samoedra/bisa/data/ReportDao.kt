package com.samoedra.bisa.data

import androidx.room.Dao
import androidx.room.Query

data class SalesSummary(val count: Int, val revenue: Long, val paid: Long)
data class ExpenseSummary(val total: Long)

@Dao
interface ReportDao {
    @Query("SELECT COUNT(*) AS count, COALESCE(SUM(total),0) AS revenue, COALESCE(SUM(paid),0) AS paid FROM sales WHERE status != 'DIBATALKAN' AND createdAt BETWEEN :start AND :end")
    suspend fun salesSummary(start: Long, end: Long): SalesSummary

    @Query("SELECT COALESCE(SUM(amount),0) FROM expenses WHERE createdAt BETWEEN :start AND :end")
    suspend fun expenseTotal(start: Long, end: Long): Long

    @Query("SELECT * FROM products WHERE archived = 0 AND stock <= minimumStock ORDER BY stock ASC")
    suspend fun lowStock(): List<Product>

    @Query("SELECT * FROM sales WHERE createdAt BETWEEN :start AND :end AND status != 'DIBATALKAN' ORDER BY createdAt DESC")
    suspend fun sales(start: Long, end: Long): List<Sale>
}
