package com.samoedra.bisa.data

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class DebtListItem(
    val id: Long,
    val partyType: String,
    val partyId: Long,
    val partyName: String,
    val referenceType: String,
    val referenceId: Long,
    val originalAmount: Long,
    val remainingAmount: Long,
    val createdAt: Long,
    val dueAt: Long?
)

data class PurchaseListItem(
    val id: Long,
    val supplierName: String?,
    val total: Long,
    val paid: Long,
    val createdAt: Long
)

@Dao
interface ReferenceDao {
    @Query("""
        SELECT d.id, d.partyType, d.partyId,
          CASE WHEN d.partyType = 'CUSTOMER'
            THEN COALESCE((SELECT name FROM customers WHERE id = d.partyId), 'Pelanggan')
            ELSE COALESCE((SELECT name FROM suppliers WHERE id = d.partyId), 'Supplier')
          END AS partyName,
          d.referenceType, d.referenceId, d.originalAmount, d.remainingAmount,
          d.createdAt, d.dueAt
        FROM debts d
        WHERE d.remainingAmount > 0
        ORDER BY COALESCE(d.dueAt, d.createdAt), d.createdAt
    """)
    fun observeOpenDebtDetails(): Flow<List<DebtListItem>>

    @Query("SELECT * FROM products WHERE archived = 0 ORDER BY name COLLATE NOCASE")
    fun observeProducts(): Flow<List<Product>>

    @Query("SELECT * FROM suppliers ORDER BY name COLLATE NOCASE")
    fun observeSuppliers(): Flow<List<Supplier>>

    @Query("SELECT * FROM sales ORDER BY createdAt DESC LIMIT 100")
    fun observeRecentSales(): Flow<List<Sale>>

    @Query("""
        SELECT p.id, s.name AS supplierName, p.total, p.paid, p.createdAt
        FROM purchases p LEFT JOIN suppliers s ON s.id = p.supplierId
        ORDER BY p.createdAt DESC LIMIT 100
    """)
    fun observeRecentPurchases(): Flow<List<PurchaseListItem>>

    @Query("SELECT * FROM cash_movements ORDER BY createdAt DESC LIMIT 100")
    fun observeRecentCashMovements(): Flow<List<CashMovement>>
}
