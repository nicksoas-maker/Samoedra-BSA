package com.samoedra.bisa.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {
    @Query("SELECT * FROM products WHERE archived = 0 ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<Product>>
    @Insert
    suspend fun insert(product: Product): Long
    @Update
    suspend fun update(product: Product)
    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun find(id: Long): Product?
}

@Database(entities = [Category::class, Product::class, ProductUnit::class, Customer::class, Supplier::class, Sale::class, SaleItem::class, Payment::class, Purchase::class, PurchaseItem::class, StockMovement::class, Expense::class, Debt::class, DebtPayment::class, SaleRefund::class, CashMovement::class, CashSession::class, Setting::class, AuditLog::class], version = 1, exportSchema = true)
abstract class BisaDatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao
    abstract fun transactionDao(): TransactionDao
    abstract fun financeDao(): FinanceDao
    abstract fun reportDao(): ReportDao
    abstract fun operationsDao(): OperationsDao
    abstract fun partyDao(): PartyDao
    abstract fun referenceDao(): ReferenceDao
    companion object {
        @Volatile private var INSTANCE: BisaDatabase? = null
        fun get(context: Context): BisaDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context.applicationContext, BisaDatabase::class.java, "samoedra_bisa_phase7.db").build().also {
                LegacyDatabaseMigrator.importIfNeeded(context.applicationContext, it)
                INSTANCE = it
            }
        }
        internal fun clearAfterClose(closed: BisaDatabase) = synchronized(this) {
            if (INSTANCE === closed) INSTANCE = null
        }
    }
}
