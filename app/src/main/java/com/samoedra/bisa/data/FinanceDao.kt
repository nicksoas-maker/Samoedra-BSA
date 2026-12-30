package com.samoedra.bisa.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class DebtBalanceRow(val debtId: Long, val partyType: String, val partyId: Long, val originalAmount: Long, val paidAmount: Long, val dueAt: Long?, val note: String) {
    val remaining: Long get() = (originalAmount - paidAmount).coerceAtLeast(0L)
}

@Dao
abstract class FinanceDao {
    @Insert
    abstract suspend fun insertExpense(expense: Expense): Long

    @Insert
    abstract suspend fun insertCashMovement(movement: CashMovement): Long

    @Insert
    abstract suspend fun insertDebtPayment(payment: DebtPayment): Long

    @Insert
    abstract suspend fun insertAudit(log: AuditLog)

    @Query("SELECT * FROM expenses ORDER BY createdAt DESC")
    abstract fun observeExpenses(): Flow<List<Expense>>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM expenses WHERE createdAt BETWEEN :from AND :until")
    abstract fun observeExpenseTotal(from: Long, until: Long): Flow<Long>

    @Query("SELECT d.id AS debtId, d.partyType AS partyType, d.partyId AS partyId, d.amount AS originalAmount, COALESCE((SELECT SUM(dp.amount) FROM debt_payments dp WHERE dp.debtId = d.id), 0) AS paidAmount, d.dueAt AS dueAt, d.note AS note FROM debts d ORDER BY d.dueAt")
    abstract fun observeDebtBalances(): Flow<List<DebtBalanceRow>>

    @Query("SELECT amount FROM debts WHERE id = :debtId")
    abstract suspend fun debtAmount(debtId: Long): Long?

    @Query("SELECT COALESCE(SUM(amount), 0) FROM debt_payments WHERE debtId = :debtId")
    abstract suspend fun debtPaid(debtId: Long): Long

    @Transaction
    open suspend fun recordDebtPayment(debtId: Long, amount: Long, partyType: String): Long {
        require(amount > 0L) { "Pembayaran harus lebih dari nol." }
        val original = debtAmount(debtId) ?: error("Utang/piutang tidak ditemukan.")
        val alreadyPaid = debtPaid(debtId)
        require(amount <= original - alreadyPaid) { "Pembayaran melebihi sisa tagihan." }
        val now = System.currentTimeMillis()
        val id = insertDebtPayment(DebtPayment(debtId = debtId, amount = amount, paidAt = now))
        insertCashMovement(CashMovement(direction = if (partyType == "RECEIVABLE") "IN" else "OUT",
            amount = amount, source = "PEMBAYARAN_TAGIHAN", referenceId = debtId, createdAt = now))
        insertAudit(AuditLog(action = "PAYMENT", entity = "DEBT", entityId = debtId,
            detail = "Pembayaran cicilan Rp$amount", createdAt = now))
        return id
    }

    @Transaction
    open suspend fun recordExpense(description: String, amount: Long, category: String): Long {
        require(description.isNotBlank()) { "Keterangan pengeluaran wajib diisi." }
        require(amount > 0L) { "Nominal pengeluaran harus lebih dari nol." }
        val now = System.currentTimeMillis()
        val id = insertExpense(Expense(description = description.trim(), amount = amount,
            category = category.ifBlank { "Operasional" }, createdAt = now))
        insertCashMovement(CashMovement(direction = "OUT", amount = amount, source = "PENGELUARAN",
            referenceId = id, createdAt = now))
        insertAudit(AuditLog(action = "CREATE", entity = "EXPENSE", entityId = id,
            detail = "Pengeluaran Rp$amount", createdAt = now))
        return id
    }
}
