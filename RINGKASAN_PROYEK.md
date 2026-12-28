# DropBridge — Ringkasan Proyek untuk Melanjutkan

> Dokumen serah-terima teknis (untuk tim penerus dan Claude di sesi lain). Baca seluruhnya sebelum mengerjakan apa pun.
> Ringkasan non-teknis untuk tim: `PANDUAN_TIM.md`. Pekerjaan yang ditunda + rancangan rinci: `PEKERJAAN_TERTUNDA.md`.
> Kondisi per **28 Desember 2026**, versi terakhir **PC 4.3.10 · Android 4.3.10** (4.0–4.3.10 selesai di kode; exe, deb, APK 4.3.10 sudah dibangun di `Rilis`; diuji di emulator, belum di HP sungguhan; bagian 9f–9j).
> 4.2.5–4.3.10 belum diuji di perangkat sungguhan (daftar cek di bagian 9).
> **Arah 4 "Semua perangkat setara" berjalan sampai 4.3.9 (Bagikan ke sekitar tahap 1–3 selesai; 4.3.3 kotak perangkat + Kotak masuk; 4.3.4 ✓ sudah diunduh + Bersihkan; 4.3.5–4.3.7 lembar kirim baru + perbaikan foto banyak dari Galeri). Tertunda (sengaja): TLS 4.4 dan perapian dua file besar — `PEKERJAAN_TERTUNDA.md`.**

---

## 0. Aturan kerja dengan pengguna (WAJIB)

1. **Diskusi dulu, kerjakan belakangan.** Jangan mengubah kode sebelum pengguna memberi perintah eksplisit: "kerjakan", "gas", "gas, build", "lanjut". Kalimat seperti "kita diskusikan dulu" berarti hanya diskusi.
2. **Selalu sebut nomor versi per bagian**, misalnya "PC 3.3.0 · Android 3.3.0", supaya APK/installer tidak tertukar.
3. **Major.minor PC dan Android harus sama** (3.3.x ↔ 3.3.x). Kalau hanya satu sisi berubah, sisi lain tetap ikut naik nomor supaya cocok.
4. **Tampilan web dan aplikasi Android dibuat semirip mungkin.** Fitur baru dibuat untuk keduanya, kecuali memang khusus HP.
5. **Lokasi penyimpanan hanya bisa diganti dari laptop**, bukan dari HP.
6. **Jangan menyentuh struktur folder Documents 01–99** milik pengguna (folder rapi yang ia kurasi sendiri).
7. **Sebelum fitur yang mengubah tampilan, buat ilustrasi dulu** (lihat bagian 7) dan minta persetujuan.
8. Bahasa: **Bahasa Indonesia**, singkat, jelas. Pengguna bukan programmer penuh waktu; jelaskan dengan bahasa awam, beri tabel/daftar pilihan saat meminta keputusan.
9. Pengguna minta **hemat token**: jangan membaca ulang file besar tanpa perlu, kerjakan langsung setelah disetujui.
10. Linux tidak ditinggal: laptop Windows dan Linux (Mint dan Ubuntu) memakai kode PC-App + Web yang sama.

---

## 1. Apa itu DropBridge (non-teknis)

- Aplikasi **kirim file HP ↔ laptop lewat Wi-Fi yang sama, tanpa internet**, seperti AirDrop tetapi lintas merek (pengguna memakai HP Huawei/Honor; Quick Share tidak bisa ke iPhone).
- **Kebutuhan kerja utama:** pengguna memeriksa barang di gudang, memotret dokumen/barang, lalu foto harus langsung masuk ke folder per dokumen di laptop (contoh nama folder: `TCKU 6177329/30-23`, `27 012345`). Laptop sering jauh dari gudang, jadi **file ditahan di antrean HP dan terkirim otomatis saat tersambung**.
- Foto kerja dibatasi < 512 KB → ada fitur **Foto kecil** (opsional, karena foto pribadi perlu resolusi asli).
- Juga dipakai untuk **berbagi ke HP teman tanpa aplikasi** (HP jadi "host", teman scan QR, buka di browser). Pemakaian host ±1:1 dengan kirim ke laptop.
- Akses dari luar jaringan memakai **Tailscale** (laptop pribadi, hanya dari HP sendiri).
- Pengguna memakai laptop **Windows** (utama) dan **Linux: Mint dan Ubuntu** (.deb yang sama, Ubuntu 22.04+ / Mint 21+). Folder antar laptop disinkron dengan Syncthing (di luar DropBridge).
- Tahap: pilot dipakai sendiri; rilis publik nanti bila stabil. Repo GitHub publik: `github.com/vikz33/dropbridge`.

---

## 2. Struktur repo

Lokasi di laptop pengguna: `C:\Dev\DropBridge` (satu repo Git untuk semua bagian, branch `main`).

```
DropBridge/
├─ PC-App/            Server laptop (Python FastAPI) + jendela desktop + tray + installer
│  ├─ run.py          jalankan server (uvicorn ws="none", http="h11", loop="asyncio")
│  ├─ desktop.py      jendela WebView2 + tray + satu instance + notifikasi
│  ├─ start.bat/.sh   mode pengembangan (selalu versi terbaru)
│  ├─ build_exe.bat   PyInstaller + Inno Setup → DropBridge-Setup.exe
│  ├─ build_deb.sh    paket .deb untuk Linux Mint/Ubuntu (alternatif; biasanya pakai tools/build_deb.py)
│  ├─ rilis_github.sh unggah rilis dari Linux
│  ├─ tools/          build_deb.py (.deb dari Windows), make_icon.py, uji otomatis:
│  │                  test_dbp.py (57 butir, dua server sungguhan), test_share.py (32), test_security.py (26), test_updater.py
│  └─ app/
│     ├─ version.py   VERSION = "4.3.10"
│     ├─ main.py      app FastAPI, memasang semua router; middleware `guard` (hanya LAN, batas ukuran + ruang disk, header keamanan)
│     ├─ auth.py      PIN, sesi, izin perangkat (trusted.json, rahasia per perangkat), hak send/view/get/full, known_phones()
│     ├─ config.py    settings (data_dir di AppData / ~/.local/share/DropBridge, config.json)
│     ├─ discovery.py UDP 47800: "DROPBRIDGE?" lama + JSON who/hello dbp/1 (umumkan tiap 30 dtk), hanya adapter Wi-Fi/LAN asli
│     ├─ netinfo.py   alamat Wi-Fi/LAN asli lewat `ifaddr` (VPN/adapter virtual disembunyikan)
│     ├─ updater.py   pembaruan dari GitHub Releases (pustaka standar saja)
│     ├─ inbox.py     kelompok file masuk per pengirim (GET /api/files/incoming)
│     ├─ events.py, icon.py
│     ├─ routes/      files.py, folders.py, clipboard.py (Teks), system.py, outbox.py, update.py,
│     │             dbp.py (/dbp/1 antarperangkat), peers.py (/api/peers untuk tampilan laptop)
│     ├─ peer/        core.py (identitas, Tepercaya di data/devices.json), client.py (panggil perangkat lain),
│     │             sendq.py (antrean kirim laptop, data/sendq, coba ulang 7 hari)
│     └─ services/    storage.py, storage_admin.py, thumbs.py
├─ Web/               UI web (dipakai browser HP DAN jendela laptop): index.html, app.js, style.css, tokens.css, fonts/
├─ Android-App/       Aplikasi Android (Kotlin, tanpa XML layout; UI dibuat di kode)
│  └─ app/src/main/java/com/dropbridge/app/  (lihat bagian 4)
├─ design/            tokens.json (SUMBER TUNGGAL warna/ukuran), build_tokens.py → Web/tokens.css + Android Tokens.kt;
│                     protocol.md (SUMBER TUNGGAL protokol dbp/1, sudah berjalan), components.md (komponen 3.x)
├─ .github/workflows/cek.yml  cek otomatis tiap push (Android dikompilasi, uji laptop di Ubuntu)
├─ Rilis/             hasil build (APK, Setup.exe, .deb + .sha256); TIDAK ikut Git
├─ build_semua.bat    build APK + exe + .deb sekaligus
├─ rilis_github.bat   unggah exe + deb + apk ke satu rilis GitHub (menolak bila ada commit belum di-push)
├─ README.md          dokumentasi pengguna + catatan per versi
├─ PANDUAN_TIM.md     penjelasan proyek untuk tim (serah terima)
├─ PEKERJAAN_TERTUNDA.md  TLS 4.4 + perapian app.js/BrowseActivity (rancangan rinci)
└─ RINGKASAN_PROYEK.md  (file ini)
```

---

## 3. Server PC-App (teknis)

Dua jalur di satu server (port `8000`):

**a. `dbp/1` antar-aplikasi** (`routes/dbp.py`, `peer/`): identitas di `config` (`device_id`, `pc_id`), Tepercaya di
`data/devices.json` (`secret` + `secret_hash`, `grants`, `addrs`, `proves`). Pemanggil: `X-DBP-From` + `Bearer`,
diperiksa `core.caller`; hak lewat `_need(request, grant)` (`auto_accept`, `choose_folder`, `view`, `download`, `mkdir`,
`manage`). Jalur: info (+ `proof`), pair/start|confirm|upgrade, `DELETE /pair`, offer, upload (lanjut), folders, files,
thumb, download, zip, move, rename, `DELETE /files`, clips (+ hapus/kembalikan). Laptop sebagai pengirim:
`peer/client.py` (`call`, `open_stream`, `locate`, **`verify/_ensure`** = bukti identitas sebelum rahasia dikirim,
`confirm_later` untuk siaran UDP), antrean `peer/sendq.py` (`data/sendq`, coba ulang 7 hari).
Rincian protokol: `design/protocol.md`.

**b. Browser tanpa aplikasi** (`auth.py`, `routes/files.py`, `folders.py`, `clipboard.py`, `outbox.py`, `system.py`):
login PIN (`/api/login`, salah 5× = kunci 60 dtk, `compare_digest`), sesi cookie/Bearer di `data/sessions.json`,
perangkat baru bisa `pending` (laptop menekan Izinkan), hak `send` < `view` < `get` < `full`.
`_pc_only` = hanya dari laptop itu sendiri. Laptop → browser HP: kotak kiriman `/api/outbox/*` (7 hari).
Aplikasi 4.2.9+ tidak lagi memakai jalur ini; aplikasi lama masih bisa sampai diperbarui (sengaja dibiarkan).

- Penyimpanan (`services/storage.py`): jalur dibersihkan (tolak `..`, symlink keluar), unggah ke `data/incoming/*.part`
  lalu `os.replace` (atau `shutil.move` bila beda drive), cegah duplikat SHA-256, penomoran `Foto 01`,
  `has_space()` (sisa ≥ 100 MB, jawab 507 `disk_full`).
- Middleware `guard` (`main.py`): hanya LAN/Tailscale, batas ukuran unggah, ruang disk, `X-Content-Type-Options`,
  `X-Frame-Options: DENY`, CSP `frame-ancestors 'none'`. uvicorn `limit_concurrency=100` (`desktop.py`).
- Lainnya: `discovery.py` (UDP 47800), `updater.py` (GitHub Releases + `.sha256`), `inbox.py` (Baru masuk),
  `GET /api/diag` (Salin info masalah, hanya dari laptop).

## 4. Aplikasi Android (teknis)

Paket `com.dropbridge.app`, minSdk 21, tanpa AndroidX. Menu: **Perangkat · Kirim · Terima · File** (+ ↻ dan ⚙).

| File | Isi |
|---|---|
| `HostActivity` | Tab **Perangkat**: yang terjangkau (Tepercaya / Ditanya dulu), kartu "Laptop perlu disambung ulang" (`Net.needsRelink`), Kelola perangkat, Tambah perangkat (sambung kode, Isi alamat manual → `Peer.info` → `PairSheet`, Buat/Gabung Wi-Fi), titipan per HP |
| `MainActivity` | Tab **Kirim**: tujuan + folder, Foto langsung, Pilih file, ikon (Bagikan ke sekitar, Teks, Antrean, Kompres foto), `reloadAll` untuk ↻ |
| `ReceiveActivity` | Tab **Terima**: nama ✎, siap menerima, Tolak/Tanya dulu, terima saat ditutup, Baru masuk |
| `BrowseActivity` | Tab **File**: daftar/ikon, isi folder, lihat foto, unduh + penanda "sudah di HP" (`Downloaded.kt`) — kandidat perapian T2 |
| `MoreActivity` | Pengaturan: Tampilan, Pengiriman, HP ini (latar belakang, Notifikasi, File sementara → `Cleanup`, Bagikan aplikasi), Tentang (Versi satu baris, Salin info masalah) |
| `ShareAppActivity` + `AppShare` | Bagikan aplikasi (4.2.12): server kecil 8091–8099 tanpa kode, `GET /` halaman Pasang, `GET /DropBridge-<v>.apk` = APK terpasang; kemajuan per IP; Buat Wi-Fi (2 QR); berhenti di `onDestroy` |
| `Peer` | Klien dbp/1: `dbpId`, `dbpLinks` (per pc_id / id), sambung kode, offer + upload lanjut, `request`/`mapUrl` (penerjemah `/api/*` → `/dbp/1/*`, token `dbp:<pc_id>`), **`verify`/`auth`/`confirmLater`** (bukti identitas 4.2.10, `dbpProven`) |
| `Recv` + `PeerServer` | Penerima dbp/1 (8100–8110, maks 32 sambungan): info (+ `proof`), sambung, tawaran, unggah; `mates`, `recvLog`, `near` (hello) |
| `RecvService` / `RecvNote` / `BootReceiver` / `PromptActivity` | Layanan menerima + UDP, notifikasi, Terima/Tolak |
| `Net`, `Conn`, `Pcs`, `PcPicker`, `Beat` | Cari laptop, jalur Wi-Fi/Tailscale (`ensureServer`), `ensureToken` (hanya dbp/1; tanpa link → `RELINK`), banyak laptop, denyut 10 dtk |
| `Queue`, `Uploader`, `UploadService`, `AutoSend`, `QueueControl` | Antrean ke laptop, lanjut-unggah, kirim otomatis, Jeda/Lanjut |
| `Titip` (+`TitipJob`) | Titipan HP→HP tak terjangkau (4.2.8), `filesDir/titip`, alamat dipilih lewat `Peer.verify` |
| `PeerSendActivity`, `PairSheet` | Kirim ke satu perangkat; lembar sambung kode |
| `HostServer`/`HostService`/`Hotspot`/`ShareActivity` | HP tanpa aplikasi: server browser 8080–8090 (kode 6 angka, kunci 5× salah), Wi-Fi sendiri, QR |
| `AppUpdate` | Pembaruan APK dari laptop (`/api/info` → `/api/app/android`) |
| `Ui`, `Tokens`, `Prefs` | Komponen UI (`Ui.screen(onRefresh=)`, `spin`, `updated`), warna, penyimpanan |

- Untuk "terjangkau?" pakai **`Beat.alive()`**, jangan `Status.line`.
- Dibuang di 4.2.9–4.2.10: `Inbox.kt`/`InboxJob`, `PcPicker.askPin`, tombol Pakai PIN, `Net.rename`/`Net.logout`.

## 5. Web

- Satu halaman (`index.html` + `app.js` IIFE + `style.css` + `tokens.css`), rute hash; tipe rute: `more` (Perangkat),
  `send` (Kirim), `recv` (Terima), `root`/`folder`/`file` (File), `welcome`, `home`. Dipakai jendela laptop dan browser HP.
- `#refreshBtn` (↻) di semua tab kecuali welcome/modehome; aksinya per rute, lalu toast "Diperbarui HH.mm".
- Laptop: Kirim memilih jalur sendiri (dbp/1 ke aplikasi, outbox ke browser HP). Kandidat perapian T2 (`app.js` ±2.800 baris).

---

## 6. Riwayat versi (ringkas)

| Versi | Isi |
|---|---|
| v1–v2 | server FastAPI + web; folder per barang, thumbnail, ZIP; Android pendamping; antrean + kirim otomatis; mode host HP; hotspot + QR; Tailscale; folder bertingkat; installer .exe; Linux .deb |
| 2.5.x | izin perangkat + hak per perangkat, pilih banyak PC, "Tanpa folder" paling atas |
| 2.6.0 | kirim laptop → laptop |
| **3.0.0** | sistem desain baru (tokens), Home bersih, Teks (log di HP, salin, hapus+urungkan), Pengaturan baru |
| **3.1.0** | Hubungkan sebagai **tata surya** |
| **3.2.0** | laptop → laptop lain (relay), laptop → HP (outbox), penanda file sudah di HP (Pasang/Buka/lokasi) |
| **3.2.1** | cek denyut 10 dtk (status laptop tidak basi), tamu browser tampil di peta & HP lain, "Host aktif" → "Berbagi aktif" |
| **3.3.0** | tab **Ekosistem** (ikon orbit), ikon Kirim pesawat kertas; **Kirim › Ganti → Kirim ke mana?** (Laptop / HP tanpa aplikasi lewat QR, QR langsung di tab Kirim); planet → Kirim ke sini; peringatan laptop tidak terjangkau + antrean |
| **3.3.1** | **Antrean per folder** (ciut/buka, Buka semua), kartu **Nama file** (Asli / Otomatis / Sendiri; nomor diberikan PC lewat `seq`), **folder bawaan = Tanpa folder** (Pengaturan › Pengiriman: Tanpa folder / Terakhir dipakai / Folder tertentu) |
| **3.3.2** | **Pembaruan otomatis dari GitHub Releases** (cek SHA-256, pasang senyap) — bagian 9b |
| **3.3.3** | Jalur lokal didahulukan, **Jeda/Lanjut**, banyak file kecil lebih cepat; `.deb` dibangun dari Windows; satu rilis berisi exe + deb + apk — bagian 9c |
| **3.4.0** | Ekosistem dirapikan, tab **Home** (pilih mode laptop), **mode laptop tamu** (kode tamu, hak Lihat/Unduh) — bagian 9d. Susulan: pesan galat pembaruan menyebut penyebab (sertifikat, DNS, waktu habis, firewall) |
| **3.4.1** | Alamat benar saat VPN aktif, rahasia per perangkat, "Keluarkan semua" mencabut yang offline — bagian 9e |
| **4.2.0** | HP ikut menerima (juga saat aplikasi ditutup), antar-HP, HP tampil di Kirim laptop, riwayat Teks lewat kode — bagian 9i |
| **4.2.2** | Tab Perangkat kembali di laptop; HP membaca ulang versi laptop + APK saat laptop kembali / tiap 5 menit — bagian 9j |
| **4.2.3** | Tab Terima di HP (4 tab sama dengan laptop); setiap fungsi di satu tempat — bagian 9j, papan 26–30 |
| **4.2.12** | Bagikan aplikasi lewat QR dari HP (tanpa internet, kemajuan unduh), Pengaturan HP 4 kelompok + Notifikasi + File sementara, laptop: Bagikan › Aplikasi Android — papan 52–55 |
| **4.2.13** | Lembar Kirim › Ganti: ★ Favorit & tepercaya (favorit tetap tampil walau tidak terjangkau → antrean/titip; tepercaya lain hanya bila terjangkau), Di sekitar (belum tepercaya: HP ditanya dulu, laptop sambung), HP tanpa aplikasi; ★ favorit lewat Perangkat › ⋮ atau tahan baris — papan 56 |
| **4.2.14** | Laptop: tab di dock tengah bawah (pilihan Letak tab Atas/Bawah); Bahasa Ikuti sistem/Indonesia/English untuk web laptop, pesan server, tray, notifikasi, installer. Android hanya naik nomor |
| **4.2.15** | HP: Bahasa Ikuti HP/Indonesia/English (semua layar, notifikasi, pesan dari laptop); nama otomatis Foto 01/Photo 01; halaman tamu dan halaman unduh APK ikut bahasa browser teman. Laptop hanya naik nomor |
| **4.3.10** | Kompres foto (batas Mati/300/500/1 MB/2 MB, HP `Prefs.photoMaxKb`, web per browser; HEIC → JPG); urutan alat Kirim Bagikan ke sekitar · Teks · Antrean · Kompres foto; tab File: Buka file dari komputer lain (lembar atas `Ui.topSheet`, `DevTiles.viewablePcs`, `Prefs.filesPc`); web tombol Komputer ini ▾; aturan letak tanda |
| **4.3.9** | Web Lihat isi = pola tab File (kotak folder/file, gambar kecil, cari, urutkan, kotak/daftar, jalur, ZIP lewat `/api/peers/zip`); perangkat tepercaya yang siarannya hilang ditanya langsung ke alamat terakhir (komputer tiap 30 dtk, HP saat mencari) — papan 96–97 |
| **4.3.8** | Istilah komputer/HP; Kirim: alat Antrean selalu tampil (ganti Semua folder); halaman Antrean + Titip ke HP + Menunggu untuk HP ini (`/dbp/1/waiting`, Terima sekarang); pola sama HP + web: status perangkat ini di bawah judul, ⓘ, tampilan kosong, toast ✓, satu ↻, teks ≥12 px, sakelar jelas, 44 px; web selebar 1040 px — papan 83–95 |
| **4.3.7** | Foto dari Galeri disalin semua dulu baru dikecilkan (Galeri Xiaomi menghapus salinan sementara → 75 jadi 11); pesan jelas bila file sementara hilang; ketuk laptop di Perangkat tidak lagi mencentang HP |
| **4.3.6** | File gagal disalin ke antrean tidak lagi dilewati diam-diam (coba ulang + "N dari M masuk antrean" + Coba lagi yang gagal, alasan di Salin info masalah); ketuk HP di Perangkat = Kirim dengan HP terpilih |
| **4.3.5** | Lembar kirim baru (kemajuan, Sembunyikan, Selesai/Kirim lagi, Coba lagi/Titipkan); perbaikan foto banyak dari Galeri terbaca sebagian (gabung ClipData) dan Lainnya… → ketuk HP = jadi tujuan; ↻ cari ulang di Kirim ke; "Menyiapkan N/M"; keterangan Selalu di Terima — papan 78–82 |
| **4.3.4** | Kotak masuk: pudar ✓ dilihat (hilang 24 jam), ✓ Sudah diunduh / Tersimpan, Bersihkan dari tampilan hanya bila semua yang dibagikan sudah diunduh, Bersihkan sekaligus di judul — papan 74–77 |
| **4.3.3** | Kirim: kotak perangkat (tujuan terpilih di atas, Kirim ke: terjangkau + ★, belum dikenal, HP tanpa aplikasi, Lainnya…; Ganti dihapus), menu Bagikan Android bisa ke laptop/HP/tanpa aplikasi; Terima: Bagikan ke sekitar pindah ke Kirim, Kotak masuk per pengirim (lembar di HP, daftar samping di laptop) — papan 67–73 |
| **4.3.2** | Terima 10 menit di HP (Saat dibuka · 10 menit · Selalu, kartu + notifikasi +10 mnt/Hentikan, pengirim melihat "menerima sampai …") + kisi gambar kecil foto di layar isi pembagian HP. Laptop: menampilkan "menerima sampai", gambar kecil `?thumb=1` — papan 64, 66 |
| **4.3.1** | Bagikan ke sekitar tahap 2 (HP): HP membagikan (Kirim/Terima/menu Bagikan Android, notifikasi +10 mnt/Hentikan, QR /bagi di HP, batas 2 GB) dan mengambil (Terima › Dibagikan di sekitar, Lihat/Kode, Unduh semua, Salin teks). Laptop hanya naik nomor — papan 61–64 |
| **4.3.0** | Bagikan ke sekitar tahap 1 (laptop): file/teks di Wi-Fi N menit, Tepercaya/Semua/Kode, Dibagikan di sekitar + unduh ke Dibagikan › nama perangkat, halaman tamu `/bagi`; perbaikan Baru masuk. Android hanya naik nomor — papan 61–65 |
| **4.2.11** | Perbaikan: Teks di tab Kirim laptop membuka lembar Teks lengkap (riwayat dari HP terlihat lagi; Pilih tujuan = kirim ke perangkat) |
| **4.2.10** | Hasil audit: bukti identitas sebelum rahasia dikirim, cek ruang disk laptop, batas sambungan, anti-bingkai, buang kode mati (tanpa perubahan tampilan) |
| **4.2.9** | ↻ Muat ulang di semua tab (HP + laptop); aplikasi HP tidak lagi masuk dengan PIN / mengambil outbox — papan 46–51 |
| **4.2.8** | Titip kiriman HP ke HP tepercaya yang tidak terjangkau, terkirim sendiri saat tersambung — papan 43–45 |
| **4.2.7** | Terima = pintu bagi pengirim, Perangkat = yang beraplikasi; HP dicocokkan lewat id — papan 39–42 |
| **4.2.6** | Nama laptop baru tampil di HP; "Salin info masalah" di HP dan laptop — papan 37–38 |
| **4.2.5** | Perangkat jadi halaman pertama (Perangkat · Kirim · Terima · File), hanya yang terjangkau + Kelola perangkat — papan 31–36 |
| **4.2.4** | Audit fungsi ganda: satu warna tosca, satu daftar Perangkat laptop, Kirim laptop pilih jalur sendiri, tepercaya tak terjangkau dipudarkan — bagian 9j |
| **4.2.1** | Selamat datang laptop sekali saja, tab Perangkat HP dirapikan, HP tanpa aplikasi dari tab Kirim, Buat Wi-Fi, Tailscale antar-HP — bagian 9j |
| **4.1.1** | Laptop ala LocalSend (Terima · Kirim · File), Pilih file di jendela laptop diperbaiki, kabar pembaruan di halaman utama + tunggu kiriman, HP diperbarui dari laptop, kunci APK tetap — bagian 9h |
| **4.1.0** | HP ikut cara baru: naik kelas otomatis dari PIN, tab Perangkat di aplikasi, sambung kode dari HP, kirim sekali ke yang belum dikenal — bagian 9g |
| **4.0.0** | Semua perangkat setara (PC): dbp/1, Tepercaya/Sekitar, kode 4 angka, Terima/Tolak, antrean laptop; mode tamu & relay dihapus — bagian 9f |

Catatan: 4.2.5–4.3.10 lolos tes otomatis laptop + emulator, belum di perangkat sungguhan (bagian 9).

---

## 7. Alur kerja teknis

- Bekerja langsung di `C:\Dev\DropBridge` (Windows, PowerShell/Git Bash).
- **Commit**: `git -c user.name=vikz33 -c user.email=<email pemilik> commit ...` + baris atribusi sesi. Jangan pernah
  membagikan email pribadi pemilik ke layanan luar. Commit hanya bila pemilik meminta.
- **Push dan rilis dilakukan pemilik sendiri** (`git push`, `rilis_github.bat`).
- Tes laptop (dari `PC-App`, `PYTHONIOENCODING=utf-8`): `tools/test_dbp.py`, `tools/test_share.py`, `tools/test_security.py`, `tools/test_updater.py`.
- Server uji terpisah: jalankan `run.py`/uvicorn dengan `LOCALAPPDATA` (Linux: `HOME`) ke folder sementara, PIN uji `111222`.
- Android: `JAVA_HOME=<JDK 17> ./gradlew.bat compileReleaseKotlin` / `assembleDebug`. Emulator (AVD sendiri) +
  `adb reverse tcp:<port> tcp:<port>`; build debug → `adb shell run-as com.dropbridge.app` untuk `shared_prefs/dropbridge.xml`.
  Jangan berinteraksi dengan perangkat asli pemilik yang muncul di daftar Sekitar.
- Build semua (PowerShell): `Android-App\build_apk.bat nopause`, `PC-App\build_exe.bat nopause`,
  `PC-App\.venv\Scripts\python.exe PC-App\tools\build_deb.py`. Cek APK: `keytool -printcert -jarfile` → SHA-256
  diawali `00:B4:1A:52:8E:AB:11:19:C8:76`. Keystore `Android-App/kunci/dropbridge.keystore` tidak ikut Git.
- **Ilustrasi desain** (wajib sebelum perubahan tampilan): kanvas "DropBridge 4.0 · Semua perangkat setara"
  https://claude.ai/artifact/PF7hHJ2uCf8Y9h5EHdyniZ (papan 1–51). Arsip 3.x: https://claude.ai/artifact/YY9Szic7Nebz9i3fBwgXGY.

---

## 8. Keputusan desain yang sudah disetujui (jangan diulang diskusinya)

### 8a. Arah 4.0 — "Semua perangkat setara" (disetujui 25 Des 2026, MENGGANTIKAN butir 8b yang bertentangan)
- DropBridge dibuat **sesederhana LocalSend** dengan keunggulan DropBridge tetap: kirim ke folder laptop, lihat file PC dari HP, buat folder dari HP, antrean offline, Foto kecil, Nama file, Teks, HP tanpa aplikasi lewat QR.
- **Syncthing tidak diandalkan lagi** (pengguna ingin skala lebih besar); komunikasi antar-laptop lewat DropBridge.
- Semua perangkat setara, saling menemukan sendiri. Dua tingkat: **Belum dikenal** (Terima/Tolak tiap kiriman) dan **Tepercaya** (sambung sekali dengan **kode 4 angka yang sama di dua layar**, lalu hak per perangkat: kirim tanpa ditanya, pilih folder, lihat, unduh, buat folder, kelola).
- HP kerja yang sudah dikenal otomatis jadi Tepercaya saat pembaruan; alur foto gudang tidak boleh putus di tahap mana pun.
- Dihapus: mode host/tamu + kode tamu (3.4.0), relay laptop→laptop dengan PIN, outbox model tarik, PIN antar-aplikasi (PIN tinggal untuk browser).
- Tab: **Kirim · File · Perangkat** (Perangkat menggantikan Ekosistem). Tab Perangkat = **daftar berkelompok** (Tepercaya / Sekitar · belum dikenal / Browser tanpa aplikasi); **tata surya hanya opsi "Tampilan peta"**, tidak dikembangkan lagi.
- Kirim: deretan "Kirim ke" di atas, kartu folder dengan **Ganti folder** + **Folder baru**, lalu Foto langsung / Pilih file / Teks, Antrean, Foto kecil.
- Protokol: **`design/protocol.md`** (sumber tunggal, ubah dokumen dulu baru kode). Versi protokol (`dbp`) terpisah dari versi aplikasi.
- Tahapan: 4.0 PC (laptop↔laptop) → 4.1 Android kirim+jelajah → 4.2 Android menerima (HP↔HP) → 4.3 Bagikan ke sekitar → 4.4 TLS → nanti opsional kompatibel LocalSend.
- Ilustrasi disetujui: kanvas "DropBridge 4.0 · Semua perangkat setara" https://claude.ai/artifact/PF7hHJ2uCf8Y9h5EHdyniZ (artboard B Daftar, 1 Kirim, 2 Terima/Tolak, 3 Sambung).

### 8b. Keputusan 3.x (masih berlaku kecuali bertentangan dengan 8a)
- Nama tab: **Kirim · File · Ekosistem** (→ 4.0: Perangkat).
- **Semua tujuan kirim lewat tab Kirim › Ganti.** Ekosistem = melihat & mengelola perangkat; planet → "Kirim ke sini" sebagai jalan pintas.
- **Tamu browser (di Host HP):** tanpa identitas, nama otomatis "HP Android · Chrome" / "iPhone · Safari", dihapus setelah **2 menit** tidak ada tanda hadir atau saat berbagi dimatikan. Tidak bisa diantrekan (pola "taruh di Dibagikan").
- **Aturan tamu hanya untuk Host di HP.** HP yang membuka web laptop lewat browser **tetap diingat** laptop.
- **HP dengan aplikasi diperlakukan seperti laptop** (rencana HP↔HP, belum dikerjakan): sambung sekali dengan kode 6 angka, disimpan, bisa "Lupakan" (kedua sisi). Tanpa pilihan folder: foto → Galeri › DropBridge, file lain → Download › DropBridge.
- **Mode menerima HP:** "Saat aplikasi terbuka" (bawaan) atau **"Selalu menyala"** (opsi, notifikasi tetap).
- **Perangkat tidak terjangkau → peringatan + antrean**; antrean ke HP kedaluwarsa **7 hari**.
- Batch besar dipecah: 3.3.0 tampilan, 3.4.0 mode laptop tamu, **HP↔HP versi berikutnya**.
- Satu laptop = satu mode (host ATAU tamu); tamu boleh punya beberapa host.

---

## 9. Yang masih tertunda

### Untuk dikerjakan (urut)
1. **Uji di perangkat sungguhan** (daftar di bawah). Perbaiki yang dilaporkan dulu.
2. **Ditunda (sengaja)**, rancangan rinci di `PEKERJAAN_TERTUNDA.md`:
   - **T1 TLS 4.4** — pemicu: dipakai di Wi-Fi umum/bersama. Penyamaran sudah dicegah 4.2.10; isi belum terenkripsi.
   - **T2 perapian** `Web/app.js` (→ 6 file) dan `BrowseActivity.kt` (→ 4 file), tanpa perubahan perilaku.
3. Diabaikan atas keputusan pemilik (26 Des 2026): lokasi simpan ke OneDrive kantor.

### Tugas pemilik
- `git push` + `rilis_github.bat` untuk rilis yang belum diunggah; perbarui semua HP (dari laptop) dan laptop.
- Cadangkan `Android-App/kunci/dropbridge.keystore` di luar laptop dan serahkan dengan aman bila proyek dioper.

### Daftar cek uji di perangkat (4.2.5 → 4.3.10)
1. Buka aplikasi → tab **Perangkat**; hanya yang terjangkau; Kelola perangkat berisi semua Tepercaya (bahkan yang mati).
2. HP yang dulu masuk dengan PIN → kartu oranye **Laptop perlu disambung ulang** → Sambung ulang → kode cocok di dua layar.
3. Foto langsung ke folder dokumen; laptop dimatikan → masuk antrean → laptop nyala → terkirim sendiri.
4. Kirim laptop → HP dan HP ↔ HP (keduanya 4.2.13); tidak ada pesan "tidak bisa membuktikan dirinya".
5. Titip: kirim ke HP yang mati → baris "⏳ Titip N file" → HP itu nyala → masuk sendiri, notifikasi muncul.
6. ↻ di Perangkat, Kirim, Terima, File (HP dan laptop) → "Diperbarui HH.mm".
7. Ganti nama laptop dan nama HP → nama baru muncul di perangkat lain (lewat siaran, dicek bukti identitas).
8. Hapus + kembalikan Teks dari HP; Salin info masalah di HP dan laptop.
9. Dua laptop (Windows ↔ Mint): sambung kode, kirim bolak-balik; pembaruan otomatis di Windows, Mint, Ubuntu.
10. Kirim teks dari HP → di laptop **Kirim › Teks** teks itu ada di daftar (Salin/Hapus); tulis teks → Pilih tujuan → ketuk perangkat (4.2.11).
11. Pengaturan › Bagikan aplikasi: HP kedua scan QR → halaman Pasang → unduh + pasang; Yang mengunduh menunjukkan persen lalu ✓ Selesai. Coba juga Buat Wi-Fi (2 QR). Notifikasi: matikan izin di Pengaturan HP → baris jadi oranye + Izinkan. File sementara → Bersihkan (4.2.12).
12. Kirim › Ganti (4.2.13): HP tepercaya yang terjangkau tampil di ★ Favorit & tepercaya; HP lain beraplikasi (belum tepercaya) tampil di Di sekitar → ketuk → penerima ditanya. Tahan baris laptop/HP tepercaya → ★ Jadikan favorit; matikan perangkat itu → tetap tampil "Tidak terjangkau · masuk antrean", kirim → terkirim saat menyala lagi. Yang bukan favorit dan mati tidak tampil; baris "N perangkat tidak terjangkau" membuka Perangkat.
13. Laptop (4.2.14): tab di dock bawah; Pengaturan › Letak tab Atas ↔ Bawah. Pengaturan › Bahasa English → halaman, menu tray (klik kanan ikon) dan notifikasi jadi English; kembali ke Indonesia. Pasang Setup di Windows bahasa Inggris → installer English.
14. HP (4.2.15): Pengaturan › Bahasa English → semua tab, Pengaturan, notifikasi jadi English; kembali ke Indonesia. Kirim dengan Nama file Otomatis · Foto 01 saat English → di laptop jadi `Photo 01`. HP teman berbahasa Inggris scan QR "HP tanpa aplikasi" → halaman English.
15. Laptop (4.3.0): Terima › Bagikan ke sekitar… → 2 file + 1 teks, Semua di Wi-Fi ini, 10 mnt. Di laptop kedua: Terima › Dibagikan di sekitar → Lihat → Salin teks, Unduh semua → folder Dibagikan › nama laptop. HP teman (tanpa aplikasi, juga iPhone) scan QR di kartu → halaman /bagi → unduh. Ulangi dengan Dengan kode (kode salah ditolak) dan Tepercaya saja (HP tamu ditolak). +10 mnt, Hentikan, dan biarkan waktu habis → hilang dari laptop kedua. File asli tetap ada.
16. HP (4.3.1): Kirim › Bagikan ke sekitar → Tambah file (foto + PDF) + Tambah teks → Semua di Wi-Fi ini → Mulai. Tutup aplikasi: notifikasi Membagikan ke sekitar dengan hitung mundur, +10 mnt, Hentikan. HP kedua: Terima › Dibagikan di sekitar → Lihat → Unduh semua → foto di Galeri, PDF di Download › DropBridge, teks Salin. Laptop: Terima › Dibagikan di sekitar → Unduh semua → folder Dibagikan › nama HP. HP teman tanpa aplikasi scan QR → /bagi. Ulangi dengan kode (salah 5× = diblok sebentar). Dari Galeri → Bagikan → "Bagikan ke sekitar".
17. HP (4.3.2): Terima › Terima walau aplikasi ditutup → 10 menit. Tutup aplikasi: notifikasi Menerima sampai … (+10 mnt, Hentikan). Dari laptop/HP lain: baris HP ini bertulis "menerima sampai …", kirim foto → masuk walau aplikasi tertutup. Tunggu waktu habis → HP hilang dari daftar; kirim lagi → masuk antrean/titip, terkirim saat aplikasi HP dibuka. HP kedua lihat pembagian berisi banyak foto → kisi gambar kecil.
18. HP (4.3.3): Kirim → kotak laptop dan HP tepercaya tampil di Kirim ke; ketuk HP lain → kartu atas jadi Ke HP, folder hilang → Foto langsung 2 foto → masuk Galeri HP itu. File Explorer › Bagikan › DropBridge → ketuk HP lain → Kirim 1 file ke <nama>. Terima: Kotak masuk berisi kotak pengirim dengan ● N; ketuk → lembar, tanda baru hilang. Laptop: Kirim (kotak, tarik file ke kotak) dan Terima (Kotak masuk kiri-kanan).
19. HP/laptop (4.3.4): Terima › Kotak masuk → buka lembar pengirim → kotak jadi pudar ✓. Pembagian dari perangkat lain: Bersihkan nonaktif sampai Unduh semua selesai (kotak "N dari N ✓"), lalu Bersihkan → kotak hilang, file tetap di Galeri/Download/Dibagikan.
20. HP (4.3.5): Galeri → pilih 50+ foto → Bagikan → DropBridge → jumlah di atas sama dengan yang dipilih; tombol menunjukkan "Menyiapkan N/M". Kirim ke HP lain → lembar kemajuan → Sembunyikan → pesan "✓ N file terkirim". Matikan Wi-Fi HP tujuan di tengah → Coba lagi / Titipkan. Lainnya… → ketuk HP → jadi tujuan (tidak membuka pemilih file). Terima › Selalu → keterangan ikon notifikasi.
21. HP (4.3.6): Galeri → 75 foto → Bagikan → DropBridge → kirim ke laptop → semua masuk antrean; bila tidak, pesan "N dari M" muncul → Coba lagi yang gagal → kirim isi Pengaturan › Salin info masalah ke pengembang. Perangkat → ketuk HP → tab Kirim dengan HP itu terpilih.
22. HP Xiaomi (4.3.7): Galeri → 75 foto → Bagikan → DropBridge → laptop → tombol "Menyiapkan 75/75" lalu "Mengecilkan foto N/75" → 75 masuk antrean dan sampai di laptop. Ulangi ke HP lain. Perangkat → ketuk laptop → di Kirim laptop itu yang tercentang.
23. HP + komputer (4.3.8): Kirim → alat Antrean selalu ada; antrekan file dari komputer ke HP saat HP mati Wi-Fi → nyalakan Wi-Fi → HP › Antrean › Menunggu untuk HP ini menampilkan file itu → Terima sekarang → file masuk. Cek juga: judul tiap tab "● Nama HP · siap menerima", tab File saat komputer mati → Coba lagi / Lihat Perangkat, Pengaturan › nama HP ✎, tema gelap.
24. Komputer (4.3.9): Perangkat › komputer lain › Lihat isi → kotak folder, buka folder → gambar kecil foto, Unduh, Unduh semua (ZIP), cari, kotak/daftar. Biarkan 4 perangkat menyala 10 menit → tidak ada yang muncul-hilang di Di sekitar (HP: mode Terima Selalu).
25. HP + 2 komputer (4.3.10): Kirim → Kompres foto → pilih 1 MB → kirim 5 foto besar → di laptop tiap foto ≤ 1 MB; pilih Mati → ukuran asli. File → Buka file dari → komputer kedua → folder terlihat, unduh 1 file; tujuan Kirim tetap komputer pertama. Matikan komputer kedua → File kembali ke komputer pertama.
26. Disk laptop hampir penuh (opsional) → pesan "Disk laptop penuh".

## Arsip catatan per versi (9b–9j)

## 9b. Pembaruan dari GitHub (PC 3.3.2 · Android 3.3.2, 24 Nov 2026)

- Laptop (Windows/Linux) mengecek GitHub Releases, mengunduh, memeriksa SHA-256, lalu memasang. Kode: `PC-App/app/updater.py` (hanya pustaka standar), `routes/update.py`, tampilan di `Web` (Pengaturan › Tentang), item tray di `desktop.py`.
- Berkas rilis: Windows `DropBridge-Setup-<v>.exe`, Linux `dropbridge_<v>_amd64.deb`, masing-masing + `<nama>.sha256`. Tanpa `.sha256` = tidak dipasang otomatis. Skrip unggah: `rilis_github.bat` (root, mengunggah exe + deb + apk sekaligus) dan `PC-App/rilis_github.sh`, keduanya menolak jalan bila masih ada commit belum di-push. `.deb` dibangun oleh `PC-App/tools/build_deb.py` (Python murni, jalan di Windows); venv dibuat saat pemasangan (postinst, butuh internet), bukan dibungkus.
- Belum teruji di perangkat sungguhan (hanya diuji dengan server GitHub tiruan): pemasangan senyap Inno Setup (UAC, buka ulang, pilihan tugas autostart/firewall tetap seperti sebelumnya?) dan `pkexec`+`apt` di Mint. Uji sungguhan butuh rilis versi lebih tinggi dari yang terpasang.
- Ilustrasi: kanvas Design "DropBridge 3.3.2 · Jeda dan jalur kirim" (papan "Laptop · ada versi baru" dan "proses memperbarui").

## 9c. Jalur kirim dan Jeda (PC 3.3.3 · Android 3.3.3)

- Penyebab lambat: urutan jalur lama memakai Tailscale sebelum mencari PC di jaringan lokal, dan tiap file memakai 4 permintaan. Sekarang `Net.ensureServer` mendahulukan lokal, hasilnya di-cache ±20 detik, token dicek tiap 60 detik, file kecil tanpa tanya posisi.
- `Prefs.paused` = Jeda dari pengguna, dihormati AutoSend, UploadService, dan NetWatch. `Uploader.reroute` memutus file yang sedang jalan lalu memilih jalur ulang.
- Belum dikompilasi/diuji di HP sungguhan (sandbox tanpa Kotlin): jalankan `Android-App\build_apk.bat` dan coba: kirim lewat Tailscale lalu nyalakan Wi-Fi, tombol Jeda/Lanjut di notifikasi, hotspot menyala.

## 9d. Mode laptop tamu (PC 3.4.0 · Android 3.4.0, 26 Nov 2026)

- Keputusan: satu laptop = satu mode (host ATAU tamu). Tamu boleh punya beberapa host. Syncthing tetap berdampingan. HP sebagai host menunjukkan ke tamu hanya daftar bersama + folder terima (belum dikerjakan).
- Host: `GET /api/guest/code` (kode 6 angka, sekali pakai, 10 menit, hanya dari laptop ini). Tamu: `POST /api/guest/pair` {code, device, name} → token + rahasia panjang (hash disimpan di `trusted.json`, `guest: true`); `POST /api/guest/resume` {device, secret} = masuk lagi sendiri sampai host memutus (DELETE /api/devices/{id}). Hak bertingkat: `send` < `view` < `get` < `full` (`require_view`/`require_get` di `auth.py`; id perangkat berganti saat resume, ambil ulang daftar sebelum memutus).
- Tamu (laptop ini): `/api/remote/pair`, `/files`, `/download`; `_pcall` masuk lagi otomatis bila token basi. `POST /api/mode` {host|guest}; mode tamu = `guard` di `main.py` menolak perangkat lain (503) dan `discovery` berhenti menjawab.
- UI: tab Home (`#/home`) memilih mode; Ekosistem: kode tamu di kartu Tambah perangkat, pilihan hak 3 tingkat di detail tamu.
- Uji otomatis: `python tools/test_guest.py` (2 server, 26 butir, lulus). Belum diuji di dua laptop sungguhan dan belum diuji klik di tampilan.
- Berikutnya: (2) HP host memakai protokol tamu (`HostServer.kt`), (3) laptop tamu ↔ HP host, penemuan otomatis tanpa kode untuk permintaan izin di Wi-Fi yang sama.
- Susulan (`e6a1f03`): pesan galat pembaruan menyebut penyebab (sertifikat, DNS, waktu habis, firewall) di `updater.py`.

## 9e. VPN, rahasia per perangkat, cabut offline (PC 3.4.1 · Android 3.4.1, 3 Des 2026)

- **Alamat saat VPN aktif:** `netinfo.py` memakai paket `ifaddr` (baru di `requirements.txt` + `DropBridge.spec`) untuk memilih adapter Wi-Fi/LAN asli; link, QR, dan jawaban `discovery` tidak lagi memakai alamat VPN/adapter virtual. Bila VPN memblokir jaringan lokal, pengguna perlu "izinkan akses LAN" di VPN.
- **Rahasia per perangkat** (`auth.py`): perangkat yang diizinkan diberi rahasia sendiri; kode `dev` saja tidak cukup untuk masuk. Akibatnya laptop lain perlu diizinkan ulang sekali, dan kedua laptop harus 3.4.1.
- **Keluarkan semua** juga mencabut perangkat dan tamu yang sedang offline.
- **Laptop tamu** kirim ke host: masuk lagi otomatis saat token basi (`routes/remote.py`).
- Android: hanya `Net.kt` (sedikit) + nomor versi; **belum dikompilasi dan belum diuji**.
- Uji otomatis: `python tools/test_security.py`.

## 9f. Semua perangkat setara (PC 4.0.0 · Android 4.0.0, 25 Des 2026)
- **Server**: protokol `dbp/1` (`routes/dbp.py`, `peer/`): info, sambung dengan kode 4 angka (5 kali salah = IP dikunci 10 menit), tawaran + unggah lanjut (offset), jelajah/unduh/zip/buat folder/pindah/ganti nama/hapus dijaga hak per perangkat. Galat berbentuk `{"error","message"}`.
- **Belum dikenal**: 202 pending → Terima/Tolak di laptop, dipaksa ke folder `Masuk`, maks 2 GB, maks 3 tawaran menunggu per pengirim; `accept_unknown` mati → 403.
- **Antrean laptop** (`peer/sendq.py`): ke Tepercaya yang mati disimpan dan dicoba tiap 10 dtk/saat terlihat, sampai 7 hari. Ke yang belum dikenal tidak diantrekan.
- **Dihapus**: mode host/tamu, `/api/mode`, `/api/guest/*`, `routes/remote.py` (relay), `/api/peers` lama, guard 503, `tools/test_guest.py`.
- **Web**: tab **Perangkat** (dulu Ekosistem), Home dihapus; kartu "Laptop & aplikasi" (Tepercaya / Sekitar / Sambung lewat alamat, Hak, Putus, Ganti nama, centang terima yang belum dikenal); dialog kode sambung dan Terima/Tolak (dicek tiap 2,5 dtk di laptop); Kirim ke mana? memakai `/api/peers`; kirim ke laptop lain lewat `/api/peers/send`. Peta tata surya hanya lewat tombol **Tampilan peta**.
- **Android**: hanya naik versi (aturan major.minor sama). HP tetap masuk dengan PIN lewat `/api/*` lama.
- **Uji otomatis**: `tools/test_dbp.py` 36 lulus, `tools/test_security.py` 26 lulus, `tools/test_updater.py` lulus. Dicoba juga di browser dengan dua server: sambung (kode sama di dua layar), lihat isi, kirim, Terima/Tolak.
- **Uji pengguna yang perlu**: dua laptop (Windows ↔ Mint) di Wi-Fi sama, keduanya 4.0: muncul di Sekitar, Sambung, kirim foto ke folder, matikan satu lalu kirim (antrean), nyalakan lagi. Firewall harus mengizinkan UDP 47800 dan port server.
- **Catatan**: kuki login per alamat (bukan per port), jadi dua server di satu mesin harus dibuka lewat `127.0.0.1` dan `localhost` saat uji.

## 9g. HP ikut cara baru (PC 4.1.0 · Android 4.1.0, 25 Des 2026)
- **PC**: `POST /dbp/1/pair/upgrade` (protokol 7.1) — sesi PIN yang sah + diizinkan → Tepercaya tanpa kode. Peta hak: `send` → auto_accept + choose_folder + mkdir (beda dari tabel awal, supaya HP "hanya kirim" tetap bisa pilih/buat folder); `view`/`get` menambah view/download; `full` → bawaan (tanpa manage). Naik kelas ulang tidak mengubah hak yang sudah diatur di laptop. `/dbp/1/info` kini menyebut `pc_id`. File setengah jadi dari Tepercaya memakai kunci tetap (pengirim + fid), jadi lanjut walau tawarannya baru.
- **Android**: lihat `Peer`, `PairSheet` di bagian 4. Laptop dengan PIN tetap memakai jalur lama untuk semuanya (Teks, laptop→HP, hak dari "HP & browser (PIN)"); naik kelas hanya membuat HP tampil di Tepercaya laptop. Laptop yang disambung dengan kode memakai jalur baru; Teks (riwayat) dan laptop→HP belum ada di jalur itu (4.2). `Peer.hasLogin()` menggantikan cek `Prefs.pin` di Beat/Main/Host/More. Keluar/Putus juga memutus di Tepercaya laptop.
- **Web**: HP di Tepercaya tanpa tombol Kirim/Lihat isi; tidak tampil di "Kirim ke mana?".
- **Uji**: `test_dbp.py` 53 lulus (termasuk naik kelas dan simulasi persis permintaan `Peer.kt`: rumus kode, foto bernomor ke folder bertingkat, teks, jelajah, buat folder, putus), `test_security.py` 26 lulus, Kotlin dan APK release berhasil dibangun. **Belum diuji di HP sungguhan.**
- **Uji pengguna yang perlu**: (1) update laptop ke 4.1 dan HP gudang ke APK 4.1 → kirim foto seperti biasa (harus tetap jalan) dan HP muncul di Tepercaya laptop. (2) Di HP tab Perangkat › Sekitar › Sambung ke laptop lain → kode sama → kirim + Lihat isi. (3) Kirim file sekali ke laptop yang belum disambung → Terima di laptop → masuk folder Masuk.
- **Catatan alat**: di lingkungan Claude `build_apk.bat` gagal memanggil `gradlew.bat` (cmd tidak mencari di folder kerja); pakai `.\gradlew.bat assembleRelease` dari PowerShell lalu salin APK ke `Rilis`.

## 9h. Laptop ala LocalSend + pembaruan (PC 4.1.1 · Android 4.1.1, 25 Des 2026)
- **Web, hanya laptop ini** (`lapMode()` = `isOnPc && myLocal`): nav Terima · Kirim · File; Perangkat disembunyikan dari nav (tetap di `#/perangkat`, tombol "Atur perangkat"). Rute: kosong/`#/` → `recv`, `#/terima`, `#/kirim`. `pageRecv`: status dari `GET /api/receiving` (sibuk = `activity.busy(4)`, kiriman terakhir dari `inbox`), kartu permintaan (`recvAsks`, dialog askDlg tidak muncul selama di Terima), Tolak/Tanya dulu = `accept_unknown`. `pageKirim`: `staged` (pilih/tarik/tempel), baris laptop dari `hubPeers` (HP disembunyikan sampai 4.2), ketuk/tarik ke baris → `setTgt(peer)` + `enqueue`; kartu unggahan dipindah ke `#kUpSlot`. Tab File: tarik file = simpan di laptop ini.
- **Pilih file** (`desktop.py` `PickApi.pick_files` → `app/localpick.py` → `GET /api/localpick/<kode>`): pemilih bawaan WebView2 terbuka diperkecil (bilah "Open" di pojok kiri bawah). Web memakai `nativePick()` bila `window.pywebview.api` ada, lalu file dibaca lewat server lokal dan dikirim seperti biasa.
- **Pembaruan laptop**: `CHECK_EVERY` 6 jam; cek diam saat Pengaturan dibuka (`/api/update/check?quiet=1`); kartu `#updBanner` + titik di `#setBtn`; "Nanti" disimpan (`db_updLater`). Status baru `waiting`: setelah unduh, tunggu `activity.busy()` (middleware menghitung unggahan `/api/files/upload*`, `/dbp/1/upload`), bisa dibatalkan.
- **Android**: `AppUpdate` (lihat bagian 4). Rilis ditandatangani `Android-App/kunci/dropbridge.keystore` (salinan kunci debug laptop Windows yang dipakai sejak awal; sidik SHA-256 sama dengan APK 4.1.0). Tanpa berkas itu jatuh ke kunci debug.
- **Uji**: test_dbp 53, test_security 26, test_updater lulus. Dicoba di browser dengan dua server: Terima, Kirim (pilih → ketuk Laptop B), kartu Terima di B, Baru masuk; kartu pembaruan dan "Menunggu kiriman selesai" (data tiruan). Pilih file dicoba di jendela desktop uji (pemilih penuh, file tersimpan). **Belum**: HP sungguhan, pemasangan pembaruan sungguhan.

## 9i. HP ikut menerima (PC 4.2.0 · Android 4.2.0, 25 Des 2026)
- Keputusan pengguna: menerima di latar dengan notifikasi tetap (bawaan nyala, bisa dimatikan), semua HP bisa menerima, batas 2 GB dari yang belum dikenal. Papan 10–13 di kanvas.
- **HP**: `Recv.kt` (server dbp/1 di port 8100–8110; file setengah jadi di `getExternalFilesDir/terima`, disimpan lewat `FileSaver`), `RecvService.kt`, `PromptActivity.kt`. `Peer`: `secretOk`, `trustIncoming`, `forgetById`, `linkById`, `sendTo`; `who()` kini memberi port. `Net.discoverAll(phones = true)` juga mengirim `{"t":"who"}` dan menerima `hello` dari HP (hanya tab Perangkat; pencarian laptop tetap laptop saja). Tab Perangkat: bagian "HP lain". Pengaturan: bagian "Terima". Tombol "Lihat" di kartu kiriman masuk membuka File yang masuk.
- **Laptop**: `GET /dbp/1/clips` (hak lihat); `/api/peers` memberi `reach` (HP Tepercaya pernah terlihat dengan alamat); tab Kirim menampilkan HP yang `here`/`reach`.
- **Ditunda**: menghapus jalur lama khusus aplikasi (PIN, `/api/outbox` + InboxJob, jawaban `DROPBRIDGE?`). Alasannya: HP gudang yang disambung PIN masih memakai semuanya; dibuang setelah semua HP 4.2 dan beralih ke sambungan kode.
- **Uji**: test_dbp 54, test_security 26, test_updater lulus. Emulator Android 10 (AVD `uji42`, port diteruskan `adb forward tcp:18100 tcp:8100`): 16 cek protokol lulus (tawaran belum dikenal → lembar Terima → kirim setengah + lanjut, posisi salah 409, jelajah 403, sambung kode → Tepercaya langsung masuk, rahasia salah 401, putus), antrean laptop asli (`sendq`) mengirim ke HP setelah Terima, file ada di Pictures/Download › DropBridge, notifikasi benar. **Belum**: HP ke HP sungguhan (butuh dua HP), siaran UDP di Wi-Fi sungguhan, HP sungguhan dengan layar mati lama.

## 9j. Rapikan Perangkat HP + Selamat datang sekali (PC 4.2.1 · Android 4.2.1, 25 Des 2026)
- Papan 14–25 di kanvas, disetujui ("gas semua").
- **Laptop**: `welcome_due()` hanya bila `welcomed` kosong (pertama pasang); `just_updated()` → `/api/info.updated` → pesan "Diperbarui ke X · Yang baru" (tautan catatan rilis GitHub), lalu `/api/welcomed`. Isi Selamat datang: Folder · Pasang aplikasi HP · Sambungkan HP (kode); QR browser di balik "Tampilkan QR". Pengaturan › Panduan awal. Status bawah judul: "Siap menerima di Wi-Fi ini" bila belum ada HP.
- **HP**: `OrbitMap` dihapus. Tab Perangkat baru (lihat tabel kelas). Isi berbagi browser pindah ke `ShareActivity`; dari Kirim › "HP lain tanpa aplikasi" (pilih file dulu) atau Perangkat › Cara lain › Terima. `Prefs.sendTo = "qr"` tidak dipakai lagi (dikembalikan ke "pc"; kode lama mode qr di `MainActivity` belum dibuang). Langkah 2 QR: tombol "Teman sudah masuk Wi-Fi → langkah 2" (HP tidak bisa tahu kapan tamu masuk Wi-Fi-nya). QR memakai Tailscale hanya bila tak ada Wi-Fi/hotspot.
- **Buat Wi-Fi / Gabung**: Buat Wi-Fi = hotspot khusus + QR Wi-Fi; Gabung = petunjuk + buka kamera bawaan (aplikasi tidak punya pembaca QR sendiri).
- **Tailscale antar-HP**: `hello` membawa `ts` (alamat 100.64/10); `Recv.Mate.ts` diingat saat bertemu di Wi-Fi; tab Perangkat mencoba `GET /dbp/1/info` ke alamat itu bila pasangan tak terlihat → "Lewat internet (Tailscale)". Antrean ke HP (bila HP tujuan mati) belum ada.
- **Halaman HP teman** (`host.html`): langsung ke File bila ada kiriman, "Unduh semua (N file)", tautan `GET /app.apk` (APK HP ini, butuh kode) untuk Android.
- **Uji**: test_dbp 54, test_security 26, test_updater lulus. Emulator: tab Perangkat (laptop asli terlihat di Sekitar), Cara lain, layar Terima dari HP tanpa aplikasi (izin lokasi ditolak → pesan + QR tetap), `/app.apk` 200 dengan kode benar / 401 salah, halaman teman terbuka, tujuan Kirim. Laptop: Selamat datang + "Tampilkan QR" + pesan Diperbarui (disimulasikan). **Belum**: Buat Wi-Fi dan Gabung di HP sungguhan, Tailscale antar-HP sungguhan.
- **4.2.12** (papan 52–55): `AppShare` = ServerSocket terpisah (8091–8099, maks 16 sambungan) yang hanya melayani halaman Pasang + APK dari `applicationInfo.sourceDir` (tanpa kode; isinya memang boleh dibagikan; CSP ketat di halaman). Kemajuan dicatat per IP (`Dl.sent/total/done`); "selesai" = semua byte sudah ditulis ke soket (lewat adb forward selalu cepat selesai karena di-buffer; di Wi-Fi sungguhan mengikuti kecepatan teman). `Cleanup`: hapus berkas > 10 menit di `cacheDir` (kecuali `host` saat berbagi aktif), `files/terima` (kiriman terputus), dan berkas `filesDir/titip` yang tidak tercatat di `Titip.all()`; antrean `filesDir/queue` tidak disentuh. Notifikasi: Android 13+ minta izin sekali (`notifAsked`), sesudahnya buka `ACTION_APP_NOTIFICATION_SETTINGS`. Laptop: `#shareSet` (hanya lokal + `android.available`) → `#/perangkat` + `setAddTab('apk')`. Uji: emulator (Pengaturan, Bersihkan 3 MB, halaman Pasang + unduh APK utuh 999.754 B lewat adb forward), browser (Bagikan → QR), test_dbp 57/0, test_security 26/0.
- **4.2.13** (papan 56): `Fav` (Prefs `favs`, satu id per baris; laptop = `id` atau `server`; laptop aktif otomatis favorit; dihapus saat Lupakan/Putus). `PcPicker` (hanya dibuka dari Kirim › Ganti, `onQr != null` = mode lengkap) mencari `Net.discoverAll(3, phones = true)` + mencoba alamat terakhir/Tailscale HP tepercaya yang tidak menjawab siaran (bersamaan, `Peer.info` 4 dtk). Tampil: tepercaya terjangkau + favorit; lainnya dihitung di catatan "N perangkat tidak terjangkau" (ketuk → Perangkat). Di sekitar = `found` yang bukan PC tersimpan/mate/HP ini; > 4 → 3 + "+N lainnya". HP favorit tak terjangkau → `PeerSendActivity.openOffline` (Titip). Perangkat › ⋮ dapat "Jadikan favorit / Hapus dari favorit". Laptop tidak berubah (hanya nomor versi).
- **4.2.14** (papan 57–59): dock = CSS `html:not([data-nav="top"]) .mainnav` di layar ≥700px (localStorage `db_nav`). Bahasa web: `Web/i18n.js` — teks sumber Indonesia di kode jadi kunci; `t('...')` dan `` T`...${x}...` `` (pola `{}`) mencari di kamus `EN`; `translateDom` menerjemahkan HTML statis saat dimuat; pesan `detail` dari server diterjemahkan di `api()`. Pilihan di localStorage `db_lang`; di laptop sendiri juga disimpan ke server (`POST /api/settings/lang`, config `lang`: ""/id/en) untuk tray dan notifikasi (`PC-App/app/i18n.py`, `tr()`). Installer: `[Languages]` en + `installer/Indonesian.isl`, `LanguageDetectionMethod=uilanguage`.
- **4.2.15** (papan 60): `L.kt` — `L.t("teks")` / `L.f("... {} ...", x)`; kamus `assets/i18n_en.tsv` (kunci = teks Indonesia dengan escape Kotlin; sudah termasuk pesan server dari `Web/i18n.js`). `L.t` juga mengenali pola `{}` dan menerjemahkan isiannya, dipakai untuk teks yang baru diterjemahkan saat tampil: `Status.line` (dibandingkan di `Beat`, `Conn`, `MainActivity`, jadi tetap Indonesia di kode; `Conn.kt`, `Beat.kt`, `Uploader.kt` sengaja tidak dibungkus) dan `e.message` dari laptop (`L.tn`). Pesan yang dikirim ke perangkat lain (`Recv.fail`, `detail` di `HostServer`) tidak diterjemahkan pengirim. Ganti bahasa = Prefs `lang` + layar dibuat ulang lewat `Ui.themeStale`. `FolderPicker.isRoot` menerima "Tanpa folder" dan "No folder". Halaman tamu: kamus `EN_T` di `host.html` (ikut `navigator.language`); halaman APK: `AppShare.page(en)` dari `Accept-Language`.
- **4.3.0** (papan 61–65): `PC-App/app/share.py` (satu pembagian aktif: draf → aktif → berakhir; mode, kode, batas waktu, pencatat yang mengambil; salinan unggahan di `data/share/<id>`, file dari pemilih jendela tidak disalin), `routes/share.py` (pemilik `/api/share/*` hanya dari laptop ini, penerima `/api/share/nearby|peer`, aplikasi `/dbp/1/share`, browser `/bagi` + `/api/bagi`). Ringkasan ikut `core.me()` → siaran `hello`; `note_hello` menyimpan `share` di daftar Sekitar. Web: kartu di `pageRecv`, dialog `shareDlg`/`shareView`, halaman `Web/bagi.html` (kamus EN sendiri). Uji: `tools/test_share.py` (32). Protokol: `design/protocol.md` 5.6.
- **4.3.10** (papan 98–103): Android `Prefs.photoMaxKb`/`filesPc`, `ImageShrink.MAX_BYTES` jadi getter dari Prefs + HEIC (API 28+), `Ui.Tool(value, dim)` label nilai tengah bawah + titik keadaan kanan bawah, `Ui.photoLabel`/`compressSheet`/`topSheet`, `DevTiles.viewablePcs()` (aktif + tepercaya terjangkau dengan hak view), `BrowseActivity` baris pcBar + `pickPc`/`switchTo` (token `Peer.TOKEN+id`, base alamat temuan). Web `#tShrink` + `#cmpDlg` + baris `#cmpBtn`, `photoLimit()` dari `db_photo_kb`; tab File `#fPc` + `#pcDlg.topsheet` → `openPeerView`.
- **4.3.9** (papan 96–97): `Web/app.js openPeerView` ditulis ulang (state `gv`, `renderGv`, `renderGvCrumbs`; memakai kelas `.flist.grid-view` dan `.grid` tab File; lembar `dialog.gv-wide`; satu pilihan kotak/daftar `pref.fileView`). `routes/peers.py` `/zip` meneruskan `/dbp/1/zip`. `peer/core.probe_missing()` dipanggil dari `discovery._announce` tiap 30 dtk: Tepercaya tanpa kabar 35 dtk → GET `/dbp/1/info` ke `addrs[:2]` paralel, id cocok → `note_hello` (port = alamat yang menjawab). Android `DevTiles.scan` menanyai `Recv.mates()` lewat `addr` lalu `ts` (paralel, ≤5 dtk). Tes: test_dbp 59.
- **4.3.8** (papan 83–95): Android `Ui.meLine()` (status HP ini untuk semua kepala layar), `Ui.info/hintRow` (ⓘ + lembar), `Ui.empty` (pola kosong), `Ui.done` (toast ✓), `Ui.askName` (dipakai Terima + Pengaturan); `Ui.switch` jalur FILL/abu + bulatan putih; `Tokens.TEXT_MUTED` terang #3E4F4B (juga `Web/tokens.css`, `design/tokens.json`). `Waiting.kt` menanyai komputer tepercaya yang terjangkau `GET /dbp/1/waiting` (paling sering 20 dtk; dari `MainActivity.refresh` dan `QueueActivity`); `POST /dbp/1/waiting/kick` = `sendq.kick()`. Badge Antrean = `Queue` + `Titip.all()` + `Waiting.count()`. Istilah diganti lewat skrip (literal string saja, bukan nama variabel/kunci Prefs). Tes: test_dbp 58.
- **4.3.7** (log pengguna: `FileNotFoundException ×64`, nama `1798383735245.jpg`): Galeri Xiaomi (2306EPN60G, Android 13) membagikan salinan sementara yang dihapusnya cepat. `SendActivity` kini `Queue.add(shrink=false)` untuk semua, lalu `Queue.shrinkItem()`; FileNotFound tidak dicoba ulang dan lembar gagal tanpa Coba lagi. `PeerSendActivity` sama (salin semua → kecilkan). `HostActivity.pickLaptop` mengosongkan `DevTiles.peer`.
- **4.3.6** (laporan pengguna: 75 foto, 43 masuk antrean): `Queue.add(..., why)` menangkap Throwable dan memberi alasan; `SendActivity.queueAndFinish(folder, only, already)` mencoba ulang yang gagal sekali (jeda 0,6 dtk), lalu `showFailed` (lembar, Coba lagi yang gagal) + `Diag.note` ringkasan jenis galat. `PeerSendActivity` menyalin dengan 2 percobaan + Toast jumlah gagal. `HostActivity.sendPhone()` = `DevTiles.peer` + tab Kirim. Penyebab pasti di HP Honor belum diketahui; tunggu isi Salin info masalah.
- **4.3.5** (papan 78–82): `PeerSendActivity` tidak lagi memakai AlertDialog; lembar `Ui.sheet` dengan keadaan jalan/selesai/gagal (`busy`/`hidden`: tutup lembar saat jalan = lanjut di latar, selesai = Toast, gagal di latar ke HP tepercaya = sisa otomatis dititipkan). `Peer.sendEach` dapat `onBytes(i, bytes)`. `SendActivity.streamsOf` menggabung EXTRA_STREAM + ClipData (Galeri dengan banyak foto bisa mengirim daftar tak lengkap). `PcPicker.open(onPeer=…)`: dari kotak Lainnya…, ketuk HP = `DevTiles.peer`. `DevTiles.header()` = KIRIM KE + ↻ + "Mencari perangkat…"; web `#kScan`. `ReceiveActivity.modeHint` per mode.
- **4.3.4** (papan 74–77): Android `ShareGet.have` kini disimpan di Prefs `bagiHave` (sid → id item, 30 terakhir) + `ShareGet.count(sid)`; `Inbox` Prefs `recvClearBy` (nama → waktu bersih) dan `recvClearSid` (nama → sid pembagian yang dibersihkan), `Sender.canClear/seen/gotFiles`, unduhan sendiri (batch `bagi-…`) tidak dihitung baru, sudah dilihat > 24 jam disembunyikan. Laptop `routes/share.py` `_have` (sid → id, di memori) → `/api/share/nearby` `sid`+`got`, `/api/share/peer/{id}` `have`, fetch tanpa ids = yang belum diunduh; `inbox.add` menyimpan `via: "bagi"`; web localStorage `dbInboxClear`/`dbInboxClearSid`, tombol `#recvClear`.
- **4.3.3** (papan 67–73): Android `DevTiles.kt` (kotak tujuan bersama tab Kirim dan `SendActivity` menu Bagikan; Prefs `sendPeer` = HP tujuan, kosong = laptop aktif `Pcs`; laptop tersimpan dicocokkan ke siaran hello lewat id/alamat/nama karena id hello ≠ pc_id), `PeerSendActivity.sendNow` (kirim daftar uri langsung + kecilkan foto), foto langsung ke HP dikumpulkan lalu dikirim sekali; `Inbox.kt` (kelompok per pengirim dari `Recv.log` + `Recv.shares`, tanda baru per pengirim di Prefs `recvSeenBy`, lembar bawah). Laptop: `renderKirim` kotak + `#kTgt`/`#kGo`, `renderInbox` (Terima), `/api/receiving` 30 kiriman terakhir; tombol `#shareBtn` dihapus (masuk lewat `#kShare` di Kirim).
- **4.3.2** (papan 64, 66): `Recv.until` (Prefs `recvUntil`, ms) + `Recv.timed/mode/setMode/extend/announce`; `RecvService.want()` = `Recv.on || Share.active || Recv.timed`, pengawas di `RecvService` mematikan saat habis; notifikasi `RecvNote.idleNote` cabang "Menerima sampai" (aksi `recv`=more/stop di `RecvActionReceiver`). Siaran `hello` membawa `recv_left`; `Recv.Near.recvUntil` + `Recv.untilText(id)` dipakai `HostActivity`/`PcPicker`; laptop `core._until` → `until` di `/api/peers` → `devStatus(..., until)` di `app.js`. Gambar kecil: laptop `routes/share.py _thumb` (pakai `services/thumbs`), HP `Share.thumb` (BitmapFactory, ±320 px, cache memori) dan `ShareGet.thumb`; kisi `ShareViewActivity.photoGrid` + `SquareBox`. test_share 35.
- **4.3.1** (papan 61–64): Android `Share.kt` (`Share` = pembagi, aturan sama dengan `share.py`: mode, kode 4 angka, 5× salah per alamat = blok 60 dtk, 40× = kode baru; `ShareGet` = penerima, unduh lewat `FileSaver.saveUri` + `Recv.add`), `ShareScreens.kt` (`ShareNearActivity` pembagi, juga penerima menu Bagikan Android; `ShareViewActivity` isi pembagian), jalur di `PeerServer` (`Recv.kt`: `/dbp/1/share`, `/bagi` dari `assets/bagi.html` yang disalin `build_apk.bat` dari `Web/bagi.html`). `RecvService.want()` = `Recv.on || Share.active` (tetap di latar selama berbagi; notifikasi `RecvNote.idleNote`). Siaran `hello` membawa `share`; `Recv.Near.share` + `Recv.shares()` untuk Terima. Nama menu Bagikan dari `res/values(-in)/strings.xml`.
- **4.2.11** (bug dari pengguna): sejak 4.1.1 `#kPickText` (Kirim laptop) memakai `prompt()`, dan `openText()` hanya terpasang di `#tText` (baris ikon HP browser), jadi riwayat Teks tidak bisa dilihat di laptop. Kini `#kPickText` → `openText(true)` (`textStage`): lembar `#textDlg` lengkap; tombol "Pilih tujuan" memanggil `stage()` dengan `teks-*.txt` lalu menutup lembar. Daftar ikut `refresh()` tiap 4 dtk saat terbuka. Android hanya naik nomor.
- **4.2.10** (audit 26 Des): **Bukti identitas**: sebelum Bearer dikirim, pemanggil `GET /dbp/1/info?nonce=<hex>` + `X-DBP-From`; penerima yang mengenal pemanggil menjawab `proof` = HMAC-SHA256(rahasia, `dbp1|nonce|idPenjawab|idPemanggil`) hex. Laptop: `client.verify/_ensure` (cache (alamat,id) 300 dtk) di `call`/`open_stream`, `locate` memakai verify, `core.proof/mark_proves` (`proves` di devices.json); HP: `Peer.verify`, cek di `Peer.auth` (cache host:port|id 5 mnt, gagal = NetError 421), `dbpProven` di Prefs; Titip memilih alamat lewat verify. Versi lama tanpa `proof` diterima sampai perangkat itu sekali membuktikan diri. Siaran UDP hello tidak lagi langsung mengubah alamat/nama Tepercaya: `client.confirm_later` / `Peer.confirmLater` (maks 1×/menit/perangkat) memverifikasi dulu. **Disk**: `storage.has_space(n)` (sisa ≥100 MB) → tawaran dbp 507 `disk_full`, unggah browser 507. **Batas sambungan**: Semaphore(32) di PeerServer + HostServer, uvicorn `limit_concurrency=100`. **Header**: `X-Frame-Options: DENY` + CSP `frame-ancestors 'none'`. **Kode mati**: `Net.rename`/`Net.logout` dibuang. test_dbp 57.
- **4.2.9** (papan 46–51, paket 3 #6): HP: `Net.ensureToken` hanya jalur dbp/1 (`Peer.link(Prefs.pcId)`, juga sambungan PIN yang sudah naik kelas); tanpa itu `NetError(401, Net.RELINK)`. `Net.needsRelink()` (ada PIN, tanpa link) → kartu oranye "Laptop perlu disambung ulang" di Perangkat + baris laptop "Perlu disambung ulang"; Sambung ulang = PairSheet bila laptop terlihat, kalau tidak `manual()`. Dibuang: `Inbox.kt`/`InboxJob` (outbox lama), `Peer.upgradeLater`, `PcPicker.askPin`, tombol "Pakai PIN" di PairSheet, kolom PIN di Isi alamat manual (kini: alamat → `Peer.info` → PairSheet). `Peer.request` memetakan DELETE `/api/clips/{id}` dan POST `.../restore` ke dbp/1; `Net.rename`/`logout` diam di code mode. Laptop: `DELETE /dbp/1/clips/{id}`, `POST /dbp/1/clips/{id}/restore` (hak view); `core.note_hello` memperbarui nama perangkat Tepercaya (pengganti ganti-nama lewat sesi PIN). TETAP di laptop: `/api/login` + outbox untuk browser HP tanpa aplikasi (dan aplikasi lama sampai diperbarui). ↻: HP `Ui.screen(onRefresh)` di Perangkat (`search`, "Cari lagi" dihapus), Kirim (`reloadAll`, ikon Muat ulang di baris ikon dihapus), Terima (RecvService.ensure + refresh); `Ui.updated()` = toast "Diperbarui HH.mm". Web `#refreshBtn` tampil di semua tab kecuali welcome/modehome, aksinya per `route.type`; `#tRefresh`, `#kRefresh`, `#peerRefresh` dihapus. test_dbp 55 (baru: hapus + kembalikan Teks lewat kode). Emulator: kartu sambung ulang → alamat manual → kode → laptop uji Sambung → Kirim/File lewat dbp; ↻ di 4 tab. Browser: ↻ Perangkat/Kirim/Terima → "Diperbarui".
- **4.2.8** (papan 43–45, paket 3 #4): HP `Titip.kt` = antrean HP → HP. File disalin ke `filesDir/titip/<qid>`, daftar di Prefs `titip` (qid, peer, name, path, size). Pemicu kirim: `Recv.noteHello` (HP tepercaya terdengar → `Titip.wake()`), `HostActivity.search()`, tombol Coba sekarang, dan `TitipJob` (JobScheduler id 4713, jaringan apa saja, jeda 1 menit, mundur eksponensial 2 menit). Alamat dicoba: `Recv.near`, `Mate.addr`, `Mate.ts`, dicek `Peer.info` id-nya dulu. `Peer.sendEach` = `sendTo` + `onSent(i)` per file, jadi yang sudah terkirim langsung dihapus dari titipan. `PeerSendActivity`: extra `offline` (`openOffline`) langsung menawarkan titip; kirim ke HP tepercaya yang gagal/terputus menawarkan titip sisa file (`Titip.offer`, papan 43). Kelola perangkat: baris HP "⏳ Titip N file", ketuk = `Titip.sheet` (papan 45: ✕ per file, Batalkan semua, Coba sekarang); ⋮ › Lihat titipan; Putus membuang titipan. Notifikasi `Notify.titip`. Hanya tepercaya; kirim sekali (ditanya) tetap langsung. Laptop tidak berubah (hanya nomor versi). Uji emulator dengan HP tiruan (`scratchpad/fakepeer.py`, dbp/1 info/offer/upload): titip saat mati, Coba sekarang saat mati/hidup, tugas latar (`cmd jobscheduler run -f`) mengirim saat aplikasi di belakang, salinan terhapus, notifikasi muncul.
- **4.2.7** (papan 39–42): Web `#pageRecv` punya `.recv-noapp` (`[data-addr]`, `#qrOff`, `#pinRow`, dipindah dari kartu Tambah perangkat) dan `.recv-hint` (`#recvHintName`); tab `hp` di `.add-tabs` jadi "Beraplikasi" (penjelasan saja). HP: `ReceiveActivity.meHint`; `HostActivity.otherWays()` = sheet "Tambah perangkat". `auth.LoginIn.peer` (= `Peer.myId`, dikirim `Net.ensureToken`) disimpan di sesi, keluar di `/api/devices` dan `known_phones` (`peer`); `pinFor` dan `renderKirim` mencocokkan lewat `peer`, nama hanya bila `peer` kosong (aplikasi lama). Kode Host sudah baru tiap berbagi dinyalakan (HostService), tidak diubah.
- **4.2.6** (papan 37–38): `pc_name` di `/api/info`, jawaban `DROPBRIDGE?` (`discovery.reply()` dibuat tiap kali) dan `from` outbox memakai `peer.core.my_name()`. HP: `Pcs.learnNames(found)` (HostActivity, PcPicker) memperbarui nama tersimpan lewat kode tetap. Salin info: laptop `GET /api/diag` (`_pc_only`, teks dari inbox + sendq), tombol `#diagBtn`; `copyText` menaruh textarea cadangan di dalam `dialog[open]`. HP: `Diag` di Prefs.kt (`Status.line` setter mencatat pesan penting ke Prefs `diagLog`, 20 terakhir) + baris di MoreActivity › Tentang. Rilis/ dibersihkan (sisa 4.2.3+). Tautan pasang aplikasi di halaman tamu sudah ada sejak dulu (`apkTip`).
- **4.2.5** (papan 31–36, tanpa tombol Foto di baris laptop): HP `MainActivity` masih peluncur di manifest, tapi saat dibuka dari ikon langsung membuka `HostActivity` lalu menutup diri (pintasan layar utama lama tetap jalan). `Ui.goTab`: dasar tumpukan = Perangkat. Urutan `bottomNav` Perangkat, Kirim, Terima, File. `HostActivity` extra `manage` = layar Kelola perangkat (semua tepercaya, status `Seen`); tanpa itu hanya yang terjangkau + baris "Kelola perangkat (N)". `AppUpdate.card` pindah ke `HostActivity`. Notifikasi tetap "siap menerima" membuka tab Terima. Web: nav diurutkan ulang, laptop terbuka di `more` (Perangkat), `#/perangkat/kelola` (`route.name === 'kelola'`) di `renderPeers`. Antrean HP → HP menyusul di 4.2.8.
- **4.2.4** (audit ganda, disetujui "eksekusi 8 perubahan + B + warna"): warna `INDIGO*`/`Tokens.GUEST` dihapus (tokens.json, build_tokens.py, `Ui.HERO`/`HERO_SOFT` untuk kartu QR; host.html `--acc` tosca). `ShareActivity` satu arah (`recv` = tanpa kartu bagikan; dari Kirim = tanpa kartu masuk). Kode mode "qr" lama di `MainActivity` dihapus. B: `Seen` (HostActivity.kt) mencatat terakhir terlihat; Tepercaya diurutkan terjangkau dulu, sisanya `alpha 0.6`, > 30 hari dilipat; web sama (`.dev-row.far`, `showOld`). Web: peta tata surya (`hubMap`, `planetDlg`, legenda, CSS `.space/.ball`) dihapus; `devStatus()` satu-satunya teks status; `#hubList` (PIN) digabung ke kartu Perangkat (`peerRow` + `pinRow`, HP PIN dicocokkan ke HP Tepercaya lewat nama, `pinFor`). Kirim laptop (`renderKirim`): HP Tepercaya terjangkau → `/api/peers/send`, tidak terjangkau tapi ada sesi PIN → `/api/outbox` (dititipkan), HP lama/browser PIN ikut tampil; `sendFilesTo({peer}|{pin})`. `inbox.py` disimpan di `data/inbox.json`. Dibiarkan sengaja: dua daftar di kode HP (`Pcs` + `Recv.mates`), dua server HP (8080 browser, 8100 aplikasi). Dialog lama `tgtDlg` (halaman `#/`) masih ada untuk browser non-lokal.
- **4.2.3** (papan 26–30): `ReceiveActivity` = tab Terima HP (`Ui.TAB_RECV`, urutan Terima · Kirim · File · Perangkat; titik merah `Recv.unseen()`/`Ui.syncDots()`; `Recv.live` untuk "Sedang masuk"). Semua yang masuk dicatat di `Recv.log` (dbp, cara lama `Inbox`, browser `HostServer /up`). Dipindah ke Terima: nama HP, Tolak/Tanya dulu, saklar latar, Terima dari HP tanpa aplikasi. Dihapus: kartu HP ini di Perangkat, baris Nama/Terima di Pengaturan, saklar "Terima file dari laptop" (kini ikut `Recv.on`), kartu kiriman masuk + "Tambah perangkat" di Kirim, daftar terima kedua di `ShareActivity`. Laptop: `#peerRename`/`#peerUnknown` dan "Atur perangkat" dihapus. Ganda yang sengaja tetap: notifikasi + tab Terima (aplikasi bisa tertutup); kirim dari Kirim + ketuk di Perangkat.
- **4.2.2**: tab Perangkat kembali di menu laptop (`applyLapNav`). Bug: sejak 4.2 proses HP terus hidup (RecvService), jadi `Conn.connect` tidak terulang dan `Prefs.pcVersion`/`apkVersion` basi setelah laptop update → kartu update HP tidak muncul. Kini `Conn.applyInfo` dipanggil juga oleh `Beat.tick` saat laptop kembali atau info > 5 menit. HP 4.2.0/4.2.1 cukup ketuk Kirim › Muat ulang sekali.
- Catatan build: di sesi Claude, `build_apk.bat` gagal karena variabel `NoDefaultCurrentDirectoryInExePath`; bila dijalankan biasa tidak masalah.

## 10. Bug yang pernah terjadi (agar tidak terulang)
- Kelas CSS `.lg` dipakai dua kali (legenda vs tombol besar) → "Pilih file" di HP rusak. Legenda kini `.lgd`.
- Toast/menu di dalam `<dialog>` tertutup lapisan atas → dipindah ke dialog yang terbuka.
- Status laptop basi saat laptop mati → diperbaiki dengan `Beat` (3.2.1).
- Di HP, orbit menimpa matahari → jari-jari orbit dihitung dari ukuran matahari.
- `tar` di laptop gagal menimpa file tanpa `--overwrite` (izin hapus terbatas).
