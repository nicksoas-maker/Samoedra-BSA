package com.samoedra.bisa.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "products", indices = [Index(value = ["barcode"], unique = true)])
data class Product(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val categoryId: Long? = null,
    val barcode: String? = null,
    val unit: String = "pcs",
    val buyPrice: Long = 0,
    val sellPrice: Long = 0,
    val stock: Double = 0.0,
    val minStock: Double = 0.0,
    val isActive: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)
@Entity(tableName = "categories")
data class Category(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)
@Entity(tableName = "customers")
data class Customer(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val phone: String = "", val address: String = "")
@Entity(tableName = "suppliers")
data class Supplier(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val phone: String = "", val address: String = "")
@Entity(tableName = "sales")
data class Sale(@PrimaryKey(autoGenerate = true) val id: Long = 0, val customerId: Long? = null, val total: Long, val paid: Long, val createdAt: Long = System.currentTimeMillis(), val status: String = "COMPLETED")
@Entity(tableName = "sale_items", indices = [Index("saleId"), Index("productId")])
data class SaleItem(@PrimaryKey(autoGenerate = true) val id: Long = 0, val saleId: Long, val productId: Long, val productName: String, val qty: Double, val unitPrice: Long, val lineTotal: Long)
@Entity(tableName = "payments", indices = [Index("saleId")])
data class Payment(@PrimaryKey(autoGenerate = true) val id: Long = 0, val saleId: Long, val amount: Long, val method: String, val paidAt: Long = System.currentTimeMillis())
@Entity(tableName = "purchases")
data class Purchase(@PrimaryKey(autoGenerate = true) val id: Long = 0, val supplierId: Long?, val total: Long, val paid: Long = 0, val createdAt: Long = System.currentTimeMillis())
@Entity(tableName = "purchase_items", indices = [Index("purchaseId"), Index("productId")])
data class PurchaseItem(@PrimaryKey(autoGenerate = true) val id: Long = 0, val purchaseId: Long, val productId: Long, val productName: String, val qty: Double, val unitCost: Long, val lineTotal: Long)
@Entity(tableName = "stock_movements", indices = [Index("productId")])
data class StockMovement(@PrimaryKey(autoGenerate = true) val id: Long = 0, val productId: Long, val qtyDelta: Double, val reason: String, val referenceId: Long? = null, val createdAt: Long = System.currentTimeMillis())
@Entity(tableName = "expenses")
data class Expense(@PrimaryKey(autoGenerate = true) val id: Long = 0, val description: String, val amount: Long, val category: String = "Operasional", val createdAt: Long = System.currentTimeMillis())
@Entity(tableName = "debts")
data class Debt(@PrimaryKey(autoGenerate = true) val id: Long = 0, val partyType: String, val partyId: Long, val amount: Long, val dueAt: Long? = null, val note: String = "")
@Entity(tableName = "debt_payments", indices = [Index("debtId")])
data class DebtPayment(@PrimaryKey(autoGenerate = true) val id: Long = 0, val debtId: Long, val amount: Long, val paidAt: Long = System.currentTimeMillis())
@Entity(tableName = "cash_sessions")
data class CashSession(@PrimaryKey(autoGenerate = true) val id: Long = 0, val openingBalance: Long, val closingBalance: Long? = null, val openedAt: Long = System.currentTimeMillis(), val closedAt: Long? = null)
@Entity(tableName = "settings")
data class Setting(@PrimaryKey val key: String, val value: String)
@Entity(tableName = "audit_logs")
data class AuditLog(@PrimaryKey(autoGenerate = true) val id: Long = 0, val action: String, val entity: String, val entityId: Long?, val detail: String, val createdAt: Long = System.currentTimeMillis())

@Dao
interface ProductDao {
    @Query("SELECT * FROM products WHERE isActive = 1 ORDER BY name")
    fun observeAll(): Flow<List<Product>>
    @Query("SELECT COUNT(*) FROM products WHERE isActive = 1")
    fun observeCount(): Flow<Int>
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(product: Product): Long
    @Query("UPDATE products SET stock = stock + :delta, updatedAt = :now WHERE id = :id")
    suspend fun adjustStock(id: Long, delta: Double, now: Long = System.currentTimeMillis()): Int
    @Insert
    suspend fun logMovement(movement: StockMovement)
}
@Database(entities = [Product::class, Category::class, Customer::class, Supplier::class, Sale::class, SaleItem::class, Payment::class, Purchase::class, PurchaseItem::class, StockMovement::class, Expense::class, Debt::class, DebtPayment::class, CashSession::class, CashMovement::class, Setting::class, AuditLog::class], version = 1, exportSchema = false)
abstract class BusinessDatabase : RoomDatabase() {
    abstract fun products(): ProductDao
    abstract fun sales(): SalesDao
    abstract fun purchases(): PurchasesDao
    abstract fun finance(): FinanceDao
    companion object {
        @Volatile private var INSTANCE: BusinessDatabase? = null
        fun get(context: Context): BusinessDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context.applicationContext, BusinessDatabase::class.java, "samoedra_bisa.db").build().also { INSTANCE = it }
        }
    }
}
