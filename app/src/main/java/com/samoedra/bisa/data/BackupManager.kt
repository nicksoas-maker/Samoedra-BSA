package com.samoedra.bisa.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Safe SQLite backup helper. Export uses SQLite's checkpoint then copies the closed
 * database file. Restore requires app-level confirmation and should be called only
 * while no screen is performing writes.
 */
class BackupManager(private val context: Context, private val database: BisaDatabase) {
    suspend fun exportTo(uri: Uri): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").close()
            val source = context.getDatabasePath("samoedra_bisa_phase7.db")
            require(source.exists()) { "Database belum tersedia." }
            context.contentResolver.openOutputStream(uri, "w").use { output ->
                requireNotNull(output) { "File tujuan tidak dapat dibuka." }
                FileInputStream(source).use { it.copyTo(output) }
            }
            source.length()
        }
    }

    suspend fun validate(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val temp = File(context.cacheDir, "restore-check.db")
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "File backup tidak dapat dibaca." }
                FileOutputStream(temp).use { input.copyTo(it) }
            }
            require(temp.length() > 100) { "Ukuran file backup tidak valid." }
            val header = ByteArray(16)
            FileInputStream(temp).use { require(it.read(header) == 16) }
            require(String(header, Charsets.US_ASCII) == "SQLite format 3\u0000") { "File bukan database SQLite." }
            val checkDb = SQLiteDatabase.openDatabase(temp.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            try {
                val cursor = checkDb.rawQuery("PRAGMA integrity_check", null)
                cursor.use {
                    require(it.moveToFirst() && it.getString(0) == "ok") { "Database backup rusak atau tidak konsisten." }
                }
                requireSamoedraSchema(checkDb)
            } finally {
                checkDb.close()
            }
            val digest = MessageDigest.getInstance("SHA-256").digest(temp.readBytes()).joinToString("") { "%02x".format(it) }
            temp.delete()
            digest
        }
    }

    /**
     * Replace the current local database only after SQLite integrity validation.
     * The current database is copied to a timestamped safety file first.
     * Caller must ensure the user explicitly confirmed replacement.
     */
    suspend fun restoreFrom(uri: Uri, confirmed: Boolean): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(confirmed) { "Pemulihan harus dikonfirmasi pengguna." }
            val incoming = File(context.cacheDir, "samoedra-bisa-incoming.db")
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "File backup tidak dapat dibaca." }
                FileOutputStream(incoming).use { input.copyTo(it) }
            }
            require(incoming.length() > 100) { "Ukuran file backup tidak valid." }
            val checkDb = SQLiteDatabase.openDatabase(incoming.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            try {
                val cursor = checkDb.rawQuery("PRAGMA integrity_check", null)
                cursor.use {
                    require(it.moveToFirst() && it.getString(0) == "ok") { "Backup gagal pemeriksaan integritas SQLite." }
                }
                requireSamoedraSchema(checkDb)
            } finally { checkDb.close() }

            val target = context.getDatabasePath("samoedra_bisa_phase7.db")
            target.parentFile?.mkdirs()
            val safety = File(target.parentFile, "samoedra_bisa_before_restore_${System.currentTimeMillis()}.db")
            if (target.exists()) target.copyTo(safety, overwrite = false)
            database.close()
            BisaDatabase.clearAfterClose(database)
            File(target.path + "-wal").delete()
            File(target.path + "-shm").delete()
            incoming.copyTo(target, overwrite = true)
            incoming.delete()
            "Pemulihan selesai. Salinan database sebelumnya: ${safety.name}"
        }
    }

    /**
     * A products-only SQLite file may be an old or unrelated database. A valid
     * BiSA backup must contain every table in the current Room schema.
     */
    private fun requireSamoedraSchema(db: SQLiteDatabase) {
        val requiredTables = setOf(
            "categories", "products", "product_units", "customers", "suppliers",
            "sales", "sale_items", "payments", "purchases", "purchase_items",
            "stock_movements", "expenses", "debts", "debt_payments",
            "sale_refunds", "cash_movements", "cash_sessions", "settings", "audit_logs"
        )
        val actualTables = mutableSetOf<String>()
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) actualTables += cursor.getString(0)
        }
        val missing = requiredTables - actualTables
        require(missing.isEmpty()) {
            "Backup bukan database Samoedra BiSA yang lengkap. Tabel tidak ditemukan: ${missing.sorted().joinToString()}"
        }
    }
}
