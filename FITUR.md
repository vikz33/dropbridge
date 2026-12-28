# Daftar fitur DropBridge

> Per **PC 4.3.10 · Android 4.3.10** (28 Desember 2026). Kelompok berdasarkan fungsi.
> Rincian teknis: `RINGKASAN_PROYEK.md`; yang belum dikerjakan: `PEKERJAAN_TERTUNDA.md`.

## 1. Kirim file
- Kirim lewat Wi-Fi yang sama: HP → laptop, laptop → HP, HP → HP, laptop → laptop.
- Pilih tujuan dengan **kotak perangkat** (Kirim ke): ketuk = jadi tujuan; HP tanpa aplikasi dan Lainnya… ikut sebagai kotak. Sama di menu Bagikan Android.
- Foto gudang langsung masuk ke folder dokumen di laptop.
- **Kompres foto**: batas per foto Mati · 300 · 500 · 1 MB · 2 MB (bawaan 500), dari alat di Kirim atau Pengaturan; JPG, PNG, WebP, HEIC (hasil JPG). Dokumen dan video tidak dikompres.
- Kirim teks (catatan, tautan), dengan riwayat teks.
- Kemajuan kiriman dan unduhan terlihat.
- Batas 2 GB per kiriman dari perangkat yang belum dikenal; perangkat Tepercaya tanpa batas.

## 2. Antrean dan titip
- Tujuan tidak terjangkau → kiriman masuk antrean dan terkirim sendiri saat tujuan terlihat lagi.
- Titip HP → HP: kiriman disimpan di HP pengirim, terkirim saat HP tujuan tersambung.
- Halaman Antrean di HP (alat Antrean di Kirim, selalu tampil): dari HP ini ke komputer, titipan ke HP lain, dan Menunggu untuk HP ini (antrean komputer untuk HP ini, tombol Terima sekarang).

## 3. Menerima
- Dari perangkat yang belum dikenal: Tanya dulu (Terima/Tolak) atau Tolak.
- HP: **Terima walau aplikasi ditutup: Saat dibuka · 10 menit · Selalu**.
  - 10 menit: kartu dan notifikasi "Menerima sampai …" dengan +10 mnt dan Hentikan.
  - Pengirim melihat "menerima sampai …" di baris HP itu.
- Daftar **Baru masuk**.
- Di HP: foto ke Galeri, file lain ke Download › DropBridge.

## 4. Bagikan ke sekitar (ala AirDrop)
- Taruh file dan/atau teks di Wi-Fi selama 10 mnt / 30 mnt / 1 jam / sampai dihentikan.
- Siapa boleh mengambil: Tepercaya saja · Semua di Wi-Fi ini · Dengan kode 4 angka.
- Yang lain mengambil sendiri di Terima › **Kotak masuk** (kotak pengirim yang sedang membagikan: Lihat, Unduh semua).
- Terima › **Kotak masuk**: satu kotak per pengirim, ● N = baru; ketuk = yang dibagikan sekarang + yang sudah masuk.
- Kotak masuk rapi: yang sudah dilihat pudar ✓ dan hilang setelah 24 jam; ✓ Sudah diunduh per file; **Bersihkan dari tampilan** (hanya bila semua yang dibagikan sudah diunduh; file tidak dihapus).
- Kirim ke HP/laptop sekali: **lembar kemajuan** (File N dari M, %, MB, sisa waktu; Sembunyikan = lanjut di latar), Selesai ✓ (Kirim lagi), gagal = Coba lagi / Titipkan sisanya. ↻ cari ulang perangkat di Kirim ke.
- File yang gagal disalin ke antrean tidak dilewati diam-diam: dicoba sekali lagi, lalu muncul "N dari M masuk antrean" + Coba lagi yang gagal; alasannya di Salin info masalah. Ketuk HP di Perangkat = buka Kirim dengan HP itu terpilih (sama seperti laptop). Foto dari Galeri disalin semua dulu, baru dikecilkan (Galeri Xiaomi cepat menghapus salinan sementaranya).
  - Foto tampil sebagai gambar kecil; teks bisa disalin, tautan bisa diketuk.
- Teman tanpa aplikasi (iPhone juga) scan QR → halaman `/bagi`.
- Pembagi melihat siapa saja yang sudah mengambil.
- Bisa dari laptop maupun HP, juga dari menu Bagikan Android (Galeri/File).

## 5. Perangkat
- Tab Perangkat: **Tepercaya** dan **Sekitar** (belum dikenal).
- Sambungkan sekali, setelah itu Tepercaya.
- Favorit (★) dan tujuan utama.
- Status: siap, tidak terjangkau, terakhir terlihat, jumlah antrean.
- Perangkat tepercaya yang siarannya hilang ditanya langsung ke alamat terakhirnya, jadi tidak muncul-hilang.
- Ganti nama perangkat.
- Lewat internet dengan Tailscale.

## 6. Jelajah file
- Tab File: lihat dan unduh isi laptop atau perangkat lain, sesuai hak yang diberikan.
- Tab File: **Buka file dari** komputer lain (lembar dari atas) bila ≥ 2 komputer terjangkau; tujuan Kirim tidak berubah. Web: menu yang sama di samping cari.
- Gambar kecil foto di laptop.
- Web: Lihat isi komputer lain berpola tab File (kotak folder/file, cari, urutkan, kotak/daftar, Unduh semua ZIP).
- Lokasi simpan hanya bisa diganti dari laptop.

## 7. Tamu tanpa aplikasi
- Teman mengirim atau mengambil lewat browser dengan scan QR.
- QR untuk mengunduh APK langsung dari HP atau laptop.

## 8. Keamanan
- PIN untuk masuk ke web laptop.
- Bukti identitas sebelum data rahasia dikirim (perangkat lain tidak bisa mengaku-ngaku).
- Cek ruang disk laptop ("Disk penuh").
- Batas jumlah sambungan; perlindungan dari bingkai (frame).

## 9. Tampilan dan bahasa
- Tampilan web dan Android mirip: status perangkat ini di bawah judul, petunjuk ⓘ, tampilan kosong, pesan ✓ berhasil, satu ikon ↻, teks ≥12 px.
- Istilah: komputer (laptop/PC) dan HP (HP/tablet).
- Bahasa Indonesia dan English; halaman tamu ikut bahasa browser.
- Tema gelap dan terang.
- Laptop: tab dock, tombol refresh di semua tab.
- Izin notifikasi, pembersihan file sementara.

## 10. Platform
- Windows: installer `.exe`.
- Linux (Mint, Ubuntu): paket `.deb`.
- Android: APK.

## Belum ada (tertunda)
- TLS / enkripsi kiriman (4.4).
- Perapian dua file besar (`Web/app.js`, `BrowseActivity.kt`).
- Tes otomatis di sisi HP; gambar kecil di layar isi pembagian versi web laptop.
