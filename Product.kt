package com.samoedra.bisa.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "products", indices = [Index(value = ["barcode"], unique = true)])
data class Product(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val barcode: String? = null,
    val price: Long,
    val stock: Double = 0.0,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface ProductDao {
    @Query("SELECT * FROM products ORDER BY name COLLATE NOCASE") fun observeAll(): Flow<List<Product>>
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(product: Product): Long
    @Update suspend fun update(product: Product)
    @Query("DELETE FROM products WHERE id = :id") suspend fun delete(id: Long)
}

@Database(entities = [Product::class], version = 1, exportSchema = true)
abstract class BiSADatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao
}
