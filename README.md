# KasirKu POS

Aplikasi kasir (*Point of Sale*) Android berbasis **Kotlin**, **Jetpack Compose (Material Design 3)**, dan **Firebase Firestore** yang dirancang untuk toko ritel, kafe, restoran, dan UMKM. Mendukung transaksi cepat, manajemen stok & harga bertingkat, retur berbasis invoice, barcode scanner kamera/HID dengan tombol flash, cetak struk thermal Bluetooth (58 mm & 80 mm), kirim nota WhatsApp/SMS/PDF/Gambar, hingga laporan penjualan harian & arus kas (Debet/Kredit) dalam format **PDF A4** dan **CSV**.

---

## Tampilan Aplikasi (Screenshots)

| Layar Kasir & Dock Keranjang | Scan Barcode Penjualan (+ Flash & HID) | Form Pembayaran & Nota Struk |
| :---: | :---: | :---: |
| <img src="src/assets/images/kasir_screen_1798033333711.jpg" width="240" alt="Layar Kasir KasirKu" /> | <img src="public/assets/aistudio/Screenshot_2026-12-23-06-47-35-277_com.aistudio.kasirku.kmpzqx_9fc49876.jpg" width="240" alt="Dialog Scan Barcode Penjualan" /> | <img src="src/assets/images/pembayaran_nota_1798033336205.jpg" width="240" alt="Form Pembayaran dan Nota Transaksi" /> |

| Retur Penjualan Berbasis Nota | Laporan Arus Kas & PDF A4 |
| :---: | :---: |
| <img src="src/assets/images/retur_penjualan_nota_1798033336993.jpg" width="240" alt="Retur Penjualan dari Nota" /> | <img src="src/assets/images/laporan_arus_kas_1798033337975.jpg" width="240" alt="Laporan Arus Kas Debet Kredit" /> |

---

## Daftar Menu & Fitur Lengkap

Navigasi utama aplikasi terbagi ke dalam 4 tab utama (**Kasir**, **Transaksi**, **Kelola**, **Laporan**) yang adaptif untuk layar ponsel maupun tablet/layar lebar (*NavigationBar* / *NavigationRail*), dilengkapi sistem **Hak Akses Menu per Role (`OWNER`, `KASIR`, `GUDANG`)**.

### 1. Tab Kasir (`Penjualan`)
- **Katalog Grid & Pencarian Cepat:** Tampilan grid kartu produk lengkap dengan foto/ikon, harga jual sesuai *Level Harga*, badge stok real-time, filter kategori, dan kolom pencarian nama/barcode.
- **Proteksi Stok Habis:** Produk dengan stok `0` atau nonaktif otomatis diblokir agar tidak dapat ditransaksikan, serta jumlah keranjang tidak bisa melebihi sisa stok toko.
- **Barcode Scanner (Kamera ML Kit + HID):** Pemindaian barcode/QR menggunakan CameraX + Google ML Kit dilengkapi tombol **Flash/Senter** serta dukungan scanner eksternal **Bluetooth HID / USB** dan input manual.
- **Dock Keranjang Mengambang (*Floating Cart Dock*):** Menampilkan ringkasan jumlah item & subtotal; ketuk area keranjang pada dock untuk membuka/mengubah daftar belanja.
- **Form Dialog Pembayaran:**
  - Informasi **Subtotal**, **Bayar**, dan **Kembalian** tampil jelas di bagian paling atas dengan ukuran huruf diperbesar dan tebal (*bold*).
  - Pilihan pelanggan, *Level Harga*, *Paket Diskon*, *Cashbox* tujuan, metode pembayaran (**Tunai**, **QRIS**, **Transfer**, **Tempo/Piutang**), dan tombol nominal cepat.
  - Tombol **Bayar** berikon uang untuk menyelesaikan transaksi.
- **Mode Operasional (`Kasir Cepat` vs `Resto & Antrian`):** Mendukung nomor antrian otomatis (`A-001`, dst.) pada mode *Resto & Antrian* dan menyembunyikannya pada mode *Kasir Cepat*.
- **Nota / Struk Transaksi:**
  - Ukuran kertas dinamis mengikuti pengaturan printer (**58 mm** / **80 mm**), berlaku di pratinjau dialog, **PDF**, **Gambar PNG**, maupun cetak thermal.
  - Dilengkapi logo struk, tanda tangan digital, catatan footer, dan timestamp cetak di bawah footer (`Dicetak : dd/MM/yyyy HH:mm`).
  - Dukungan cetak **Printer Thermal Bluetooth ESC/POS**, simpan/bagikan **PDF**, **Gambar**, serta kirim struk langsung via **WhatsApp** atau **SMS**.

---

### 2. Tab Transaksi
#### A. Transaksi Produk
1. **Penjualan:** Akses langsung ke layar kasir utama serta riwayat nota penjualan & cetak ulang struk.
2. **Retur Penjualan (Berbasis Nota/Invoice):**
   - Memilih nota/invoice penjualan yang sudah tercatat (*search & picker* nota).
   - Barang yang dapat diretur otomatis disaring hanya dari item pada nota tersebut dengan batas maksimal **sisa jumlah di nota** (memperhitungkan retur sebelumnya).
   - Tersedia dua jenis retur:
     - **Retur Barang (Tukar):** Memvalidasi stok toko dan otomatis **mengurangi stok** barang pengganti tanpa memotong kas.
     - **Refund Uang:** Mengembalikan barang ke **stok (+qty)** dan mencatat arus kas keluar dari *Cashbox*.
3. **Pembelian:** Pencatatan kulakan / restock barang dari supplier beserta pemilihan *Cashbox* pembayaran dan penambahan stok otomatis.
4. **Retur Pembelian:** Pengembalian barang ke supplier dengan validasi ketersediaan stok, pengurangan stok otomatis, dan pencatatan mutasi kas masuk.

#### B. Transaksi Keuangan
5. **Pengeluaran Umum:** Pencatatan biaya operasional (listrik, gaji, sewa, perlengkapan) terhubung langsung ke saldo *Cashbox*.
6. **Pengeluaran Pengiriman:** Pencatatan biaya ongkos kirim & ekspedisi.
7. **Pemasukan Lain-lain:** Pencatatan pendapatan di luar penjualan produk.
8. **Hutang:** Pencatatan hutang usaha ke supplier, jatuh tempo, riwayat cicilan/pembayaran, dan status pelunasan.
9. **Piutang:** Pencatatan tagihan/tempo pelanggan, pembayaran bertahap, dan status pelunasan.

---

### 3. Tab Kelola
#### A. Produk & Harga
1. **Kategori Produk:** Tambah, ubah, dan hapus kategori produk.
2. **Data Produk:** Manajemen master barang (nama, SKU/barcode, kategori, harga beli/HPP, harga jual dasar, stok awal, foto produk via Android Photo Picker, dan status aktif).
3. **Data Stok:** *Stock opname* dan penyesuaian stok masuk/keluar secara cepat.
4. **Paket Diskon:** Pengaturan promo potongan harga dalam bentuk persentase (`%`) maupun nominal (`Rp`).
5. **Level Harga:** Pengaturan harga bertingkat (mis. Grosir, Reseller, Member) per produk atau persentase markup/diskon.

#### B. Kontak & User
6. **Data Customer:** Manajemen pelanggan, nomor WhatsApp/telepon (untuk kirim nota), alamat, dan *Level Harga* default.
7. **Data Supplier:** Data pemasok barang untuk transaksi pembelian dan retur pembelian.
8. **Operator (User):** Manajemen akun petugas (**OWNER**, **KASIR**, **GUDANG**) lengkap dengan pengaturan **PIN keamanan per user** serta dialog verifikasi PIN saat berpindah operator.

#### C. Keuangan & Cashbox
9. **Cashbox:** Kelola sumber dana / laci kas (**Tunai**, **Bank**, **E-Wallet**) beserta saldo masing-masing.
10. **Arus Uang:** Catatan mutasi kas masuk, kas keluar, dan pemindahan saldo antar-*Cashbox*.

---

### 4. Tab Laporan & Pengaturan
#### A. Laporan Umum & Cetak PDF A4
1. **Laporan Penjualan Harian (PDF A4):**
   - Ringkasan omzet harian, total transaksi, jumlah item terjual, estimasi laba kotor, dan rincian metode pembayaran.
   - Menampilkan laporan **per nota beserta detail item setiap nota** dan ringkasan penjualan **per item**, dilengkapi **Preview PDF A4**, cetak, dan bagikan PDF A4 multi-halaman.
2. **Laporan Harian:** Ringkasan transaksi penjualan, retur, pembelian, pemasukan, dan pengeluaran hari ini.
3. **Produk Terlaris:** Peringkat barang terlaris berdasarkan total kuantitas terjual, frekuensi transaksi, omzet, dan estimasi laba (filter Harian, Bulanan, Tahunan, Semua).
4. **Laporan Bulanan:** Rekapitulasi performa penjualan, pembelian, laba, dan biaya bulan berjalan.
5. **Laporan Tahunan:** Ringkasan kinerja toko sepanjang tahun berjalan.
6. **Laporan Saldo:** Posisi total saldo seluruh *Cashbox*, total piutang pelanggan, dan total hutang ke supplier.
7. **Laporan Mutasi Stok:** Riwayat lengkap stok masuk, stok keluar, dan retur per transaksi beserta rekap stok awal/akhir per produk, filter periode & produk, **Preview & Print PDF A4**, serta ekspor **CSV**.
8. **Laporan Arus Kas:**
   - Tabel mutasi keuangan lengkap dengan kolom **Tanggal**, **Keterangan**, **Debet**, **Kredit**, dan **Saldo Berjalan** (*running balance*) serta filter periode & *Cashbox*.
   - Mendukung **Preview PDF A4**, cetak/bagikan **PDF A4**, dan ekspor **CSV**.

#### B. Pengaturan Toko & Keamanan
Diakses dari tab Laporan & Pengaturan (*Semua Pengaturan Toko*):
- **Profil & Operasional Toko:** Pengaturan nama toko, tagline, telepon, footer struk, pajak, **Lokasi Toko** (alamat + koordinat GPS), **Logo Toko**, **Logo Struk**, dan **Tanda Tangan Digital** pada nota.
- **Perangkat, Mode & Keamanan:**
  - **Pengaturan Printer:** Pairing printer Bluetooth thermal, pemilihan lebar kertas **58 mm / 80 mm**, opsi *auto-print*, dan uji cetak struk.
  - **Pengaturan Mode:** Pemilihan mode **Kasir Cepat** atau **Resto & Antrian** (reset nomor antrian) serta tema aplikasi (**Sistem**, **Terang**, **Gelap**).
  - **Pengaturan Menu (Per Role):** Tampilkan/sembunyikan menu secara terpisah untuk role **OWNER**, **KASIR**, dan **GUDANG**.
  - **Informasi Perangkat:** Sinkronisasi info perangkat aktif (`Handphone`/`Tablet`, versi Android) ke Firebase.
  - **Pengaturan Password / PIN:** Kunci layar aplikasi berbasis **PIN keamanan per user** (dengan PIN cadangan toko).
- **Backup, Transfer & Reset:**
  - **Backup Google Drive** & **Backup Dropbox** (ekspor file JSON).
  - **Transfer Data:** Ekspor & impor seluruh database toko dalam format `.json`.
  - **Reset Data:** Hapus data transaksi/stok dengan opsi mempertahankan pengaturan toko.
- **Informasi & Akun:** Syarat & Ketentuan (*Terms*), Tentang Aplikasi (*About*), dan **Logout** akun Google.

---

## Arsitektur & Teknologi

- **Bahasa & UI:** Kotlin, Jetpack Compose, Material Design 3, Navigation Compose.
- **Arsitektur:** MVVM (`ViewModel`, `StateFlow`, `collectAsStateWithLifecycle`) + Repository Pattern (`PosRepository`).
- **Backend & Autentikasi:**
  - **Firebase Authentication** (Google Sign-In melalui Jetpack `CredentialManager`).
  - **Cloud Firestore** sebagai database real-time dengan isolasi data per akun (`userId`) dan aturan keamanan (`firestore.rules`).
- **Hardware & Utilitas Android:**
  - **CameraX + ML Kit Barcode Scanning** (pemindaian barcode & kontrol flash kamera).
  - **Android PdfDocument & Canvas** (generate PDF struk 58/80 mm, gambar PNG struk, dan laporan A4).
  - **Bluetooth Classic Socket (ESC/POS)** untuk printer thermal.
  - **Play Services Location** untuk koordinat lokasi toko & **Photo Picker** tanpa izin penyimpanan luas.
- **Pengujian:** JUnit & **Robolectric** (`PosFeaturesRobolectricTest`).

---

## Konfigurasi & Menjalankan Proyek

1. **Prasyarat:** Android Studio (AGP & Kotlin terbaru), JDK 11+, dan proyek Firebase (`google-services.json` sudah terkonfigurasi untuk proyek aplikasi).
2. **Keamanan & Firestore Rules:** Aturan akses database berada di `firestore.rules` dan skema di `firebase-blueprint.json`.
3. **Build & Jalankan Unit Test:**
   ```bash
   ./gradlew :app:assembleDebug
   ./gradlew :app:testDebugUnitTest
   ```
