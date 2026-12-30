# Status pengembangan Samoedra BiSA

## Komponen source yang tersedia
- Project Android Kotlin + Jetpack Compose.
- Room database lokal dan model data produk, pelanggan, supplier, penjualan, pembelian, stok, biaya, utang, pembayaran, sesi kas, dan audit.
- Transaksi checkout dan pembatalan penjualan dengan transaksi database.
- Mutasi stok dan penerimaan pembelian.
- Pencatatan pembayaran utang/piutang.
- Query ringkasan dashboard.
- Aturan hitung transaksi yang dipisahkan dan unit test dasar.
- Workflow GitHub Actions untuk menjalankan unit test dan build APK pada runner.
- Layar awal untuk melihat, menambah produk, pelanggan, dan supplier.
- Layar kasir dasar untuk memilih produk, mengelola keranjang, dan menyimpan penjualan tunai lunas melalui transaksi Room.
- Pencatatan biaya operasional dari beranda dan daftar 30 biaya terbaru.
- Restore database dengan validasi SQLite integrity_check dan salinan keselamatan database lama.

## Batasan yang belum boleh dianggap selesai
- APK belum dibangun atau diuji pada perangkat Android.
- Unit test sudah ditulis, tetapi belum dieksekusi di lingkungan ini. Workflow CI baru berjalan setelah source dipush ke GitHub.
- Layar kasir masih terbatas pada penjualan tunai lunas; diskon, pelanggan, kredit, pembayaran sebagian, dan riwayat transaksi belum tersedia. Layar Pembelian, Utang-Piutang, Laporan, Pengaturan, dan Printer belum lengkap. Keuangan baru mendukung input biaya dan daftar biaya terbaru.
- Restore tersedia sebagai fungsi data-layer; tombol UI backup/restore belum dibuat.
- Integrasi Bluetooth ESC/POS belum diimplementasikan.
- Migrasi database, validasi printer fisik, dan uji pemulihan setelah aplikasi dihentikan belum diverifikasi.

## Skenario uji wajib sebelum rilis
1. Checkout dengan stok cukup mengurangi stok tepat satu kali dan menulis satu mutasi per produk.
2. Checkout dengan stok kurang gagal tanpa menyimpan sale, payment, debt, atau mutasi parsial.
3. Dua baris keranjang dengan productId sama digabung untuk validasi dan pengurangan stok.
4. Diskon item dan diskon transaksi tidak boleh membuat nilai negatif.
5. Penjualan kredit wajib memilih pelanggan.
6. Pembatalan penjualan hanya dapat dilakukan sekali, mengembalikan stok sekali, dan menyimpan alasan.
7. Penerimaan pembelian menambah stok dan menulis ledger dalam satu transaksi.
8. Pembayaran utang tidak boleh melebihi saldo tersisa.
9. Uji backup lalu restore pada salinan database dan jalankan SQLite integrity_check.
10. Uji penggunaan offline, restart aplikasi, serta perangkat Android dengan ukuran layar kecil.
