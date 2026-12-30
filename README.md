# Samoedra BiSA

Aplikasi Android bisnis offline-first untuk operasional toko/distribusi. Proyek ini terpisah dari SAMOEDRA ONE.

## Status saat ini
Fondasi Android Kotlin + Jetpack Compose + Room sudah ditambahkan:
- Identitas aplikasi: `com.samoedra.bisa`.
- Database lokal dengan tabel master produk, kategori, pelanggan, supplier, penjualan, pembelian, pembayaran, mutasi stok, biaya, utang, kas, pengaturan, dan audit.
- Layar awal untuk melihat jumlah produk dan menambah/menampilkan produk.

**Belum dinyatakan siap produksi.** Kasir, pembelian, validasi stok/transaksi atomik, utang-piutang, laporan, backup/restore, printer Bluetooth, migrasi database, dan pengujian perangkat masih perlu diselesaikan. APK belum dilampirkan karena build belum dijalankan dan diverifikasi.

## Build
Buka repositori ini di Android Studio, gunakan JDK 17 dan Gradle 8.9, lalu jalankan:
```bash
gradle testDebugUnitTest
gradle assembleDebug
```
APK debug akan berada di `app/build/outputs/apk/debug/app-debug.apk`.

## Prinsip
Nilai uang disimpan sebagai integer Rupiah; aplikasi bekerja lokal/offline untuk alur inti; transaksi final harus dicatat dengan audit dan perubahan stok harus memiliki jejak mutasi.
