# KasirKu Backend & Web Reports (Python Flask)

Backend web berbasis **Python Flask** dengan antarmuka **HTML5** untuk mengakses seluruh laporan aplikasi Android **KasirKu**:

1. **Laporan Arus Kas** — Tabel Debet, Kredit, Saldo Berjalan, Saldo Awal/Akhir, filter periode & Cashbox.
2. **Laporan Mutasi Stok** — Rincian mutasi masuk/keluar per produk (termasuk penjualan, pembelian, retur pembelian, serta retur penjualan barang vs uang) dan rekap stok per produk.
3. **Laporan Penjualan Harian** — Pemilih tanggal, ringkasan omzet & estimasi laba kotor, metode pembayaran, daftar per nota beserta detail item, dan rekap per item.
4. **Produk Terlaris** — Peringkat produk terjual berdasarkan unit, frekuensi transaksi, omzet, dan estimasi laba.
5. **Laporan Umum** — Rekap Harian, Bulanan, Tahunan, dan Semua Periode beserta grafik batang perbandingan keuangan.
6. **Laporan Saldo** — Rincian seluruh Cashbox, total piutang, total hutang, dan posisi bersih.

Semua laporan mendukung **ekspor CSV** (kompatibel Excel UTF-8 BOM) serta **Cetak / PDF A4** langsung dari browser.

---

## Cara Menjalankan

```bash
cd backend_flask
python3 -m venv .venv
source .venv/bin/activate   # Windows: .venv\Scripts\activate
pip install -r requirements.txt
cp .env.example .env
python3 app.py
```

Buka browser di **`http://localhost:5000`**.

### Menjalankan dengan Gunicorn (Production)

```bash
cd backend_flask
FLASK_SECRET_KEY="$(python3 -c 'import secrets; print(secrets.token_hex(32))')" \
  gunicorn -w 2 -b 0.0.0.0:5000 app:app
```

---

## Autentikasi & Sumber Data

Halaman `/login` menyediakan dua cara masuk:

1. **Akun Firebase (Google Sign-In / Email & Kata Sandi)**  
   - Membaca data langsung dari Firestore (`users/{uid}/...`) menggunakan ID token pengguna yang diverifikasi lewat Firebase Identity Toolkit.
   - Konfigurasi otomatis diambil dari `../google-services.json` dan `../firebase.json` atau melalui variabel lingkungan di `.env`.
   - *Catatan Google Sign-In di domain baru:* pastikan domain host Anda (mis. `localhost` atau domain server Anda) terdaftar di **Firebase Console → Authentication → Settings → Authorized domains**.
2. **Upload Backup JSON (`kasirku_backup_*.json`)**  
   - Ekspor data dari aplikasi Android melalui **Pengaturan → Cadangkan & Pulihkan Data**, lalu unggah ke halaman login untuk meninjau seluruh laporan tanpa koneksi Firebase.

---

## Endpoint API

| Method | Path | Keterangan |
| :--- | :--- | :--- |
| `GET` | `/health` | Status server & konfigurasi Firebase |
| `GET` | `/login` | Halaman login HTML |
| `POST` | `/api/session/firebase` | Verifikasi ID token Firebase & buka sesi |
| `POST` | `/api/session/backup` | Buka sesi dari unggahan backup JSON |
| `POST` | `/api/logout` | Hapus sesi aktif |
| `GET` | `/` | Dashboard HTML interaktif semua laporan |
| `GET` | `/api/overview` | Profil toko, daftar produk, dan daftar cashbox |
| `GET` | `/api/reports/cash-flow` | JSON Laporan Arus Kas (`?period=...&cashboxId=...`) |
| `GET` | `/api/reports/cash-flow.csv` | Unduh CSV Laporan Arus Kas |
| `GET` | `/api/reports/stock-mutation` | JSON Laporan Mutasi Stok (`?period=...&productId=...`) |
| `GET` | `/api/reports/stock-mutation.csv` | Unduh CSV Laporan Mutasi Stok |
| `GET` | `/api/reports/daily-sales` | JSON Penjualan Harian (`?date=YYYY-MM-DD`) |
| `GET` | `/api/reports/daily-sales.csv` | Unduh CSV Penjualan Harian |
| `GET` | `/api/reports/best-sellers` | JSON Produk Terlaris (`?period=...`) |
| `GET` | `/api/reports/best-sellers.csv` | Unduh CSV Produk Terlaris |
| `GET` | `/api/reports/general` | JSON Laporan Umum (`?period=...`) |
| `GET` | `/api/reports/general.csv` | Unduh CSV Laporan Umum |
| `GET` | `/api/reports/balance` | JSON Laporan Saldo |
| `GET` | `/api/reports/balance.csv` | Unduh CSV Laporan Saldo |

---

## Menjalankan Pengujian Unit

```bash
python3 -m unittest discover -s backend_flask/tests -v
```
