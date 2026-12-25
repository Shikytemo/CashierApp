# A3 Cell — Kasir + Admin (CashierApp)

Aplikasi Android kasir + admin untuk konter HP A3 Cell: dashboard omzet,
catat penjualan barang, tiket servis HP, catatan transaksi, struk 58mm,
kirim WhatsApp, stok barang/sparepart, QRIS, bahasa Indonesia/English,
tema Terang / Dark & Gold, dan statistik omzet 7 hari.

Native Kotlin + Jetpack Compose Material3, package `com.a3cell.kasir`.
Data tersimpan lokal di HP (JSON internal storage), tanpa server.
Aplikasi offline-only (fitur sinkron P2P dihapus 2026-12-24); internet
hanya dipakai untuk cek/unduh update OTA.
Install baru mulai kosong. Data contoh dari design hanya dimuat lewat
Pengaturan → Muat Data Contoh, dan bisa dihapus lagi di sana.

*English: Android cashier + admin app for the A3 Cell phone shop — revenue
dashboard, retail sales, repair tickets, transaction records, 58mm receipts,
WhatsApp sharing, stock, QRIS, Indonesian/English. Data is stored locally.*

## Build

Butuh JDK 21, Android SDK 36, Gradle 9.2.1 (AGP 8.13.2, Kotlin 2.1.21,
Compose BOM 2025.06.01). Repo ini text-only: font dan keystore biner tidak
di-commit, jadi setelah clone:

```bash
bash scripts/fetch-fonts.sh   # unduh 8 font TTF dari Google Fonts
gradle assembleRelease        # atau assembleDebug
```

`gradle-wrapper.jar` juga biner dan tidak di-commit; pakai Gradle 9.2.1
yang terpasang (CI memasangnya otomatis). Versi bisa diatur lewat env
`VERSION_CODE` / `VERSION_NAME` (default `1` / `1.0`).

## OTA auto-update

Setiap push ke `main`, GitHub Actions
([.github/workflows/release.yml](.github/workflows/release.yml)) membangun
APK dan menerbitkan GitHub Release dengan tag `build-<versionCode>`,
nama `A3 Cell 1.0.<run>`, asset `a3-cell-1.0.<run>.apk`.

Di aplikasi: Pengaturan → Pembaruan → Cek Update, plus cek otomatis saat
aplikasi dibuka (maksimal sekali per 6 jam). Update hanya ditawarkan kalau
versionCode rilis lebih besar dari yang terpasang (anti-downgrade). APK
diunduh dengan progress + bisa dibatalkan, diverifikasi (ukuran, package,
versionCode), lalu dipasang lewat installer Android. Aplikasi hanya
mengambil update dari GitHub Releases repo `Shikytemo/CashierApp`.

## Signing — keystore publik (sengaja, keputusan pemilik)

Supaya OTA bisa install di atas versi sebelumnya, semua build (lokal, VM,
CI) ditandatangani kunci yang sama. Kuncinya **sengaja publik / untrusted**,
pola yang sama seperti Kaimux: tersimpan di repo sebagai teks base64 di
`app/a3cell.keystore.b64`, alias `a3cell`, password `a3cell`.
`app/build.gradle` otomatis men-decode-nya ke `app/a3cell.keystore`
(gitignored) kalau belum ada.

Konsekuensinya jelas: **siapa pun bisa menandatangani APK dengan kunci ini**,
jadi tanda tangan tidak membuktikan APK berasal dari pemilik. Yang menjaga
update tetap dari sumber resmi adalah aplikasi hanya mengunduh dari
GitHub Releases `Shikytemo/CashierApp`. Jangan pakai kunci ini untuk
aplikasi lain, dan jangan taruh rahasia apa pun di repo ini.

Rute privat tetap didukung: set env `KEYSTORE_PATH` + `KEYSTORE_PASSWORD`
+ `KEY_ALIAS` + `KEY_PASSWORD` (di CI: secrets `KEYSTORE_BASE64` dll).
Beralih ke kunci privat berarti pengguna harus install manual sekali,
karena tanda tangannya berubah.

*English: the signing keystore is intentionally public/untrusted (Kaimux
pattern, owner's decision) so OTA updates install over previous builds.
Anyone can sign with it; the app only fetches updates from this repo's
GitHub Releases. A private keystore can be supplied via env/secrets.*

## Lisensi

Belum ada lisensi yang dipilih pemilik; semua hak dilindungi sampai ada
keputusan lisensi. Font Outfit, Hanken Grotesk, dan Red Hat Mono dari
Google Fonts (SIL Open Font License), diunduh saat build, tidak di-commit.

## Fitur pelanggan, garansi, foto, pengeluaran, tutup kas, void/refund

- **Data Pelanggan** (`Pelanggan.kt`): nama/WA/alamat/catatan, auto-tertaut dari
  penjualan/servis saat nama+WA diisi, picker cari di form Catat, detail berisi
  total penjualan/servis/piutang + riwayat, edit/hapus (hapus melepas tautan,
  riwayat tetap), tombol Chat WA (08→62).
- **Garansi** (`Garansi.kt`): hari garansi per item penjualan (per produk,
  default toko) & per tiket servis (default 30 hari, bisa diubah di Template
  Struk & Garansi), tanggal akhir di detail/struk, Cek Garansi cari
  INV/SRV/nama/WA (aktif/berakhir + sisa hari), klaim membuat tiket servis
  tertaut Rp0, kartu dashboard garansi mau habis (≤7 hari).
- **Foto Kondisi HP** (`FotoServis.kt`): foto masuk/selesai dari kamera
  (TakePicture, tanpa izin kamera luas) atau galeri, dikompres maks 1280px
  JPEG 80 ke penyimpanan internal, thumbnail + lihat penuh + hapus.
- **Pengeluaran Toko** (`Pengeluaran.kt`): kategori Sewa/Listrik/Gaji/Kulakan
  Kecil/Lainnya/custom, nominal/tanggal/catatan/metode, CRUD; laporan laba
  bersih = laba kotor − pengeluaran periode; ekspor CSV/PDF memuat
  pengeluaran.
- **Tutup Kas Harian** (`TutupKas.kt`): tunai seharusnya = pembayaran tunai −
  pengeluaran tunai − refund tunai − pengembalian void tunai; QRIS/Transfer
  ditampilkan terpisah; input uang fisik, selisih otomatis, riwayat,
  anti-dobel per hari (buka lagi/edit wajib alasan), pengingat kas kemarin
  belum ditutup bila ada aktivitas.
- **Void/Refund** (`VoidRefund.kt`): void penjualan/servis wajib alasan +
  konfirmasi, stok item/sparepart kembali, piutang & omzet/laporan mengecualikan
  void (seksi void di laporan), badge VOID, audit voidedAt/alasan/metode;
  refund sebagian penjualan mengurangi omzet pada tanggal refund dan laba
  secara pro-rata, stok tidak kembali.

Backup naik ke **format v3** (termasuk foto base64 dengan batas ukuran);
backup v1/v2 lama tetap bisa dipulihkan. Kode dipisah per fitur/layar
(`Dashboard.kt`, `CatatJual.kt`, `CatatServis.kt`, `Catatan.kt`,
`DetailStruk.kt`, `Pengaturan.kt`, `Laporan.kt`, `Piutang.kt`, dst) — tidak
ada file blob gabungan.
