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

## Upload & Deploy di PythonAnywhere

Struktur folder ini sudah dilengkapi `wsgi.py`, pemuat `.env` otomatis, `ProxyFix` untuk HTTPS, dan penyimpanan sesi lintas-*worker* sehingga siap langsung diunggah ke **PythonAnywhere**.

### 1. Siapkan File di PythonAnywhere
1. Unggah isi folder `backend_flask/` ke direktori home Anda di PythonAnywhere, misalnya `/home/<username>/kasirku-backend` (bisa melalui **Files → Upload a file** dalam bentuk ZIP lalu `unzip`, atau `git clone`).
2. Pastikan konfigurasi Firebase tersedia dengan **salah satu** cara berikut:
   - Salin `google-services.json` dan `firebase.json` dari root repositori ke dalam `/home/<username>/kasirku-backend/`, **atau**
   - Salin `.env.example` menjadi `.env` lalu isi `FIREBASE_PROJECT_ID`, `FIRESTORE_DATABASE_ID`, `FIREBASE_WEB_API_KEY`, dan `GOOGLE_WEB_CLIENT_ID`.
3. Pada file `.env`, isi `FLASK_SECRET_KEY` dengan string acak panjang dan atur `FLASK_COOKIE_SECURE=true` (karena PythonAnywhere melayani traffic melalui HTTPS):
   ```bash
   cd ~/kasirku-backend
   cp .env.example .env
   python3 -c "import secrets; print('FLASK_SECRET_KEY=' + secrets.token_hex(32))" >> .env
   echo "FLASK_COOKIE_SECURE=true" >> .env
   ```

### 2. Buat Virtualenv & Pasang Dependensi
Di **Bash console** PythonAnywhere:
```bash
mkvirtualenv kasirku-env --python=python3.11
pip install -r ~/kasirku-backend/requirements.txt
```
*(Jika virtualenv sudah ada sebelumnya: `workon kasirku-env`.)*

### 3. Konfigurasi Tab Web & File WSGI
1. Buka menu **Web → Add a new web app → Manual configuration → Python 3.11**.
2. Pada bagian **Virtualenv**, masukkan `/home/<username>/.virtualenvs/kasirku-env`.
3. Pada bagian **Code → Source code**, isi `/home/<username>/kasirku-backend`.
4. Klik link **WSGI configuration file** (`/var/www/<username>_pythonanywhere_com_wsgi.py`), hapus isinya, dan ganti dengan:
   ```python
   import sys
   path = "/home/<username>/kasirku-backend"
   if path not in sys.path:
       sys.path.insert(0, path)

   from wsgi import application
   ```
   *(Ganti `<username>` dengan username PythonAnywhere Anda.)*
5. Klik tombol **Reload `<username>.pythonanywhere.com`**.

### 4. Daftarkan Domain PythonAnywhere di Firebase Authentication
Agar tombol **Masuk dengan Google** di halaman `/login` tidak ditolak oleh Firebase:
1. Buka **Firebase Console → Authentication → Settings → Authorized domains**.
2. Klik **Add domain** dan tambahkan `<username>.pythonanywhere.com`.

> **Catatan Akun Gratis PythonAnywhere:** Akses keluar ke `*.googleapis.com` diizinkan melalui proxy bawaan PythonAnywhere, dan bila diperlukan seluruh laporan tetap dapat dibuka secara offline lewat tab **Upload Backup JSON** (`kasirku_backup_*.json`).

---

## Menjalankan Secara Lokal

```bash
cd backend_flask
python3 -m venv .venv
source .venv/bin/activate   # Windows: .venv\Scripts\activate
pip install -r requirements.txt
cp .env.example .env
python3 app.py
```

Buka browser di **`http://localhost:5000`**.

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
