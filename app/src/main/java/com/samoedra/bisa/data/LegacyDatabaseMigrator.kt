package com.samoedra.bisa.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Phase 7 uses a separate filename because the legacy and Phase 7 databases were
 * both Room version 1 but have incompatible schemas. The legacy file is never
 * deleted or modified; its rows are imported into the new database once.
 */
internal object LegacyDatabaseMigrator {
    private const val LEGACY_FILE = "samoedra_bisa.db"
    private const val MARKER = "legacy_v1_import_status"

    fun importIfNeeded(context: Context, room: BisaDatabase) {
        val target = room.openHelper.writableDatabase
        target.query("SELECT value FROM settings WHERE key=?", arrayOf(MARKER)).use {
            if (it.moveToFirst()) return
        }
        val oldFile = context.getDatabasePath(LEGACY_FILE)
        if (!oldFile.exists()) {
            return
        }
        val source = SQLiteDatabase.openDatabase(oldFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            target.beginTransaction()
            try {
                copy(source, target, "categories") { c -> ContentValues().apply {
                    put("id", c.lng("id")); put("name", c.str("name")); put("archived", 0)
                } }
                copy(source, target, "products") { c -> ContentValues().apply {
                    put("id", c.lng("id")); put("name", c.str("name"))
                    c.optLong("categoryId")?.let { put("categoryId", it) }
                    c.optString("barcode")?.let { put("barcode", it) }
                    put("costPrice", c.lng("buyPrice")); put("sellPrice", c.lng("sellPrice"))
                    put("stock", c.dbl("stock")); put("minimumStock", c.dbl("minStock"))
                    put("unit", c.str("unit") ?: "pcs")
                    put("archived", if (c.lng("isActive", 1) == 0L) 1 else 0)
                    put("updatedAt", c.lng("updatedAt", System.currentTimeMillis()))
                } }
                copy(source, target, "customers") { c -> ContentValues().apply {
                    put("id", c.lng("id")); put("name", c.str("name"))
                    c.optString("phone")?.let { put("phone", it) }; c.optString("address")?.let { put("address", it) }
                } }
                copy(source, target, "suppliers") { c -> ContentValues().apply {
                    put("id", c.lng("id")); put("name", c.str("name"))
                    c.optString("phone")?.let { put("phone", it) }; c.optString("address")?.let { put("address", it) }
                } }
                copy(source, target, "sales") { c -> ContentValues().apply {
                    val id = c.lng("id"); put("id", id); put("code", "LEGACY-" + id)
                    c.optLong("customerId")?.let { put("customerId", it) }
                    put("subtotal", c.lng("total")); put("discount", 0); put("total", c.lng("total"))
                    val paid = c.lng("paid")
                    val total = c.lng("total")
                    val oldStatus = c.str("status") ?: ""
                    put("paid", paid)
                    put("status", if (oldStatus == "DIBATALKAN") "DIBATALKAN" else if (paid >= total) "LUNAS" else "KREDIT")
                    put("createdAt", c.lng("createdAt"))
                } }
                copy(source, target, "sale_items") { c -> ContentValues().apply {
                    put("id", c.lng("id")); put("saleId", c.lng("saleId")); put("productId", c.lng("productId"))
                    put("productNameSnapshot", c.str("productName") ?: "Produk lama")
                    put("unitPriceSnapshot", c.lng("unitPrice")); put("costPriceSnapshot", 0)
                    put("quantity", c.dbl("qty")); put("lineTotal", c.lng("lineTotal"))
                } }
                copy(source, target, "payments") { c -> ContentValues().apply {
                    put("id", c.lng("id")); put("saleId", c.lng("saleId")); put("amount", c.lng("amount"))
                    put("method", c.str("method") ?: "TUNAI"); put("paidAt", c.lng("paidAt"))
                } }
                copy(source, target, "purchases") { c -> ContentValues().apply {
                    put("id", c.lng("id")); c.optLong("supplierId")?.let { put("supplierId", it) }
                    put("total", c.lng("total")); put("paid", c.lng("paid")); put("createdAt", c.lng("createdAt"))
                } }
                copy(source, target, "purchase_items") { c -> ContentValues().apply {
                    put("id", c.lng("id")); put("purchaseId", c.lng("purchaseId")); put("productId", c.lng("productId"))
                    put("quantity", c.dbl("qty")); put("unitCost", c.lng("unitCost"))
                    c.optString("productName")?.let { put("productNameSnapshot", it) }
                    c.optLong("lineTotal")?.let { put("lineTotal", it) }
                } }
                copy(source, target, "stock_movements") { c -> ContentValues().apply {
                    put("id", c.lng("id")); put("productId", c.lng("productId"))
                    put("movementType", c.str("reason") ?: "LEGACY"); put("quantityDelta", c.dbl("qtyDelta"))
                    put("referenceType", "LEGACY"); c.optLong("referenceId")?.let { put("referenceId", it) }
                    c.optString("reason")?.let { put("reason", it) }; put("createdAt", c.lng("createdAt"))
                } }
                copy(source, target, "expenses") { c -> ContentValues().apply {
                    put("id", c.lng("id")); put("title", c.str("description") ?: "Biaya lama")
                    put("category", c.str("category") ?: "Operasional")
                    put("amount", c.lng("amount")); put("createdAt", c.lng("createdAt"))
                } }
                copy(source, target, "debts") { c -> ContentValues().apply {
                    val id = c.lng("id"); put("id", id)
                    val oldParty = c.str("partyType") ?: "SUPPLIER"
                    put("partyType", if (oldParty.equals("RECEIVABLE", true)) "CUSTOMER" else if (oldParty.equals("PAYABLE", true)) "SUPPLIER" else oldParty)
                    put("partyId", c.lng("partyId")); put("referenceType", "LEGACY"); put("referenceId", id)
                    val original = c.lng("amount")
                    val hasDebtPayments = source.rawQuery(
                        "SELECT 1 FROM sqlite_master WHERE type=? AND name=?",
                        arrayOf("table", "debt_payments")
                    ).use { it.moveToFirst() }
                    val alreadyPaid = if (hasDebtPayments) {
                        source.rawQuery(
                            "SELECT COALESCE(SUM(amount),0) FROM debt_payments WHERE debtId=?",
                            arrayOf(id.toString())
                        ).use { if (it.moveToFirst()) it.getLong(0) else 0L }
                    } else 0L
                    put("originalAmount", original)
                    put("remainingAmount", (original - alreadyPaid).coerceAtLeast(0L))
                    put("createdAt", c.lng("createdAt", System.currentTimeMillis())); c.optLong("dueAt")?.let { put("dueAt", it) }
                    put("note", c.str("note") ?: "")
                } }
                copy(source, target, "debt_payments") { c -> ContentValues().apply {
                    put("id", c.lng("id")); put("debtId", c.lng("debtId")); put("amount", c.lng("amount"))
                    put("method", c.str("method") ?: "TUNAI"); put("createdAt", c.lng("paidAt"))
                } }
                copy(source, target, "cash_sessions") { c -> ContentValues().apply {
                    put("id", c.lng("id")); put("openedAt", c.lng("openedAt"))
                    put("openingCash", c.lng("openingBalance"))
                    c.optLong("closedAt")?.let { put("closedAt", it) }
                    c.optLong("closingBalance")?.let { put("closingCash", it) }
                } }
                copy(source, target, "settings") { c -> ContentValues().apply {
                    put("key", c.str("key") ?: "legacy_setting_" + c.position); put("value", c.str("value") ?: "")
                } }
                copy(source, target, "audit_logs") { c -> ContentValues().apply {
                    put("id", c.lng("id")); put("entityType", c.str("entity") ?: "LEGACY")
                    put("entityId", c.lng("entityId")); put("action", c.str("action") ?: "LEGACY")
                    c.optString("detail")?.let { put("payload", it) }; put("createdAt", c.lng("createdAt"))
                } }
                copy(source, target, "cash_movements") { c -> ContentValues().apply {
                    put("id", c.lng("id"))
                    val oldDirection = c.str("direction") ?: "OUT"
                    put("direction", if (oldDirection.equals("IN", true) || oldDirection.equals("MASUK", true)) "MASUK" else "KELUAR")
                    put("amount", c.lng("amount")); put("source", c.str("source") ?: "LEGACY")
                    c.optLong("referenceId")?.let { put("referenceId", it) }
                    put("method", c.str("method") ?: "TUNAI"); put("createdAt", c.lng("createdAt"))
                } }
                setMarker(target, "imported")
                target.setTransactionSuccessful()
            } finally {
                target.endTransaction()
            }
        } finally {
            source.close()
        }
    }

    private fun setMarker(db: SupportSQLiteDatabase, value: String) {
        db.insert("settings", SQLiteDatabase.CONFLICT_REPLACE,
            ContentValues().apply { put("key", MARKER); put("value", value) })
    }

    private fun copy(source: SQLiteDatabase, target: SupportSQLiteDatabase, table: String, map: (Cursor) -> ContentValues) {
        val exists = source.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", arrayOf(table))
            .use { it.moveToFirst() }
        if (!exists) return
        source.rawQuery("SELECT * FROM `$table`", null).use { cursor ->
            while (cursor.moveToNext()) target.insert(table, SQLiteDatabase.CONFLICT_IGNORE, map(cursor))
        }
    }

    private fun Cursor.col(name: String) = getColumnIndex(name)
    private fun Cursor.lng(name: String, fallback: Long = 0L): Long {
        val i = col(name); return if (i < 0 || isNull(i)) fallback else getLong(i)
    }
    private fun Cursor.dbl(name: String): Double {
        val i = col(name); return if (i < 0 || isNull(i)) 0.0 else getDouble(i)
    }
    private fun Cursor.str(name: String): String? {
        val i = col(name); return if (i < 0 || isNull(i)) null else getString(i)
    }
    private fun Cursor.optLong(name: String): Long? {
        val i = col(name); return if (i < 0 || isNull(i)) null else getLong(i)
    }
    private fun Cursor.optString(name: String): String? = str(name)
}
