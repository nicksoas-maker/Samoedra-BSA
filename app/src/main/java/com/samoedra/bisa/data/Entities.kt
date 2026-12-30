package com.samoedra.bisa.data

import androidx.room.*

@Entity(tableName = "categories")
data class Category(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val archived: Boolean = false)

@Entity(tableName = "products", indices = [Index(value = ["barcode"], unique = true)])
data class Product(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val categoryId: Long? = null,
    val barcode: String? = null,
    val costPrice: Long,
    val sellPrice: Long,
    val stock: Double = 0.0,
    val minimumStock: Double = 0.0,
    val unit: String = "pcs",
    val archived: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "product_units")
data class ProductUnit(@PrimaryKey(autoGenerate = true) val id: Long = 0, val productId: Long, val unitName: String, val baseMultiplier: Double)

@Entity(tableName = "customers")
data class Customer(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val phone: String? = null, val address: String? = null)

@Entity(tableName = "suppliers")
data class Supplier(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val phone: String? = null, val address: String? = null)

@Entity(tableName = "sales")
data class Sale(@PrimaryKey(autoGenerate = true) val id: Long = 0, val code: String, val customerId: Long? = null, val subtotal: Long, val discount: Long, val total: Long, val paid: Long, val status: String, val createdAt: Long = System.currentTimeMillis(), val cancelledAt: Long? = null, val cancelReason: String? = null)

@Entity(tableName = "sale_items", indices = [Index("saleId")])
data class SaleItem(@PrimaryKey(autoGenerate = true) val id: Long = 0, val saleId: Long, val productId: Long, val productNameSnapshot: String, val unitPriceSnapshot: Long, val costPriceSnapshot: Long, val quantity: Double, val lineTotal: Long)

@Entity(tableName = "payments", indices = [Index("saleId")])
data class Payment(@PrimaryKey(autoGenerate = true) val id: Long = 0, val saleId: Long, val amount: Long, val method: String, val paidAt: Long = System.currentTimeMillis())

@Entity(tableName = "purchases")
data class Purchase(@PrimaryKey(autoGenerate = true) val id: Long = 0, val supplierId: Long?, val total: Long, val paid: Long = 0, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "purchase_items")
data class PurchaseItem(@PrimaryKey(autoGenerate = true) val id: Long = 0, val purchaseId: Long, val productId: Long, val quantity: Double, val unitCost: Long, val productNameSnapshot: String? = null, val lineTotal: Long? = null)

@Entity(tableName = "stock_movements", indices = [Index("productId")])
data class StockMovement(@PrimaryKey(autoGenerate = true) val id: Long = 0, val productId: Long, val movementType: String, val quantityDelta: Double, val referenceType: String, val referenceId: Long?, val reason: String?, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "expenses")
data class Expense(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val category: String, val amount: Long, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "debts")
data class Debt(@PrimaryKey(autoGenerate = true) val id: Long = 0, val partyType: String, val partyId: Long, val referenceType: String, val referenceId: Long, val originalAmount: Long, val remainingAmount: Long, val createdAt: Long = System.currentTimeMillis(), val dueAt: Long? = null, val note: String = "")

@Entity(tableName = "debt_payments")
data class DebtPayment(@PrimaryKey(autoGenerate = true) val id: Long = 0, val debtId: Long, val amount: Long, val method: String, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "cash_sessions")
data class CashSession(@PrimaryKey(autoGenerate = true) val id: Long = 0, val openedAt: Long, val openingCash: Long, val closedAt: Long? = null, val closingCash: Long? = null)

@Entity(tableName = "settings")
data class Setting(@PrimaryKey val key: String, val value: String)

@Entity(tableName = "audit_logs")
data class AuditLog(@PrimaryKey(autoGenerate = true) val id: Long = 0, val entityType: String, val entityId: Long, val action: String, val reason: String?, val payload: String?, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "sale_refunds", indices = [Index("saleId")])
data class SaleRefund(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long,
    val sourceType: String,
    val sourceId: Long,
    val amount: Long,
    val method: String,
    val status: String = "PERLU_DIKEMBALIKAN",
    val createdAt: Long = System.currentTimeMillis()
)


@Entity(tableName = "cash_movements", indices = [Index("createdAt"), Index("source")])
data class CashMovement(@PrimaryKey(autoGenerate = true) val id: Long = 0, val direction: String, val amount: Long, val source: String, val referenceId: Long? = null, val method: String = "TUNAI", val createdAt: Long = System.currentTimeMillis())
