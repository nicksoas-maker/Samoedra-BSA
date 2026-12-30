package com.samoedra.bisa.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PartyDao {
    @Query("SELECT * FROM customers ORDER BY name COLLATE NOCASE")
    fun observeCustomers(): Flow<List<Customer>>
    @Query("SELECT * FROM suppliers ORDER BY name COLLATE NOCASE")
    fun observeSuppliers(): Flow<List<Supplier>>
    @Insert
    suspend fun addCustomer(customer: Customer): Long
    @Insert
    suspend fun addSupplier(supplier: Supplier): Long
    @Query("SELECT COUNT(*) FROM customers")
    fun customerCount(): Flow<Int>
    @Query("SELECT COUNT(*) FROM suppliers")
    fun supplierCount(): Flow<Int>
}
