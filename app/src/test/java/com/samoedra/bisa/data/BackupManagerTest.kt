package com.samoedra.bisa.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BackupManagerTest {
    private lateinit var context: Context
    private lateinit var database: BisaDatabase
    private lateinit var legacyBackup: File

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, BisaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        legacyBackup = File(context.cacheDir, "legacy-products-only.db")
        legacyBackup.delete()
        val old = SQLiteDatabase.openOrCreateDatabase(legacyBackup, null)
        try {
            old.execSQL("CREATE TABLE products (id INTEGER PRIMARY KEY, name TEXT)")
            old.execSQL("INSERT INTO products (name) VALUES ('Backup lama')")
            old.execSQL("CREATE TABLE old_metadata (value TEXT)")
            old.execSQL("INSERT INTO old_metadata VALUES ('data lama')")
        } finally {
            old.close()
        }
    }

    @After fun tearDown() {
        database.close()
        legacyBackup.delete()
        File(context.cacheDir, "samoedra-bisa-incoming.db").delete()
    }

    @Test fun restoreRejectsOldBackupThatContainsOnlyProductsTable() = runBlocking {
        val result = BackupManager(context, database)
            .restoreFrom(Uri.fromFile(legacyBackup), confirmed = true)

        assertFalse("Backup lama tidak boleh diterima.", result.isSuccess)
        val message = result.exceptionOrNull()?.message.orEmpty()
        assertEquals(true, message.contains("categories"))
        // Validation must fail before the active database is closed or replaced.
        val productId = database.productDao().insert(
            Product(name = "Database aktif tetap ada", costPrice = 10, sellPrice = 20)
        )
        assertNotNull(database.productDao().find(productId))
    }
}
