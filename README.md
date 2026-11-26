# SalinOrder

Repository ini membagikan kode sumber dan file APK Android untuk SalinOrder, aplikasi untuk memindai tangkap layar pesanan driver ShopeeFood dan menyalin No. Pesanan Penerima ke papan klip. Pembacaan teks berjalan lokal di perangkat tanpa mengirim gambar ke server.

## Unduh APK terbaru

Rilis `debug-latest` di GitHub diperbarui otomatis lewat GitHub Actions setiap ada perubahan kode pada branch `main`. SalinOrder membutuhkan Android 7.0 (API 24) atau lebih baru.

- [Unduh `SalinOrder-debug.apk`](https://github.com/monoshdeksa/GoogleCOPy/releases/download/debug-latest/SalinOrder-debug.apk)
- [Lihat halaman release `debug-latest`](https://github.com/monoshdeksa/GoogleCOPy/releases/tag/debug-latest)

## Cara menginstal

1. Unduh `SalinOrder-debug.apk` dari tautan di atas lewat browser di HP Android Anda.
2. Buka file APK yang sudah selesai diunduh melalui notifikasi atau aplikasi File Manager.
3. Jika Android menampilkan peringatan keamanan, izinkan pemasangan aplikasi dari sumber tidak dikenal untuk browser atau File Manager yang Anda pakai.
4. Ketuk tombol pasang dan tunggu hingga proses selesai.

Jika sebelumnya Anda memasang `SalinOrder` dari build debug lain dan pembaruan ditolak karena konflik tanda tangan aplikasi, hapus (`uninstall`) aplikasi lama dulu lalu pasang APK terbaru.

## Cara memakai

### Dari dalam aplikasi

1. Ambil tangkap layar halaman pesanan ShopeeFood.
2. Buka `SalinOrder`, ketuk `Pilih Tangkap Layar`, lalu pilih gambar pesanan tadi.
3. Periksa nomor pesanan yang muncul di kartu hasil.
4. Pilih format `Nomor saja` atau `Dengan label` (menambahkan awalan `No Pesanan Penerima: `), lalu ketuk `Salin Nomor`.

### Dari menu Bagikan (Share)

1. Buka tangkap layar pesanan di galeri atau dari pratinjau tangkap layar Android.
2. Ketuk `Bagikan` (`Share`) lalu pilih `SalinOrder`.
3. Tunggu pemindaian selesai, lalu salin nomor yang tampil di kartu hasil.

### Menyesuaikan hasil dan riwayat

Jika nomor yang terdeteksi belum sesuai atau Anda ingin menyalin bagian teks lain:

- Ketuk ikon edit di kartu hasil untuk mengubah nomor secara manual.
- Pilih nomor alternatif di bagian `Kandidat Kode Lainnya`.
- Sentuh langsung kotak teks pada `Pratinjau Tangkap Layar` untuk menyalin isinya (tampilan kotak bisa dimatikan atau dinyalakan lewat tombol `Kotak Teks`).
- Gulir ke daftar `Semua Teks Terdeteksi` dan tekan baris yang ingin disalin.

Setiap nomor yang disalin dari kartu hasil otomatis masuk ke tab `Riwayat` (menyimpan hingga 50 entri terbaru). Di sana Anda bisa mengetuk entri untuk menyalin ulang, menghapus satu per satu, atau mengosongkan seluruh daftar dengan `Hapus Semua`.

## Tangkapan layar

<p>
  <img src="screenshots/pindai.jpg" alt="Halaman Pindai" width="240" />
  <img src="screenshots/hasil.jpg" alt="Hasil pemindaian" width="240" />
  <img src="screenshots/riwayat.jpg" alt="Halaman Riwayat" width="240" />
</p>
