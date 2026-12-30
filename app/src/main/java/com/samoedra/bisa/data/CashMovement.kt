package com.samoedra.bisa.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "cash_movements", indices = [Index("createdAt"), Index("source")])
data class CashMovement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val direction: String,
    val amount: Long,
    val source: String,
    val referenceId: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)
