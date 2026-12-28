# DropBridge

Kirim file dan teks antara HP dan laptop lewat Wi-Fi yang sama, tanpa internet, tanpa akun.
Aplikasi Android dan laptop (Windows, Linux Mint/Ubuntu) saling menemukan sendiri; HP tanpa aplikasi tetap bisa lewat browser.

Versi terakhir: **PC 4.3.10 · Android 4.3.10**. Daftar fitur: `FITUR.md`. Untuk tim: `PANDUAN_TIM.md` (serah terima), `RINGKASAN_PROYEK.md`
(detail teknis), `PEKERJAAN_TERTUNDA.md` (TLS + perapian), `design/protocol.md` (protokol antarperangkat).

## Isi folder ini

```
DropBridge/
  Web/           tampilan (index.html, app.js, style.css, tokens.css, fonts/), dipakai PC, browser HP, dan jendela desktop
  design/        sistem desain DropBridge 3: tokens.json (satu sumber warna, huruf, jarak), components.md,
                 build_tokens.py (membuat Web/tokens.css dan Android Tokens.kt, cek kontras)
  PC-App/        server + jendela desktop + bahan installer
                 Windows: start.bat, build_exe.bat · Linux: start.sh, build_deb.sh
  Android-App/   aplikasi Android (build_apk.bat)
  Rilis/         hasil jadi untuk dibagikan: DropBridge-Setup-<versi>.exe, dropbridge_<versi>_amd64.deb,
                 DropBridge-<versi>.apk
                 (tidak masuk Git)
  build_semua.bat  build APK lalu installer PC sekaligus, hasil ke Rilis
  rilis_github.bat  unggah Setup.exe, .deb Linux, dan APK ke GitHub Releases (satu rilis)
  PANDUAN_TIM.md, RINGKASAN_PROYEK.md, PEKERJAAN_TERTUNDA.md  catatan serah terima
```

**Alur setiap pembaruan:** hentikan DropBridge (tray > Berhenti) > coba di `PC-App\start.bat` > kalau sudah oke,
tray > Berhenti > klik ganda **build_semua.bat** > pasang `Rilis\DropBridge-Setup-<versi>.exe` > kalau Android ikut
berubah, HP mengambil APK baru dari laptop (kartu "Versi baru tersedia" di tab Perangkat).

Folder ini hanya berisi kode. Data pribadi disimpan di luar:

| Apa | Di mana |
|---|---|
| File kiriman HP | `Documents\DropBridge` (bisa diganti, mis. ke OneDrive kantor, lewat ikon **Folder penyimpanan** di Home laptop atau Pengaturan › Lokasi simpan) |
| Pengaturan (PIN, folder) | Windows `%LOCALAPPDATA%\DropBridge\config.json` · Linux `~/.local/share/DropBridge/config.json` |
| Perangkat terhubung, izin, riwayat teks, log | folder `data` di sebelah config.json |

Versi dari kode (`start.bat`) dan versi terpasang (`.exe`) memakai pengaturan yang sama, jadi PIN dan HP
yang sudah terhubung tidak berbeda.

## DropBridge 3 (PC 3.0.0 · Android 3.0.0)

- **Home bersih**: kartu tujuan (laptop + folder), Foto langsung, Pilih file, lalu baris ikon berlabel kecil:
  Semua folder, Muat ulang, Teks, Antrean (aplikasi, hanya bila ada), Kompres foto, Tambah perangkat,
  dan di laptop juga Folder penyimpanan. Riwayat dan chip folder dihapus dari Home.
- **Pilih folder**: "Terakhir dipakai" di atas, lalu "Semua folder" dengan "Tanpa folder" paling atas.
- **Teks**: ikon Teks membuka lembar tulis/tempel. HP berakses Penuh melihat semua teks di laptop
  (asal teks: teal = laptop, indigo = HP), bisa Salin, Pilih sebagian, Hapus dengan Urungkan 30 detik.
- **Kabar file masuk** di Home laptop: "4 foto masuk dari HONOR Nudis ke TCKU 6177329 › 30-23 · Buka folder".
- **Pengaturan** dengan urutan yang sama di semua tempat: Perangkat ini, Pengiriman (aplikasi), Laptop ini
  (laptop: notifikasi, izin HP baru, PIN, lokasi simpan), Tentang (versi), Keluar. Kecilkan foto hanya di Home.
  Di aplikasi Android, PIN dan alamat manual pindah ke tab Hubungkan › Laptop.
- **Sistem desain**: warna dan huruf dari `design/tokens.json`. Huruf Plus Jakarta Sans dan IBM Plex Mono
  (nomor kontainer) ikut terpasang, jadi tetap jalan tanpa internet. Ubah warna: edit tokens.json, lalu
  `python design/build_tokens.py`.

## Kompres foto + pilih komputer di tab File (PC 4.3.10 · Android 4.3.10)

- "Foto kecil" jadi **Kompres foto** dengan batas per foto **Mati · 300 · 500 · 1 MB · 2 MB** (bawaan 500). Ketuk alat di Kirim (urutan: Bagikan ke sekitar · Teks · Antrean · Kompres foto) atau Pengaturan › Pengiriman. HP: `Prefs.photoMaxKb` (0 = mati; nilai lama `shrinkPhotos` ikut dibaca). Web: per browser (`localStorage db_photo_kb`), baris di Pengaturan › Perangkat ini; `photo_max_kb` = 0 di config tetap mematikan.
- HEIC/HEIF ikut dikompres di HP Android 9+ (hasil JPG). Dokumen dan video tidak.
- Tab File HP: baris **Buka file dari** muncul bila ≥ 2 komputer terjangkau dan memberi Lihat isi; ketuk = lembar dari atas, hanya yang terjangkau, ✓ yang dipilih. Pilihan terpisah dari tujuan Kirim (`Prefs.filesPc`); bila komputer itu hilang, kembali ke komputer aktif. Saat melihat komputer lain, tombol "Kirim ke folder ini" disembunyikan.
- Web tab File: tombol **Komputer ini ▾** → lembar "Buka file dari" → membuka Lihat isi komputer itu.
- Aturan letak tanda (HP + web): titik keadaan kanan bawah ikon, angka jumlah kanan atas, label nilai tengah bawah, ✓ dipilih kanan atas kotak (`design/components.md`).

## Lihat isi seperti tab File + perangkat tidak muncul-hilang (PC 4.3.9 · Android 4.3.9)

- Web: lembar **Lihat isi** komputer lain dibuat lebar dengan pola tab File: kotak folder, kotak file (gambar kecil untuk foto), cari, urutkan, kotak/daftar, jalur kembali (Nama › Folder), Unduh per file dan **Unduh semua (ZIP)** (`GET /api/peers/zip`).
- Perangkat tepercaya yang siarannya tidak terdengar 35 detik ditanya langsung ke alamat terakhirnya (`GET /dbp/1/info`, 2 detik) — di komputer tiap 30 detik (`core.probe_missing`), di HP saat mencari perangkat (`DevTiles.scan`). Siaran UDP sering hilang di router 5 GHz/mesh atau saat HP layar mati, jadi dulu perangkat tampak muncul-hilang. HP dengan Terima "Saat dibuka" tetap hanya terjangkau selama aplikasinya terbuka.

## Tampilan rapi + Antrean terlihat dari HP (PC 4.3.8 · Android 4.3.8)

- Istilah seragam: **komputer** (laptop atau PC) dan **HP** (HP atau tablet), di HP, web, tray, notifikasi.
- Kirim: alat **Antrean** selalu tampil (angka = semua yang menunggu), menggantikan "Semua folder" (sama dengan tab File).
- Halaman Antrean di HP punya tiga bagian: dari HP ini ke komputer, titipan ke HP lain, dan **Menunggu untuk HP ini** (file yang antre di komputer untuk HP ini, dengan tombol Terima sekarang). Jalur baru di komputer: `GET /dbp/1/waiting`, `POST /dbp/1/waiting/kick`.
- Pola tampilan sama di HP dan web: baris di bawah judul = status perangkat ini ("● Nama · siap menerima"), petunjuk 1 baris + ⓘ, tampilan kosong (ikon, judul, satu kalimat, tombol), pesan berhasil "✓ N file terkirim", satu ikon ↻, teks terkecil 12 px dan lebih gelap, sakelar jelas, sasaran ketuk 44 px.
- HP: tab File langsung "Mencari komputer…" lalu kosong dengan Coba lagi / Lihat Perangkat; Pengaturan diawali nama HP (✎); "Versi beda" di Kirim cukup tanda kecil "● perlu diperbarui"; nama kotak panjang patah di tanda - atau _ (maks 2 baris).
- Web: semua tab selebar 1040 px; baris "Belum ada perangkat terjangkau" yang mengambang dihapus; "DropBridge 4" → "DropBridge".

## Foto banyak dari Galeri Xiaomi terkirim semua (PC 4.3.7 · Android 4.3.7)

- Penyebab 75 foto → 11/43 terkirim: Galeri Xiaomi membagikan **salinan sementara** (nama angka, mis. `1798383735245.jpg`) yang dihapusnya lagi tak lama kemudian, sedangkan DropBridge menyalin sambil mengecilkan (±1 dtk per foto). Kini semua file **disalin dulu** (beberapa detik), baru dikecilkan ("Mengecilkan foto N/M…"). Berlaku untuk antrean laptop dan kirim ke HP.
- Bila file sementara sudah dihapus Galeri: pesan jelas "Bagikan lagi dari Galeri" (tanpa Coba lagi, karena filenya sudah tidak ada).
- Perbaikan: ketuk laptop di Perangkat → di Kirim yang tercentang laptop itu, bukan HP yang terakhir dipilih.

## Foto tidak lagi hilang diam-diam + ketuk HP di Perangkat (PC 4.3.6 · Android 4.3.6)

- Bila sebagian file gagal disalin ke antrean (mis. 75 dipilih, 43 masuk), aplikasi mencoba sekali lagi. Bila masih gagal, layar tidak langsung tertutup: muncul "43 dari 75 file masuk antrean" + alasan + **Coba lagi yang gagal**. Alasan teknis dicatat di Pengaturan › Salin info masalah.
- Kirim ke HP sekali: file yang gagal dibaca dicoba lagi, dan diberi tahu berapa yang tidak ikut.
- Tab Perangkat: ketuk HP = buka Kirim dengan HP itu terpilih (Foto langsung atau Pilih file), sama seperti laptop. Titipan tetap lewat ⋮.

## Lembar kirim baru + perbaikan foto banyak (PC 4.3.5 · Android 4.3.5)

- Kirim langsung ke HP/laptop kini memakai **lembar bergaya DropBridge**: File N dari M, persen, MB, kecepatan, sisa waktu, nama file. **Sembunyikan** = pengiriman tetap jalan, ada pesan saat selesai. Selesai = ✓ besar + Kirim lagi. Gagal = berapa yang sudah sampai + **Coba lagi** / **Titipkan** sisanya.
- **Perbaikan:** foto banyak dari Galeri (mis. 58) kadang hanya terbaca sebagian; kini daftar EXTRA_STREAM dan ClipData digabung.
- **Perbaikan:** Kirim ke › Lainnya… → ketuk HP kini menjadikannya tujuan (dulu langsung membuka pemilih file).
- **↻ cari ulang** + "Mencari perangkat…" di judul Kirim ke (HP dan laptop). Tombol kirim menunjukkan "Menyiapkan 12/53…".
- Terima: keterangan per pilihan; **Selalu** menjelaskan ikon di notifikasi (wajib dari Android) dan cara menyembunyikannya.

## Kotak masuk rapi: ✓ sudah diunduh + Bersihkan (PC 4.3.4 · Android 4.3.4)

- Kotak yang sudah dilihat jadi **pudar + ✓ dilihat** dan hilang sendiri setelah **24 jam** (riwayat tetap di Semua). Yang ada barunya (● N) tetap di depan.
- File yang dibagikan dan sudah diunduh diberi **✓ Sudah diunduh**; kotaknya menulis "6 dari 9 ✓". Unduh semua = hanya yang belum. Kiriman langsung bertanda **✓ Tersimpan**. Unduhan sendiri tidak dihitung sebagai kiriman baru.
- **Bersihkan dari tampilan** (di lembar HP / daftar samping laptop) hanya bisa ditekan bila semua file yang dibagikan sudah diunduh. File tidak dihapus. **Bersihkan** di judul Kotak masuk = hilangkan sekaligus semua yang sudah dilihat dan sudah diunduh.

## Kotak perangkat di Kirim + Kotak masuk di Terima (PC 4.3.3 · Android 4.3.3)

- **Kirim (HP dan laptop)**: kartu atas hanya menampilkan tujuan terpilih (+ folder bila tujuannya laptop). Di bawahnya **Kirim ke**: kotak perangkat yang terjangkau dan ★ favorit, yang belum dikenal (oranye), **HP tanpa aplikasi** (QR) dan **Lainnya…** (semua, juga yang tidak terjangkau untuk antrean/titip).
  - Ketuk kotak = jadi tujuan, belum mengirim. Tombol Ganti dihapus. Laptop: tarik file ke kotak = langsung kirim.
  - Tujuan HP: folder dan Nama file disembunyikan ("Masuk Galeri (foto) dan Download › DropBridge di HP itu"). Foto kecil berlaku untuk semua tujuan.
- **Menu Bagikan Android ("Kirim ke…")**: memakai kotak yang sama, jadi bisa ke laptop, HP lain, atau tanpa aplikasi (dulu hanya PC atau tanpa aplikasi). Tombol "Kirim N file ke <nama>".
- **Terima**: baris/tombol "Bagikan ke sekitar" pindah ke Kirim saja. Bagian bawah jadi **Kotak masuk**: satu kotak per pengirim yang punya sesuatu untuk perangkat ini (lencana "● N" baru, "Membagikan · sisa N mnt", 🔒 Kode).
  - HP: ketuk kotak = lembar "Dibagikan sekarang" + "Sudah masuk"; tanda baru hilang saat lembar dibuka. "Semua" = daftar urut waktu.
  - Laptop: kotak di kiri, daftar pengirim terpilih di kanan.

## Terima 10 menit + gambar kecil (PC 4.3.2 · Android 4.3.2)

- **HP: Terima › Terima walau aplikasi ditutup: Saat dibuka · 10 menit · Selalu.**
  - **10 menit**: HP tetap terlihat dan bisa dikirimi walau aplikasi ditutup. Kartu "Menerima sampai 10.45" (hitung mundur, **+10 mnt**, **Hentikan**) dan notifikasi dengan tombol yang sama.
  - Waktu habis = kembali "Saat dibuka". Kiriman yang belum sampai tetap di pengirim (titip/antrean) dan terkirim saat HP terlihat lagi.
  - **Selalu** = sakelar lama "Terima juga saat aplikasi ditutup" (nyala).
- Pengirim (HP dan laptop) melihat "Wi-Fi ini · menerima sampai 10.45" di baris perangkat itu.
- **Layar isi pembagian di HP** menampilkan kisi gambar kecil foto (4 kolom, "+N" bila lebih dari 8), "N foto · ukuran · Unduh N".

## Bagikan ke sekitar, tahap 2: HP (PC 4.3.1 · Android 4.3.1)

- **HP ikut membagikan**: Kirim › **Bagikan ke sekitar** (atau Terima › Bagikan ke sekitar, atau dari menu Bagikan Android: Galeri/File → "Bagikan ke sekitar"). Sama dengan laptop: file dan/atau teks, Tepercaya saja / Semua di Wi-Fi ini / Dengan kode, 10 mnt / 30 mnt / 1 jam / sampai dihentikan. Batas HP 2 GB sekaligus.
  - Selama berbagi HP tetap menyala di latar dengan notifikasi **Membagikan ke sekitar** (hitung mundur, **+10 mnt**, **Hentikan**), walau "Terima saat aplikasi ditutup" mati.
  - Layar "Sedang dibagikan": sisa waktu, kode, siapa mengambil, file diambil berapa kali, QR untuk teman tanpa aplikasi (halaman `/bagi` di HP, iPhone juga bisa).
  - File dari pemilih dibagikan dari tempatnya; file dari menu Bagikan Android disalin sementara ke folder aplikasi dan dihapus saat berhenti. File asli tidak dihapus.
- **HP ikut mengambil**: Terima › **Dibagikan di sekitar** (laptop dan HP lain) → **Lihat** / **Kode** → unduh satu-satu, "Unduh N" foto, atau **Unduh semua**; teks tampil dengan **Salin** (tautan bisa diketuk). Foto ke Galeri, lainnya ke Download › DropBridge; tercatat di Baru masuk.
- Laptop: ikon HP di halaman `/bagi` bila yang membagikan HP; selebihnya hanya naik nomor versi.

## Bagikan ke sekitar, tahap 1: laptop (PC 4.3.0 · Android 4.3.0)

- **Terima › Bagikan ke sekitar…**: taruh file dan/atau teks (mis. sandi Wi-Fi tamu, tautan rapat) di Wi-Fi ini selama **10 mnt / 30 mnt / 1 jam / sampai dihentikan**. Orang lain mengambil sendiri; tidak ada yang dikirim ke siapa pun.
  - Siapa boleh mengambil: **Perangkat tepercaya saja** (bawaan) · **Semua yang ada di Wi-Fi ini** · **Dengan kode** 4 angka (diumumkan lisan; tepercaya tidak perlu kode; 5× salah = diblok sebentar).
  - Kartu "Sedang dibagikan": sisa waktu, siapa mengambil, **+10 mnt / + Tambah / Hentikan**, QR + alamat `…:8000/bagi` untuk teman tanpa aplikasi (iPhone juga bisa).
  - File dari jendela DropBridge dibagikan langsung dari tempatnya (tidak disalin); dari browser biasa disalin sementara ke `data/share` dan dihapus saat berhenti. **File asli tidak pernah dihapus.**
- **Terima › Dibagikan di sekitar**: laptop lain yang sedang membagikan muncul di sini → **Lihat** (salin teks, unduh satu-satu) atau **Unduh semua**. Unduhan masuk ke folder baru **Dibagikan › nama perangkat** di lokasi simpan; folder lain tidak disentuh.
- Perbaikan: kotak **Baru masuk** di Terima laptop kosong sejak 4.2.14 bila ada kiriman (sisa bug bahasa).
- HP: menyusul di 4.3.1. Android hanya naik nomor versi.

## Bahasa English di HP (PC 4.2.15 · Android 4.2.15)

- **Aplikasi Android dua bahasa**: Pengaturan › Tampilan › **Bahasa: Ikuti HP · Indonesia · English**. Ikuti HP: bahasa HP Indonesia → Indonesia, selain itu → English.
  - HP yang diperbarui dari versi lama tetap Indonesia; pasang baru mengikuti bahasa HP.
  - Pesan dari laptop ikut diterjemahkan di HP.
- **Nama file otomatis** mengikuti bahasa: `Foto 01` / `Photo 01`, hanya untuk kiriman baru. Folder dan file yang sudah ada tidak disentuh.
- **Halaman untuk HP tanpa aplikasi** (kirim/terima lewat QR) dan **halaman unduh APK** mengikuti bahasa browser HP teman.
- Laptop: hanya naik nomor versi.

## Tab di bawah (dock) + bahasa English (PC 4.2.14 · Android 4.2.14)

- **Laptop: tab pindah ke dock** di tengah bawah, seperti di HP. Bisa dikembalikan: Pengaturan › Perangkat ini › **Letak tab: Atas / Bawah (dock)**. Di layar sempit (browser HP) tetap bilah bawah seperti biasa.
- **Bahasa: Ikuti sistem · Indonesia · English** (Pengaturan › Perangkat ini). Ikuti sistem: bahasa sistem/browser Indonesia → Indonesia, selain itu → English.
  - Berlaku untuk halaman web laptop, pesan dari server, menu tray dan notifikasi laptop. Installer Windows memilih sendiri sesuai bahasa Windows.
  - Laptop yang diperbarui dari versi lama tetap Indonesia; pasang baru mengikuti bahasa sistem.
  - Browser tamu (HP lain yang membuka alamat laptop) mengikuti bahasa browsernya sendiri.
- Aplikasi Android, halaman tamu HP dan halaman unduh APK menyusul di 4.2.15. Android ikut naik nomor versi.

## Daftar kirim: favorit + di sekitar (PC 4.2.13 · Android 4.2.13)

- **Kirim › Ganti** sekarang berisi tiga bagian:
  - **★ Favorit & tepercaya**: perangkat tepercaya yang terjangkau, ditambah favorit walau sedang tidak terjangkau. Kiriman ke favorit yang mati masuk antrean (laptop) atau titip (HP), lalu terkirim sendiri.
  - **Di sekitar**: perangkat beraplikasi di Wi-Fi ini yang belum tepercaya. HP: penerima ditanya Terima/Tolak dulu. Laptop: sambung sekali dengan kode 4 angka.
  - **HP tanpa aplikasi**: lewat QR, seperti sebelumnya.
- Tepercaya yang bukan favorit dan tidak terjangkau disembunyikan; jumlahnya tampil di baris "N perangkat tidak terjangkau" (ketuk → Perangkat).
- **★ Favorit**: tahan baris di lembar itu, atau Perangkat › ⋮ › Jadikan favorit. Tujuan utama otomatis favorit.
- Hanya Android berubah; laptop ikut naik nomor versi.

## Bagikan aplikasi + Pengaturan dirapikan (PC 4.2.12 · Android 4.2.12)

- HP: **Pengaturan › HP ini › Bagikan aplikasi** menampilkan QR. Teman scan dengan kamera, lalu mengunduh dan memasang DropBridge langsung dari HP ini (APK yang terpasang, ±1 MB, tanpa internet). Teman beda Wi-Fi: **Buat Wi-Fi dari HP ini** (2 QR). Bagian **Yang mengunduh** menunjukkan kemajuan tiap HP. Berbagi berhenti saat layar ditutup.
- Pengaturan HP jadi 4 kelompok: Tampilan · Pengiriman · HP ini · Tentang. Baru di HP ini: **Notifikasi** (status izin + Izinkan) dan **File sementara** (ukuran + Bersihkan; antrean dan titipan yang menunggu tidak ikut terhapus). Versi HP + laptop jadi satu baris. Tombol Keluar dihapus (sudah ada di Perangkat › ⋮ › Putus).
- Laptop: Pengaturan punya kelompok **Bagikan › Aplikasi Android** (membuka QR di Perangkat › Pasang aplikasi); Panduan awal pindah ke Tentang.

## Perbaikan Teks di laptop (PC 4.2.11 · Android 4.2.11)

- Tombol **Teks** di tab Kirim laptop kembali membuka lembar Teks lengkap: kolom tulis + daftar semua teks (termasuk dari HP) dengan Salin, Pilih sebagian, Hapus. **Pilih tujuan** = kirim teks ke perangkat yang diketuk.
- Android tidak berubah (hanya ikut nomor versi).

## Hasil audit keamanan (PC 4.2.10 · Android 4.2.10)

- Sebelum mengirim, laptop dan HP meminta perangkat tujuan membuktikan bahwa ia benar perangkat Tepercaya itu (tanpa rahasia sambungan dikirim). Perangkat lain di Wi-Fi yang sama tidak bisa lagi menyamar untuk mencegat kiriman atau mengubah nama.
- Laptop menolak kiriman dengan pesan jelas bila disk hampir penuh.
- Batas sambungan sekaligus di HP dan laptop; halaman laptop tidak bisa dimuat di dalam halaman lain.
- Tampilan tidak berubah. Perangkat versi lama tetap bisa tersambung.

## Muat ulang di semua tab + cara masuk lama dibuang (PC 4.2.9 · Android 4.2.9)

- Ikon ↻ di kepala layar ada di keempat tab (HP dan laptop): Perangkat = cari ulang, Kirim = cek sambungan + folder, Terima = status + Baru masuk, File = seperti dulu. Tombol "Cari lagi"/"Muat ulang" kecil di dalam halaman dihapus.
- Aplikasi HP tidak lagi masuk ke laptop dengan PIN dan tidak lagi mengambil kiriman lewat kotak kiriman lama. HP yang masih PIN (belum naik kelas) melihat kartu **Laptop perlu disambung ulang** → sambung sekali dengan kode 4 angka.
- PIN tetap ada untuk HP **tanpa** aplikasi (browser) di halaman Terima laptop.
- Hapus/kembalikan Teks dan ganti nama HP kini juga lewat sambungan kode.

## Titip kiriman HP ke HP (PC 4.2.8 · Android 4.2.8)

- Kirim ke HP tepercaya yang sedang tidak terjangkau → ditawari **Titipkan**: file disalin ke HP pengirim dan terkirim sendiri saat HP tujuan terlihat lagi (juga saat aplikasi ditutup), lalu muncul notifikasi dan salinannya dihapus.
- Kiriman yang terputus di tengah jalan: sisa file bisa dititipkan.
- Perangkat › Kelola perangkat: baris HP menampilkan "⏳ Titip N file"; ketuk untuk melihat daftar, hapus satu, Batalkan semua, atau Coba sekarang.
- Hanya untuk perangkat tepercaya; kirim sekali (ditanya Terima/Tolak) tetap langsung.

## Terima = pintu bagi pengirim, Perangkat = yang beraplikasi (PC 4.2.7 · Android 4.2.7)

- Aturan: "ada yang mau kirim ke saya" → **Terima**; "saya mau menyambung perangkat" → **Perangkat**.
- Laptop: QR + PIN untuk HP tanpa aplikasi pindah dari Perangkat ke Terima; kartu Tambah perangkat di Perangkat hanya untuk yang beraplikasi (Beraplikasi · Dari luar jaringan · Pasang aplikasi).
- HP: "Cara lain menyambung…" jadi "Tambah perangkat…" dengan penjelasan Sambung + kode 4 angka; Terima menjelaskan pengirim cukup memilih nama HP ini di Kirim.
- Sesi PIN dari aplikasi HP membawa id dbp/1 (`peer`), jadi baris PIN dan Tepercaya dicocokkan lewat id, bukan nama.

## Nama laptop + Salin info masalah (PC 4.2.6 · Android 4.2.6)

- Nama laptop yang diatur di Terima kini dipakai di `/api/info` (`pc_name`) dan jawaban pencarian lama; HP ikut menyimpan nama baru saat mencari.
- Pengaturan › Tentang › **Salin info masalah** (HP dan laptop): versi, status, antrean, 10 kejadian terakhir, tanpa PIN/token/isi file. Laptop: `GET /api/diag` (hanya dari laptop itu).

## Perangkat jadi halaman pertama (PC 4.2.5 · Android 4.2.5)

- Urutan menu HP dan laptop: **Perangkat · Kirim · Terima · File**; keduanya terbuka di Perangkat.
- Perangkat hanya menampilkan yang terjangkau sekarang; semua tepercaya ada di **Kelola perangkat** (HP: layar sendiri; laptop: `#/perangkat/kelola`).
- HP: kartu pembaruan aplikasi pindah dari Kirim ke Perangkat.
- Pudar + lipat 30 hari (4.2.4) diganti Kelola perangkat. Kirim tetap bisa memilih tepercaya yang tidak terjangkau (masuk antrean).

## Satu warna, satu daftar (PC 4.2.4 · Android 4.2.4)

- Ungu "mode HP lain" diganti hijau tosca di HP, laptop, dan halaman browser teman.
- HP: layar "HP tanpa aplikasi" satu arah — dari tab Terima hanya menerima, dari Kirim hanya membagikan.
- Perangkat tepercaya yang tidak terjangkau tetap tampil, dipudarkan dengan "terlihat … lalu"; lebih dari 30 hari dilipat (HP dan laptop).
- Laptop: halaman Perangkat satu daftar (aplikasi + HP/browser lewat PIN; HP yang sama tidak muncul dua kali); peta tata surya dihapus.
- Laptop: di Kirim, HP lama dan browser ikut tampil; laptop memilih jalur sendiri (langsung, atau dititipkan lewat kotak kiriman).
- Laptop: "Baru masuk" disimpan di `data/inbox.json`, tidak hilang setelah laptop dinyalakan ulang.

## Tab Terima di HP (PC 4.2.3 · Android 4.2.3)

- HP kini punya 4 tab seperti laptop: **Terima · Kirim · File · Perangkat** (aplikasi tetap terbuka di Kirim).
- Tab Terima: nama HP ✎, status siap menerima, Tolak / Tanya dulu, saklar "Terima juga saat aplikasi ditutup", permintaan dijawab langsung, file yang sedang masuk, daftar **Baru masuk** (dari laptop, HP lain, dan browser), serta Terima dari HP tanpa aplikasi. Titik merah di tab saat ada yang baru.
- Setiap fungsi di satu tempat: Pengaturan tinggal Tampilan, Pengiriman, Tentang; tombol "Tambah perangkat" di Kirim dihapus; saklar lama "Terima file dari laptop" ikut saklar Terima. Di laptop, nama dan "Dari yang belum dikenal" hanya di halaman Terima; tombol "Atur perangkat" di Kirim dihapus.

## Perbaikan (PC 4.2.2 · Android 4.2.2)

- Laptop: tab Perangkat kembali di atas, sama dengan HP.
- HP: versi laptop dan tawaran update aplikasi terbaca ulang sendiri setelah laptop diperbarui.

## Rapikan Perangkat HP, Selamat datang sekali (PC 4.2.1 · Android 4.2.1)

- Laptop: halaman Selamat datang hanya saat pertama dipasang; setelah update langsung ke Terima dengan pesan "Diperbarui ke …". Dibuka lagi lewat Pengaturan › Panduan awal.
- HP: tab Perangkat jadi 3 kotak (HP ini · Tepercaya · Sekitar). Ketuk perangkat = kirim, ⋮ = pilihan lain. "Cara lain menyambung": Buat Wi-Fi, Gabung Wi-Fi HP lain, Isi alamat manual, Terima dari HP tanpa aplikasi.
- HP tanpa aplikasi: tab Kirim › "HP lain tanpa aplikasi". Satu jaringan = 1 QR; tanpa jaringan HP membuat Wi-Fi sendiri (2 QR). Teman Android bisa memasang aplikasi langsung dari HP pengirim.
- Dua HP beraplikasi yang sudah disambung bisa saling kirim lewat Tailscale dari beda tempat.

## HP ikut menerima (PC 4.2.0 · Android 4.2.0)

- **HP beraplikasi menerima kiriman** dari laptop dan dari HP lain (dbp/1, server kecil di HP, port 8100–8110).
  - Juga saat aplikasi ditutup: notifikasi tetap "DropBridge siap menerima" (wajib di Android). Bisa dimatikan di
    Pengaturan › Terima; HP lalu hanya menerima selama aplikasi terbuka. Menyala lagi sendiri setelah HP restart.
  - Belum dikenal: ditanya Terima/Tolak (lembar di aplikasi, atau tombol di notifikasi). Pilihan Tolak / Tanya dulu
    di Pengaturan › Terima. Tepercaya: langsung masuk. Batas dari yang belum dikenal 2 GB.
  - File masuk: foto ke Galeri (Pictures › DropBridge), lainnya Download › DropBridge. HP tidak punya pilihan folder.
  - Daftar: Pengaturan › File yang masuk (juga kartu "… dari …" di tab Kirim). Teks: notifikasi dengan tombol Salin.
- **Antar-HP**: tab Perangkat › bagian **HP lain** (Kirim, Sambung, Putus). Sambung antar-HP memakai kode 4 angka.
- **Laptop**: HP 4.2 ikut tampil di tab Kirim (HP 4.1 belum, karena belum punya penerima).
- **Riwayat Teks** juga untuk HP yang disambung dengan kode (`GET /dbp/1/clips`).
- Jalur lama khusus aplikasi (PIN, kotak kiriman laptop → HP) **belum dihapus**: HP gudang masih memakainya.

## Laptop ala LocalSend, pembaruan HP dari laptop (PC 4.1.1 · Android 4.1.1)

- **Laptop dibuka di Terima**. Tab di jendela laptop: **Terima · Kirim · File** (Pengaturan di ikon kanan atas).
  - Terima: nama laptop (✎ untuk ganti), "Siap menerima" atau kemajuan kiriman masuk, pilihan kiriman dari yang
    belum dikenal (**Tolak / Tanya dulu**), permintaan Terima/Tolak sebagai kartu, folder simpan, Baru masuk.
  - Kirim: pilih File / Teks / Tempel (atau tarik file, Ctrl+V), lalu ketuk laptop tujuan; file juga bisa ditarik
    langsung ke baris laptop tujuan. Tab Perangkat lama lewat tombol **Atur perangkat**.
  - File: seperti sebelumnya; tarik file ke sini = simpan di folder laptop ini.
  - Browser di HP dan aplikasi Android tidak berubah.
- **Pilih file** di jendela laptop memakai pemilih file milik DropBridge (pemilih bawaan WebView2 kadang terbuka
  diperkecil di pojok layar, sehingga tombol terasa tidak bekerja).
- **Pembaruan laptop**: dicek 30 detik setelah menyala, lalu tiap 6 jam, dan saat Pengaturan dibuka. Bila ada versi
  baru: kartu di halaman utama + titik oranye di Pengaturan. Pemasangan menunggu kiriman yang sedang masuk selesai.
- **Pembaruan HP dari laptop**: aplikasi melihat APK di laptop yang tersambung; bila lebih baru, muncul kartu
  "Versi baru tersedia" di tab Kirim (juga di Lainnya › Tentang). Satu ketukan **Update** di layar Android tetap perlu.
  Izin "Instal aplikasi tak dikenal" diminta sekali.
- **Kunci tanda tangan APK tetap**: `Android-App/kunci/dropbridge.keystore` (tidak ikut Git). Simpan cadangannya;
  hilang = HP harus hapus aplikasi dulu sebelum bisa memasang versi baru.

## HP ikut cara baru (PC 4.1.0 · Android 4.1.0)

- **Tanpa sambung ulang**: HP yang sudah masuk dengan PIN otomatis jadi **Tepercaya** di laptop (4.1) saat aplikasi
  diperbarui. Hak ikut yang lama: Penuh → semua kecuali Kelola; Hanya kirim → kirim, pilih folder, buat folder.
  Alur foto gudang tidak berubah. Laptop yang masih 3.x tetap dipakai dengan PIN seperti biasa.
- Tab **Ekosistem** di aplikasi jadi **Perangkat**: kelompok **Tepercaya** dan **Sekitar · belum dikenal**,
  lalu **Browser tanpa aplikasi** (QR). Peta tata surya lewat **Tampilan peta**.
- **Sambung dari HP** dengan kode 4 angka yang sama di dua layar (laptop menekan Sambung dan memilih hak).
  Tombol **Pakai PIN** tetap ada. Laptop yang disambung dengan kode bisa dikirimi (antrean, Foto kecil, nama Foto ##,
  folder) dan dijelajah tanpa PIN.
- **Kirim file sekali** ke laptop belum dikenal: laptop itu ditanya Terima/Tolak, file masuk folder **Masuk**.
- Kiriman yang putus di tengah lanjut dari byte terakhir walau HP membuat tawaran baru.
- Belum lewat sambungan kode (menyusul 4.2): riwayat Teks, kiriman laptop→HP. Laptop dengan PIN tetap punya keduanya.
- Di web laptop, HP Tepercaya tampil di daftar tanpa tombol Kirim/Lihat isi (HP menerima mulai 4.2).

## DropBridge 4.0: semua perangkat setara (PC 4.0.0 · Android 4.0.0)

Mirip LocalSend, tapi kelebihan DropBridge tetap ada (pilih folder tujuan, lihat isi, buat folder, antrean).
Aturan lengkap ada di `design/protocol.md` (protokol `dbp/1`).

- Tab **Ekosistem** berganti nama jadi **Perangkat**. Tab Home, mode host/tamu, dan kode tamu dihapus.
- **Laptop & aplikasi** berisi dua kelompok: **Tepercaya** (sudah disambung) dan **Sekitar · belum dikenal**
  (DropBridge 4 lain di Wi-Fi ini). Tombol: Kirim, Lihat isi, Hak, Sambung, Putus. Bisa juga **Sambung lewat alamat**.
- **Sambung**: kedua layar menampilkan **kode 4 angka yang sama**. Pengirim menekan **Kode cocok**, penerima menekan
  **Sambung** dan memilih hak (kirim tanpa ditanya, pilih folder, lihat, unduh, buat folder; kelola mati bawaan).
- **Kiriman dari yang belum dikenal**: penerima ditanya **Terima / Tolak**; file masuk ke folder **Masuk**, maks 2 GB.
  Bisa dimatikan lewat centang "Terima kiriman dari perangkat yang belum dikenal".
- **Antrean laptop**: kiriman ke perangkat Tepercaya yang sedang mati disimpan dan dikirim sendiri saat terjangkau
  (sampai 7 hari). Menggantikan jalur lama `/api/remote`.
- Nama bawaan = nama komputer, bisa diganti lewat **Ganti nama**. Peta tata surya tetap ada lewat **Tampilan peta**.
- HP dan browser tetap masuk dengan PIN seperti biasa (bagian **HP & browser (PIN)**). Aplikasi Android ikut 4.0.0
  tanpa perubahan fitur; kirim dan jelajah lewat `dbp/1` menyusul di 4.1.
- Kedua laptop harus 4.0. Laptop 3.x tidak terlihat di daftar Sekitar.
- Uji otomatis: `python tools/test_dbp.py` (dua server sungguhan, 36 butir) dan `python tools/test_security.py`.

## Alamat saat VPN dan izin perangkat (PC 3.4.1 · Android 3.4.1)

- Link dan QR hanya menawarkan alamat Wi-Fi/LAN asli; alamat VPN dan adapter virtual disembunyikan. Bila VPN-nya sendiri memblokir jaringan lokal, aktifkan "izinkan akses LAN" di VPN atau matikan sementara.
- Tiap perangkat yang diizinkan diberi rahasia sendiri; kode perangkat saja tidak cukup. Laptop lain perlu ditekan **Izinkan** sekali lagi, dan kedua laptop harus sama-sama 3.4.1.
- **Keluarkan semua** kini juga mencabut perangkat dan tamu yang sedang offline.
- Laptop tamu bisa mengirim walau sambungannya sudah kedaluwarsa (masuk lagi otomatis).
- Uji otomatis: `python tools/test_security.py`.

## Mode laptop tamu (PC 3.4.0, dihapus di 4.0)

- Tab **Home** memilih peran laptop: **host** (seperti biasa) atau **tamu**.
- Di laptop host, tab **Ekosistem** menampilkan **Kode tamu baru** (6 angka, sekali pakai, 10 menit). Laptop tamu memasukkan alamat host dan kode itu, lalu tersambung.
- Hak tamu diatur host: **Hanya kirim**, **Lihat**, atau **Lihat dan unduh**. Tamu tersambung lagi sendiri sampai host menekan Putuskan.
- Selama jadi tamu, laptop itu tidak menerima HP atau laptop lain.

## Jalur kirim, Jeda dan Lanjut (PC 3.3.3 · Android 3.3.3)

- **Jaringan lokal didahulukan**: HP memakai alamat Wi-Fi/hotspot lebih dulu; Tailscale hanya cadangan. Saat pengiriman lewat Tailscale lalu HP masuk Wi-Fi atau hotspot menyala, pengiriman pindah ke jalur lokal sendiri (file yang sedang jalan dilanjutkan dari byte terakhir). Selama aplikasi terbuka, pindahnya langsung; di latar belakang lewat kirim otomatis.
- **Jeda / Lanjut**: di layar Antrean dan di notifikasi. Jeda menghentikan pengiriman tanpa mengubah antrean dan tidak ada yang mengirim sendiri sampai Lanjut.
- **Cari jalur terbaik**: di layar Antrean dan notifikasi; memilih jalur ulang tanpa menyentuh antrean. Layar Antrean menampilkan jalur yang dipakai.
- **Banyak file kecil lebih cepat**: pemeriksaan sesi dan alamat PC tidak diulang tiap file (dicek ulang tiap ±20 detik), file di bawah 5 MB langsung dikirim tanpa tanya posisi dulu: dari 4 permintaan per file jadi 1.

## Pembaruan dari GitHub (PC 3.3.2 · Android 3.3.2)

- **Pengecekan**: DropBridge di laptop (Windows `.exe` dan Linux `.deb`) mengecek rilis terbaru di GitHub Releases sekitar 30 detik setelah jalan, lalu tiap 12 jam. Tanpa internet: dilewati tanpa pesan. Matikan dengan `"update_check": false` di `config.json`; tombol **Cek sekarang** tetap bisa dipakai.
- **Tampil di**: Pengaturan › Tentang (hanya di laptop, tidak di HP), satu notifikasi per versi, dan item "Perbarui ke …" di menu tray.
- **Perbarui sekarang**: mengunduh file untuk sistem itu, memeriksa SHA-256 terhadap berkas `.sha256` di rilis yang sama, lalu memasang.
  Windows: `Setup.exe` dijalankan senyap dengan izin administrator (UAC); installer menutup lalu membuka DropBridge lagi. Linux: `pkexec` + `apt` (kotak kata sandi sistem), dijalankan oleh proses terpisah karena paket menghentikan DropBridge yang sedang jalan.
- **Pengaman**: tanpa `.sha256` tidak dipasang otomatis (hanya tautan ke halaman rilis); unduhan hanya dari repo ini lewat HTTPS; versi di nama file harus sama dengan versi rilis dan lebih baru; versi dari kode (`start.bat`/`start.sh`) tidak memasang sendiri.
- **Setiap rilis** (setelah `git push`): `build_semua.bat` lalu `rilis_github.bat`, semuanya dari Windows. `build_semua.bat` membuat APK, Setup.exe, dan `.deb` Linux (skrip `PC-App/tools/build_deb.py`, tanpa Linux/WSL); `rilis_github.bat` mengunggah semuanya ke satu rilis. `build_deb.sh` dan `rilis_github.sh` di Linux masih bisa dipakai, hasilnya sama. Perlu sekali: GitHub CLI (`gh auth login`). Catatan rilis (butir `- ...`) di `Rilis\catatan-<versi>.md` tampil di kartu pembaruan.
- Versi pertama yang punya fitur ini (3.3.2) harus dipasang manual sekali; pembaruan berikutnya bisa dari aplikasi.

## Antrean per folder, nama file, folder bawaan (PC 3.3.1 · Android 3.3.1)

- **Antrean per folder**: tiap folder satu baris (nama, jumlah file + ukuran, status Menunggu/Mengirim). Ketuk untuk buka atau tutup; "Buka semua / Ciutkan semua" di atas daftar. Satu folder langsung terbuka, dua atau lebih tertutup. Ganti folder dan Hapus folder ini ada di dalam folder yang terbuka. Folder yang sedang mengirim menampilkan progres di barisnya saat tertutup.
- **Nama file** (kartu baru di Kirim ke…): **Asli** (bawaan), **Otomatis** (Foto 01, Nama folder 01, atau Tanggal 01), atau **Sendiri** (nama dasar + nomor, atau ubah satu per satu; ekstensi tidak bisa terhapus). Pilihan Asli/Otomatis dan polanya diingat; Sendiri hanya untuk kiriman itu. Bawaan juga bisa diatur di Pengaturan › Pengiriman › Nama file bawaan; berlaku untuk Foto langsung dan Pilih file.
- **Nomor diberikan PC** saat file sampai (`seq` di `/api/files/upload-raw`): lanjut dari nomor terbesar di folder tujuan, jadi tetap benar walau PC mati saat difoto. Di Antrean nama tampil "Foto ##.jpg". Nama folder ber-garis-miring memakai bagian terakhirnya; karakter terlarang Windows dibersihkan. Kiriman yang diulang tidak tersimpan dua kali (isi file dibandingkan dengan semua file seukuran di folder itu).
- **Folder bawaan**: layar Kirim selalu dibuka dengan **Tanpa folder**. Pengaturan › Pengiriman › Folder bawaan: Tanpa folder (bawaan), Terakhir dipakai, atau Folder tertentu. Folder tertentu yang sudah tidak ada di PC kembali ke Tanpa folder. "Terakhir dipakai" tetap ada di lembar Pilih folder.

## Satu pintu kirim dan Ekosistem (PC 3.3.0 · Android 3.3.0)

- Tab Hubungkan sekarang bernama **Ekosistem** (ikon orbit); ikon Kirim jadi pesawat kertas. Web, Windows, Linux, dan aplikasi sama.
- Aplikasi: **Kirim › Ganti → Kirim ke mana?** berisi Laptop dan **HP tanpa aplikasi (Bagikan lewat QR)**. Saat memilih QR, kartu tujuan langsung menampilkan QR, kode, alamat, tombol "Pilih file untuk dibagikan", dan daftar HP tamu.
- Ketuk planet di Ekosistem › **Kirim ke sini**: tab Kirim terbuka dengan tujuan itu (planet tamu: Bagikan file ke HP ini).
- Laptop tujuan tidak terjangkau saat Foto langsung / Pilih file: muncul peringatan, file bisa masuk antrean dan terkirim sendiri nanti.
- Berikutnya (3.4.0): HP ke HP lewat aplikasi (sambung sekali dengan kode, antrean ke HP, mode Selalu menyala).

## Status laptop dan tamu (PC 3.2.1 · Android 3.2.1)

- Aplikasi mengecek laptop tujuan tiap 10 detik selama terbuka. Gagal 2 kali = "tidak terjangkau · terakhir HH.mm"; pulih sendiri saat laptop kembali.
- HP yang masuk lewat browser ke "Berbagi dengan HP lain" tampil sebagai tamu (mis. "HP Android · Chrome") di peta dan di bagian HP lain. Tidak ada identitas yang disimpan; hilang 2 menit setelah halamannya ditutup atau saat berbagi dimatikan.
- Judul tab Hubungkan menampilkan status laptop; status berbagi ("Berbagi aktif · kode") pindah ke bagian HP lain.

## Kirim ke laptop lain dan ke HP (PC 3.2.0 · Android 3.2.0)

- **Tujuan kirim di laptop**: kartu tujuan di Home laptop punya baris KE + tombol **Ganti** → "Kirim ke mana?":
  Laptop ini (bawaan), laptop DropBridge lain di Wi-Fi ini, atau HP yang pernah tersambung.
- **Laptop lain**: pertama kali masukkan PIN laptop itu; laptop itu menekan Izinkan (hak bawaan Hanya kirim).
  Kolom folder dan Pilih folder memakai folder di laptop tujuan. File diteruskan oleh DropBridge laptop ini
  (`/api/remote/*`, token disimpan di data/peers.json). Juga dari Hubungkan › planet laptop › Kirim ke sini.
- **HP**: file ditaruh di kotak kiriman (data/outbox, `/api/outbox/*`). Aplikasi mengambilnya sendiri (tiap ±10 detik
  saat terbuka, ±15 menit di latar belakang), menyimpan ke Download/DropBridge, dan memberi notifikasi. Bisa dimatikan
  di Pengaturan › Terima file dari laptop. HP lewat browser melihat kartu "Ada file dari laptop" dengan tombol Unduh.
  Laptop melihat status tiap file: menunggu diambil / diterima. Yang tidak diambil 7 hari dibuang.
- **File yang sudah di HP (aplikasi)**: tanda ikon di tab File (centang hijau = sudah di HP, panah oranye = versi baru
  di laptop, cincin = sedang diunduh). Ketuk: Pasang (APK) / Buka, Buka lokasi file, Bagikan, Unduh ulang.
  Pasang APK memerlukan izin "Pasang aplikasi dari DropBridge" (ditanya sekali oleh Android).

## Hubungkan sebagai tata surya (PC 3.1.0 · Android 3.1.0)

- **Laptop dan browser**: matahari = laptop. Orbit dalam = perangkat aktif sekarang, tengah = pernah tersambung,
  luar = menunggu izin atau laptop DropBridge lain di Wi-Fi ini, putus-putus = lewat internet (Tailscale).
  Warna: putih = laptop (lencana W/L), teal = aplikasi Android, abu = browser, kuning = menunggu izin,
  cincin = hanya kirim. Ketuk planet untuk detail: ubah hak, putuskan, izinkan/tolak, atau buka laptop lain.
- **Aplikasi Android**: matahari = HP ini, planet = laptop (tersimpan, di Wi-Fi ini, atau baru). Ketuk untuk
  "Jadikan tujuan kirim", "Buka File di PC ini", atau "Lupakan PC". Cari ulang tiap 20 detik saat terbuka.
- Tombol **Peta / Daftar** selalu ada. Peta berputar pelan (60-200 detik per putaran) dan berhenti saat tidak
  terlihat, saat "kurangi gerak"/animasi HP dimatikan, mode hemat baterai, atau baterai laptop di bawah 20%.
- Permintaan izin HP baru muncul sekali sebagai jendela; setelah itu bisa dijawab dari kartu di samping peta.
- Laptop lain dicari lewat siaran UDP yang sama dengan pencarian HP (`GET /api/peers`, disimpan 15 detik).

## Cara pakai

**Pemakaian sehari-hari (versi terpasang):** pasang `DropBridge-Setup-<versi>.exe`, lalu buka **DropBridge** dari
Start Menu. Begitu dibuka, laptop langsung jadi server: HP bisa mengirim lewat Wi-Fi yang sama atau Tailscale.

- Jendela DropBridge berisi halaman yang sama dengan web di HP dan aplikasi Android (Kirim, File, Hubungkan, Pengaturan).
- Tombol **X** menyembunyikan jendela ke **ikon di dekat jam**; DropBridge tetap jalan supaya HP masih bisa mengirim.
  Berhenti total: klik kanan ikon > **Berhenti**.
- Saat Windows menyala, DropBridge jalan diam-diam di ikon tray (pilihan di installer atau menu tray).
- Dibuka lagi saat sudah jalan: jendela yang ada dimunculkan, tidak ada salinan kedua.
- Notifikasi Windows saat file masuk ("4 file masuk ke TRHU-4134291 › 30-1"); klik ikon tray untuk membuka foldernya.
- Pengaturan dan data ada di `%LOCALAPPDATA%\DropBridge`. Pengaturan versi lama (sebelum 2.4.1, tersimpan di
  `C:\DropBridge\config.json`) dipindahkan otomatis saat pertama jalan, jadi HP tidak perlu dihubungkan ulang.
- Pertama kali dibuka (dan setelah update) muncul halaman **Selamat datang**: folder penyimpanan, QR untuk HP, dan QR
  untuk mengunduh aplikasi Android dari laptop ini.

**Saat mengembangkan (dari kode):**

1. Pasang Python 3.10+ dari python.org (centang **Add python.exe to PATH**). Sekali saja.
2. Klik dua kali **PC-App\start.bat**. Pertama kali akan memasang paket otomatis, lalu membuka jendela DropBridge yang sama
   seperti versi terpasang (`desktop.py`). Catatan server ada di `%LOCALAPPDATA%\DropBridge\data\server.log`.
3. Ingin jendela hitam seperti dulu? Jalankan `start.bat konsol`. Jendela itu menampilkan **alamat** dan **PIN**. Contoh:
   ```
   Di HP     : http://192.168.1.5:8000
   PIN       : 483920
   ```
4. Di HP, buka alamat itu di browser (Chrome/Safari), masukkan PIN. Selesai.

Di PC, buka `http://localhost:8000` untuk memakai halaman yang sama.

### Firewall Windows (penting)
Saat pertama kali jalan, Windows menanyakan izin untuk Python. **Centang "Private networks"**
lalu Allow. Jika terlewat: Windows Security > Firewall > Allow an app > izinkan Python di Private.
Pastikan juga Wi-Fi di PC bertipe **Private** (bukan Public).

## Fitur (v2)

- **Pengiriman bisa dilanjutkan**: dari aplikasi Android, kiriman yang putus di tengah (Wi-Fi gudang tidak stabil) dilanjutkan dari bagian yang sudah sampai, bukan dari nol. Sisa kiriman yang tidak pernah selesai dihapus otomatis setelah 3 hari.
- **Tidak ada file ganda**: bila file yang isinya persis sama sudah ada di folder itu, kiriman dilewati (tidak jadi `foto (1).jpg`). Web menampilkan "Sudah ada di ...".

**Tampilan:** tiga menu yang sama di PC, HP, dan aplikasi Android. **Kirim** (folder tujuan, Pilih file, kecilkan foto, tautan Kirim teks), **File** (cari, daftar atau kotak, isi folder) dan **Hubungkan** (QR agar HP lain masuk, perangkat terhubung). Nama perangkat dan Keluar ada di ikon pengaturan di kanan atas. Di PC menunya di atas; di HP menunya di bawah layar.

- Login PIN (percobaan salah dibatasi: 5x, lalu kunci 60 detik)
- **Folder per barang/dokumen, bisa bertingkat** (maks. 3 tingkat): ketik `TRHU-4134291/30-1` atau pilih lewat ikon folder di kolom tujuan
  (panel **Pilih folder**: masuk ke subfolder, buat folder baru, pilih). Folder dibuat otomatis saat file pertama dikirim.
  Di halaman File: ikon **folder+** membuat folder di tempat itu, subfolder tampil di atas file, jejak lokasi `File › A › B`
  bisa diketuk. Jumlah file folder induk menghitung isi subfolder; ZIP ikut membawa subfolder.
  Folder yang berisi subfolder tidak bisa dihapus dari HP (hapus subfoldernya dulu).
- Kotak "Kirim ke folder": saran dari folder yang ada, chip folder terbaru, peringatan "Mirip dengan ..."
  jika nama hampir sama dengan folder lain (mencegah salah ketik), dan folder terakhir diingat.
- Kirim banyak foto/file sekaligus dari HP, dengan progress per file. Kualitas foto asli, nama file asli.
  File diurutkan menurut waktu foto aslinya (terlama dulu). Unggahan dikirim mentah dan langsung ditulis ke disk (cepat).
- Lihat isi folder sebagai kotak thumbnail; pratinjau dengan geser/panah; **Pindah** dan **Hapus** per file.
- Dari HP: buat folder dan subfolder, ganti nama folder, hapus folder (dengan konfirmasi yang menyebut jumlah file), unduh folder sebagai ZIP.
- Di PC: seret file ke halaman (masuk ke folder yang tertulis di kotak), atau tempel gambar dengan Ctrl+V.
- Kirim teks atau link antar perangkat.
- **Identitas perangkat**: tiap perangkat diberi nama saat pertama masuk. Tombol **Perangkat** menampilkan siapa yang terhubung (nama, jenis, IP, aktif terakhir) dan bisa **Keluarkan** perangkat tak dikenal. Perangkat lain otomatis keluar setelah 8 jam tidak aktif (PC sendiri dikecualikan).
- **Foto otomatis dikecilkan** (4.3.10: batas bisa dipilih, Kompres foto): foto JPG/PNG/WebP di atas batas (bawaan 500 KB; sebelumnya 512 KB) dikecilkan resolusi dan kualitasnya sebelum dikirim (di web dan aplikasi Android), hasilnya JPG di bawah 512 KB. Foto yang sudah kecil tidak diubah. Ada saklar **Kecilkan foto** di web dan di layar "Kirim ke PC" Android; matikan untuk mengirim resolusi penuh (mis. foto liburan). Pilihan terakhir diingat. Batas diatur lewat `photo_max_kb` di `config.json` (web; aplikasi Android memakai 512 KB tetap).
- Hanya menerima koneksi dari jaringan lokal.

Catatan: menghapus folder bersifat **permanen** (tidak masuk Recycle Bin). File yang ditaruh langsung di
folder penyimpanan (tanpa subfolder) muncul sebagai "Tanpa folder". Thumbnail membutuhkan paket Pillow
(terpasang otomatis oleh start.bat saat ada internet).

## Membangun installer (DropBridge-Setup.exe)

Sama seperti `build_apk.bat` untuk Android, `build_exe.bat` membuat "file jadi" untuk PC:

1. Sekali saja: jalankan `PC-App\start.bat` (menyiapkan `.venv`) dan pasang Inno Setup 6: `winget install JRSoftware.InnoSetup`.
2. Bangun APK dulu: **Android-App\build_apk.bat**. Hasilnya `Rilis\DropBridge-<versi>.apk`, dan ikut dibungkus ke installer.
3. Klik dua kali **PC-App\build_exe.bat**. Hasil: `Rilis\DropBridge-Setup-<versi>.exe` (versi dari `PC-App\app\version.py`).
   Tanpa Inno Setup, programnya tetap jadi di `PC-App\dist\DropBridge\DropBridge.exe` dan bisa dicoba langsung.
   Log: `PC-App\build_exe_log.txt`.

Paling mudah: **build_semua.bat** di folder induk menjalankan langkah 2 dan 3 sekaligus.

Installer memasang ke Program Files, membuat pintasan Start Menu, mengizinkan DropBridge di Windows Firewall
(Private dan Public, perlu untuk Tailscale), dan menawarkan jalan otomatis saat Windows menyala. Update: pasang
Setup versi baru di atas yang lama; pengaturan tidak hilang. Exe tidak bertanda tangan digital, jadi Windows
SmartScreen memperingatkan sekali: **Info selengkapnya > Tetap jalankan**.

## Aplikasi Android

Aplikasi Android pendamping (kirim otomatis, mode host, mencari PC otomatis, dan lain-lain) ada di `Android-App/`
(penjelasan di `Android-App/README.md`). Server tidak membutuhkannya untuk berjalan; web sudah cukup.

HP mengunduh APK langsung dari laptop: menu **Hubungkan** > kartu **Aplikasi Android** (QR). APK yang ditawarkan adalah
yang terbaru di `Rilis\` atau yang ikut di installer. Server membalas pencarian dari aplikasi lewat UDP port 47800 (`app/discovery.py`).

## Linux (Mint, Ubuntu, Debian)

Tampilan dan fitur sama dengan Windows: jendela sendiri (WebKitGTK), ikon di panel bawah, notifikasi file masuk,
mulai otomatis saat laptop menyala. Diuji untuk Linux Mint 22 (Xfce/Cinnamon).

**Pasang (sehari-hari):** salin `Rilis/dropbridge_<versi>_amd64.deb` ke laptop Linux, klik ganda, Install.
Atau di terminal: `sudo apt install ./dropbridge_<versi>_amd64.deb`. Buka **DropBridge** dari menu.

**Membangun .deb** (harus di laptop Linux itu sendiri, .deb tidak bisa dibuat di Windows):

```
sudo apt install git python3-venv dpkg-dev        # sekali saja
git clone https://github.com/vikz33/dropbridge.git ~/Dev/DropBridge   # sekali saja; selanjutnya: git pull
cd ~/Dev/DropBridge/PC-App
bash build_deb.sh                                  # hasil: ../Rilis/dropbridge_<versi>_amd64.deb
```

APK Android tidak ikut di Git. Supaya HP bisa mengunduh APK dari laptop Linux, salin `DropBridge-<versi>.apk`
ke folder `Rilis/` sebelum `build_deb.sh` (misalnya kirim dari laptop Windows lewat DropBridge).

**Dari kode** (mencoba pembaruan sebelum membangun .deb): `bash PC-App/start.sh`. Pertama kali dia menawarkan
memasang paket sistem yang kurang (`python3-gi`, `gir1.2-webkit2-4.1`, `gir1.2-ayatanaappindicator3-0.1`,
`libnotify-bin`, `zenity`). `bash start.sh konsol` = server saja di terminal.

Firewall: di Mint `ufw` bawaannya mati. Bila menyala, paket .deb membuka port 8000/tcp dan 47800/udp sendiri.

## Dua laptop atau lebih

Tiap laptop menjalankan DropBridge sendiri dengan PIN sendiri. Aplikasi Android menyimpan semua PC yang pernah
disambungkan: kartu PC di halaman Kirim menampilkan tujuan (mis. "laptop-mint · Linux") dan tombol **Ganti**.
HP selalu mengirim ke PC yang terakhir dipilih; kalau PC itu mati, file menunggu di antrean (tidak dikirim ke PC
lain diam-diam), dan kartunya menyarankan PC lain yang ada di Wi-Fi yang sama.

### Folder kedua laptop selalu sama (opsional, Syncthing)

DropBridge tidak menyinkron antarlaptop. Untuk itu pakai **Syncthing** (gratis, Windows dan Linux,
https://syncthing.net):

1. Pasang Syncthing di kedua laptop (Linux: `sudo apt install syncthing`, lalu buka http://127.0.0.1:8384).
2. Di laptop A: Add Remote Device, masukkan Device ID laptop B. Terima di laptop B.
3. Bagikan folder penyimpanan DropBridge (mis. `Documents\DropBridge` di Windows) ke laptop B, dan di laptop B
   arahkan ke folder penyimpanan DropBridge-nya (mis. `~/Documents/DropBridge`).
4. Nyalakan **File Versioning** (mis. Trash Can, 14 hari) di folder itu, supaya file yang terhapus masih bisa kembali.

Catatan: jangan pakai Syncthing di folder yang juga disinkron OneDrive. Syncthing hanya menerima perangkat yang
kamu setujui (Device ID), jadi orang yang tahu PIN DropBridge tidak bisa ikut sinkron.

## Pengaturan (config.json)

| Kunci | Fungsi |
|---|---|
| `port` | Port server (default 8000) |
| `pin` | PIN login. Kosong = dibuat acak saat pertama jalan. Angka disarankan |
| `shared_dir` | Folder penyimpanan (path absolut; bawaan `Documents\DropBridge`). Lebih mudah diganti lewat **Ganti** |
| `max_upload_mb` | Batas ukuran satu file unggahan |
| `session_hours` | Lama login bertahan |
| `photo_max_kb` | Batas ukuran foto dalam KB; lebih besar dikecilkan di web (default 512, 0 = nonaktif) |
| `idle_hours` | Perangkat lain otomatis keluar bila tidak aktif sekian jam (default 8, 0 = nonaktif) |
| `lan_only` | `true` = tolak koneksi dari luar jaringan lokal |
| `enable_docs` | `true` = buka dokumentasi API di `/docs` |
| `approve_new` | `true` = HP baru harus diizinkan dari laptop walau PIN-nya benar (bawaan). Bisa diubah di Pengaturan |
| `update_check` | `true` (bawaan) = cek pembaruan ke GitHub di latar belakang; `false` = hanya saat menekan Cek sekarang |

Ubah lalu jalankan ulang DropBridge (tray > Berhenti, lalu buka lagi).

## Struktur dan cara mengembangkan

```
Web/                   index.html, app.js, style.css, tokens.css (dibuat dari design/tokens.json), fonts/
Android-App/           proyek Android (Kotlin), build_apk.bat
PC-App/
  start.bat            jalankan dari kode ("start.bat konsol" = jendela hitam)
  desktop.py           versi desktop: jendela sendiri (WebView2), ikon tray, notifikasi, satu instance
  tray.py              nama lama, meneruskan ke desktop.py
  run.py               server saja (dipakai "start.bat konsol"), menampilkan alamat dan PIN
  build_exe.bat        membangun Rilis\DropBridge-Setup-<versi>.exe
  start.sh             Linux: jalankan dari kode ("start.sh konsol" = terminal)
  build_deb.sh         Linux: membangun Rilis/dropbridge_<versi>_amd64.deb
  DropBridge.spec      resep PyInstaller (dipakai build_exe.bat)
  installer/           resep installer Inno Setup
  tools/make_icon.py   membuat ikon .ico dari logo
  app/
    main.py            menggabungkan router, penjaga jaringan lokal
    auth.py            PIN -> token sesi (cookie atau header Bearer)
    config.py          membaca %LOCALAPPDATA%\DropBridge\config.json, letak folder Web dan Rilis
    discovery.py       membalas pencarian PC dari aplikasi Android (UDP 47800)
    events.py          kabar dari server ke jendela desktop (file masuk, munculkan jendela)
    inbox.py           kabar "file masuk" untuk Home laptop (/api/files/incoming)
    icon.py            logo DropBridge sebagai gambar (tray dan .exe)
    version.py         nomor versi PC
    routes/
      folders.py       /api/folders (daftar, buat, ganti nama, hapus, ZIP)
      files.py         /api/files (daftar, upload, unduh, pindah, thumbnail, hapus)
      clipboard.py     /api/clips (teks: kirim, daftar, hapus, kembalikan)
      system.py        khusus PC ini: folder penyimpanan, buka Explorer, Selamat datang, unduh APK
    services/
      storage.py       penyimpanan file (sekarang folder lokal)
      storage_admin.py ganti folder penyimpanan (mis. OneDrive) tanpa restart
      thumbs.py        thumbnail foto (cache di data/thumbs)
```

- **Fitur baru** = buat file di `app/routes/`, lalu daftarkan dengan `app.include_router(...)` di `main.py`.
- **Ganti penyimpanan** (mis. Google Drive): buat kelas dengan method yang sama seperti `LocalStorage`
  (`list_folders`, `list_files`, `path_of`, `new_tmp`, `commit`, `discard`, `move`, `delete`, dst.) lalu ganti isi variabel `storage`.
- **Klien lain** (mis. app Android): API-nya REST biasa. Login di `POST /api/login` dengan `{"pin": "..."}`,
  lalu kirim token yang dikembalikan sebagai header `Authorization: Bearer <token>`.

### Rencana berikutnya
Lihat `PEKERJAAN_TERTUNDA.md`: TLS antar-aplikasi (4.4, ditunda selama dipakai di Wi-Fi kantor/hotspot sendiri) dan
perapian `Web/app.js` + `BrowseActivity.kt`. Prioritas sekarang: uji 4.2.x di perangkat sungguhan.

## Simpan langsung ke OneDrive (atau folder lain)

Klik kanan ikon DropBridge di tray > **Folder penyimpanan**:

- **Simpan di OneDrive kantor (folder DropBridge)**: kiriman masuk ke `OneDrive - <kantor>\DropBridge`.
- **Pilih folder lain…**: pilih folder mana saja, misalnya folder OneDrive yang sudah kamu pakai.

DropBridge menawarkan untuk memindahkan isi folder lama ke lokasi baru (folder digabung, file yang sudah ada di tujuan
tidak ditimpa), lalu menjalankan dirinya ulang. Pilihan tersimpan di `config.json` (`shared_dir`).

Kiriman yang belum lengkap ditulis dulu di `data\incoming`, baru dipindah ke folder tujuan saat utuh, jadi OneDrive
tidak pernah mengunggah file setengah jadi. Saran: klik kanan folder DropBridge di OneDrive > **Selalu simpan di
perangkat ini**, supaya thumbnail dan pengecekan file ganda tetap cepat.

## Kirim dari luar jaringan (Tailscale)

Untuk mengirim dari HP sendiri walau tidak satu Wi-Fi dengan PC, misalnya dari gudang lewat data seluler:

1. Pasang Tailscale di PC dan di HP (https://tailscale.com/download), login dengan akun yang sama.
2. Sambungkan aplikasi DropBridge sekali lewat Wi-Fi seperti biasa. Aplikasi mencatat alamat Tailscale PC (`100.x.x.x`).
3. Di luar jaringan, nyalakan Tailscale di HP. Aplikasi mencoba alamat Wi-Fi dulu, lalu pindah sendiri ke alamat Tailscale.
   Status di halaman Kirim menjadi "... terhubung · lewat internet".

Dari browser HP, buka halaman Hubungkan di PC dan scan QR "Dari luar jaringan".
Server menerima alamat Tailscale (100.64.0.0/10) seperti alamat LAN; alamat internet lain tetap ditolak.
Kirim otomatis di latar belakang memakai data seluler hanya jika "Boleh pakai data seluler" aktif di Pengaturan aplikasi.

## Keamanan

- **Izin HP baru** (2.5.0): PIN benar saja belum cukup. Laptop memunculkan "HP baru ingin terhubung" dengan pilihan
  hak **Hanya kirim** (bisa mengirim, tidak bisa melihat/mengunduh/menghapus) atau **Penuh**, lalu Izinkan/Tolak.
  Tidak dijawab 2 menit = ditolak. HP yang sudah diizinkan diingat, jadi login ulang tidak perlu izin lagi.
- Di Hubungkan (dari laptop): ketuk hak sebuah HP untuk mengubahnya, **Putuskan** untuk mengeluarkannya (harus
  diizinkan lagi untuk masuk), dan **Ganti PIN**. HP yang sudah terhubung tetap terhubung setelah PIN diganti.
- **Hapus = Recycle Bin / Tempat Sampah**: file atau folder yang dihapus dari HP masih bisa dikembalikan dari PC.
- Jaringan lokal saja. **Jangan** membuka port ini ke internet (port forwarding) tanpa HTTPS dan pengamanan tambahan.
- Koneksi memakai HTTP biasa, jadi PIN dan isi kiriman tidak dienkripsi di dalam Wi-Fi. Pakai Wi-Fi rumah atau
  kantor yang dipercaya, jangan Wi-Fi publik (lewat Tailscale sudah terenkripsi). TLS direncanakan (4.4).
- **Perangkat beraplikasi (4.x)** disambung sekali dengan kode 4 angka yang sama di dua layar, dengan hak per perangkat.
  Sejak 4.2.10, sebelum rahasia sambungan dikirim, perangkat tujuan harus membuktikan identitasnya, jadi perangkat lain
  di Wi-Fi yang sama tidak bisa menyamar. Kiriman dari perangkat belum dikenal selalu ditanya dan dibatasi 2 GB.
- PIN salah 5 kali = dikunci 60 detik (laptop dan mode host HP). Laptop menolak kiriman bila disk hampir penuh,
  membatasi jumlah sambungan sekaligus, dan halamannya tidak bisa dimuat di dalam halaman lain.
- Nama file dibersihkan, pencegahan path traversal aktif, dan hanya tipe yang aman yang boleh dibuka langsung
  di browser (HTML dan SVG selalu diunduh, tidak dijalankan).
- Riwayat teks tersimpan sebagai teks biasa di `data/clips.json`. Hapus dari halaman jika berisi hal sensitif.

## Jika HP tidak bisa membuka alamatnya

1. HP dan PC harus di jaringan yang sama. Wi-Fi tamu (guest) sering memisahkan perangkat.
2. Cek firewall (lihat bagian di atas).
3. Beberapa router punya "AP isolation" atau "client isolation". Matikan di pengaturan router.
4. Alamat IP PC bisa berubah. Atur "DHCP reservation" di router agar tetap sama, lalu simpan alamatnya
   sebagai bookmark atau "Tambahkan ke layar utama" di browser HP.
5. Bisa juga memakai hotspot dari HP: sambungkan PC ke hotspot, jalankan start.bat, lalu buka alamat
   yang tampil dari HP yang sama.
6. Port 8000 dipakai program lain? Ganti `port` di config.json.

Catatan: karena memakai HTTP (bukan HTTPS), browser tidak mengizinkan instal sebagai PWA penuh. Fitur
"Tambahkan ke layar utama" tetap bisa dipakai sebagai pintasan.
