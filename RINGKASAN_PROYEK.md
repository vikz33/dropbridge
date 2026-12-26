# DropBridge — Ringkasan Proyek untuk Melanjutkan

> Dokumen serah-terima untuk Claude di chat lain. Baca seluruhnya sebelum mengerjakan apa pun.
> Kondisi per **26 Desember 2026**, versi terakhir **PC 4.2.10 · Android 4.2.10** (4.0–4.2.10 selesai di kode; exe, deb, APK 4.2.10 sudah dibangun di `Rilis`; diuji di emulator, belum di HP sungguhan; bagian 9f–9j).
> Android 3.3.1 ke atas belum diuji di HP sungguhan.
> **Arah: DropBridge 4 "Semua perangkat setara" (bagian 8a, `design/protocol.md`). Berikutnya 4.2 (HP menerima, HP↔HP).**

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
│  │                  test_guest.py, test_security.py, test_updater.py
│  └─ app/
│     ├─ version.py   VERSION = "4.0.0"
│     ├─ main.py      app FastAPI, memasang semua router, `guard` mode tamu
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
│                     protocol.md (SUMBER TUNGGAL protokol 4.0, belum ada kodenya)
├─ .github/workflows/cek.yml  cek otomatis tiap push (Android dikompilasi, uji laptop di Ubuntu)
├─ Rilis/             hasil build (APK, Setup.exe, .deb + .sha256); TIDAK ikut Git
├─ build_semua.bat    build APK + exe + .deb sekaligus
├─ rilis_github.bat   unggah exe + deb + apk ke satu rilis GitHub (menolak bila ada commit belum di-push)
├─ README.md          dokumentasi pengguna + catatan per versi
├─ PANDUAN_TIM.md     penjelasan proyek untuk tim
└─ RINGKASAN_PROYEK.md  (file ini)
```

---

## 3. Server PC-App (teknis)

- **Login:** HP memasukkan PIN laptop → sesi. Perangkat baru bisa berstatus `pending` (laptop harus menekan Izinkan). Hak bertingkat: `send` (hanya kirim) < `view` < `get` < `full` (lihat/kelola file). Kunci perangkat tetap = `dev`; sejak 3.4.1 tiap perangkat yang diizinkan juga punya **rahasia sendiri** (kode `dev` saja tidak cukup).
- Helper: `require_auth`, `require_full`, `_pc_only` (hanya dari laptop itu sendiri, di `routes/system.py`), `is_this_pc`.
- `auth._kind_of` → jenis perangkat; User-Agent `DropBridge-PC/<ver>` dianggap "Laptop".
- **Endpoint penting:**
  - File: `/api/files/upload-raw?folder&name&last_modified` (upload bisa dilanjutkan, cegah duplikat), `/api/files/incoming?since=`
  - Folder: `/api/folders` (bertingkat maks 3, "Tanpa folder" = folder `""`)
  - Teks: `/api/clips` (GET/DELETE butuh full; POST semua), `POST /api/clips/{id}/restore` (urungkan 30 dtk)
  - Laptop → laptop (relay): `/api/remote/*` → peers, login (PIN + izin di laptop tujuan), status, folders, upload. Token di `data/peers.json`.
  - Laptop → HP (model tarik / outbox): `/api/outbox/*`. File di `data/outbox/<devkey>/<id>.bin`, indeks `data/outbox.json`. HP aplikasi mengambil sendiri; browser lewat kartu Unduh (`?mark=1`). Menunggu 7 hari, lalu dibuang.
  - `/api/info`, `/api/session`, `/api/peers`, `/api/storage/open-data`.

## 4. Aplikasi Android (teknis)

File utama (paket `com.dropbridge.app`):

| File | Isi |
|---|---|
| `MainActivity` | Tab **Kirim**: kartu tujuan (laptop+folder ATAU HP tanpa aplikasi/QR), Foto langsung, Pilih file, baris ikon (Semua folder, Muat ulang, Teks, Antrean, Foto kecil, Tambah perangkat) |
| `BrowseActivity` | Tab **File**: daftar/ikon, isi folder, unduh + penanda "sudah di HP" (Downloaded.kt) |
| `HostActivity` | Tab **Perangkat** (4.2.1): kartu HP ini (nama ✎, siap menerima, Tolak/Tanya dulu) · Tepercaya (laptop + HP) · Sekitar. Ketuk = kirim, ⋮ = menu. "Cara lain menyambung": Buat Wi-Fi, Gabung, Isi alamat manual, Terima dari HP tanpa aplikasi |
| `ShareActivity` | (4.2.1) "Ke / Terima dari HP tanpa aplikasi": mode host browser + Wi-Fi sendiri (2 QR) atau 1 QR bila satu jaringan; file dibagikan/diterima, tamu |
| `PeerSendActivity` | (4.2.1) layar transparan: pilih file → kirim dbp/1 ke satu perangkat (HP/laptop), Tepercaya langsung, belum dikenal ditanya |
| `MoreActivity` | Pengaturan: Perangkat ini, Pengiriman, Tentang (versi cocok?), Keluar |
| `Beat` | cek denyut laptop tiap 10 dtk saat layar terlihat; gagal 2× = tidak terjangkau |
| `HostServer`/`HostService`/`Hotspot` | server mini di HP untuk tamu browser (port 8080–8090, kode 6 angka), `Guest` = tamu tanpa identitas, hilang 2 menit |
| `Net`, `Conn`, `Pcs`, `PcPicker` | cari laptop (UDP), login, simpan banyak laptop, lembar "Kirim ke mana?" |
| `Queue`, `Uploader`, `UploadService`, `AutoSend` | antrean + kirim lanjut + kirim otomatis (JobScheduler) |
| `Inbox` (+`InboxJob`) | ambil kiriman laptop→HP (tiap 10 dtk saat terbuka, tiap 15 mnt di latar) |
| `Ui`, `Tokens` | komponen UI, warna dari tokens.json, font Plus Jakarta Sans + IBM Plex Mono (offline) |
| `Peer` (4.1) | protokol 4 dari HP: identitas (`dbpId`), laptop Tepercaya (`dbpLinks` per pc_id), naik kelas dari PIN, sambung kode, kirim (offer + upload lanjut), penerjemah `/api/*` → `/dbp/1/*` untuk laptop sambung-kode (token `dbp:<pc_id>` di `Net`) |
| `PairSheet` (4.1) | lembar Sambung (kode 4 angka, Kode cocok, Pakai PIN) + `DevRow` baris daftar perangkat |
| `Recv` + `PeerServer` (4.2, Recv.kt) | HP menerima lewat dbp/1: info, sambung (kode), tawaran, kirim+lanjut; jelajah 403. Catatan `mates` (HP lain/laptop yang menyambung ke HP), `recvLog`, siaran `hello` yang terdengar |
| `RecvService` / `RecvNote` / `BootReceiver` (4.2) | layanan tetap `connectedDevice` + UDP 47800 (jawab `who`, umumkan `hello` tiap 30 dtk), notifikasi siap/menerima/Terima-Tolak/selesai/teks; mode ringan tanpa notifikasi bila `recvOn` mati |
| `PromptActivity` / `ReceivedActivity` (4.2) | lembar Terima/Tolak & Sambung (papan 2), daftar File yang masuk |
| `AppUpdate` (4.1.1) | pembaruan aplikasi dari laptop: versi APK dari `/api/info` (`android`), kartu di tab Kirim, unduh `/api/app/android` ke cache, layar pasang Android |
| `Prefs` | penyimpanan; `sendTo` = "pc"/"qr", `hubList`, `receiveFromPc`, dll |

- Warna: **teal = laptop/utama, indigo = HP lain/berbagi**. Mode gelap/terang/ikuti HP.
- `Status.line` (teks status lama) masih dipakai; untuk "terjangkau?" pakai **`Beat.alive()`**, jangan `Status.line.startsWith("Tersambung")`.

## 5. Web

- Satu halaman (`index.html` + `app.js`), rute hash: `#/` Kirim, `#/folders` File, `#/ekosistem` (alias lama `#/hubungkan`).
- Laptop: "Kirim ke mana?" (laptop ini, laptop lain lewat relay, HP lewat outbox). HP browser: kartu Unduh untuk file dari laptop.
- Peta tata surya pakai CSS rotation, berhenti saat tab tersembunyi/baterai < 20%/reduced motion.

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

Catatan: fitur Android 3.2.0–3.3.0 baru **lolos kompilasi**, belum terbukti di HP sungguhan; 3.3.3 dan 3.4.1 bahkan belum dikompilasi (lihat bagian 9).

---

## 7. Cara kerja teknis Claude sebelumnya (alur kerja)

- **Sekarang (sejak Des 2026):** Claude Code di aplikasi desktop bekerja **langsung** di `C:\Dev\DropBridge` (Windows, PowerShell/Git Bash). Tidak perlu salinan cloud atau sinkron tar.
- Cara lama (arsip): salinan kerja di cloud `/mnt/user-data/outputs/DropBridge` + device bridge (`~/mnt/Dev/DropBridge`), sinkron dengan tar `--overwrite` + cek md5.
- **Commit** memakai identitas: `git -c user.name=vikz33 -c user.email=nudistian.contact@gmail.com commit ...` dan diakhiri baris:
  ```
  Co-Authored-By: Claude <noreply@anthropic.com>
  ```
  (sesuaikan dengan baris atribusi sesi baru). Jangan pernah membagikan email pribadi pengguna ke layanan luar.
- **Push dilakukan pengguna sendiri** (`git push`). Per 25 Des semua commit sudah ter-push (`main` = `origin/main`).
- Uji otomatis PC (dari folder `PC-App`): `python tools/test_guest.py`, `python tools/test_security.py`, `python tools/test_updater.py`.
- Cek kompilasi Android tanpa Gradle: `kotlinc -cp android34.jar *.kt` (android.jar API 34). Build APK sungguhan dilakukan pengguna lewat `build_semua.bat`.
- Uji web: jalankan `PC-App/run.py` dengan HOME terpisah (port 8765), uji pakai Playwright; HP disimulasikan dengan header `x-forwarded-for` + host `192.0.2.2`.
- **Ilustrasi desain** ada di kanvas Design "DropBridge Remake": https://claude.ai/artifact/YY9Szic7Nebz9i3fBwgXGY (bagian Batch 1, 2, 3, 3.2, 3.3 "Satu pintu kirim"). Ilustrasi HP↔HP (belum dikerjakan) sudah ada di sana: papan `KH_Kode`, `KH_HPApp`, `KH_Terima`.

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
- Tahapan: 4.0 PC (laptop↔laptop) → 4.1 Android kirim+jelajah → 4.2 Android menerima (HP↔HP) → 4.3 TLS → nanti opsional kompatibel LocalSend.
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
1. **Tunggu hasil uji pengguna** (daftar cek di bawah + uji 3.3.2–3.4.1 di 9b–9e). Perbaiki bug yang dilaporkan dulu.
2. ~~Pertanyaan terbuka~~ sudah diputuskan 25 Des (`design/protocol.md` bagian 9): nama bawaan = nama komputer/model HP; terima dari yang belum dikenal **menyala** (Terima/Tolak, bisa dimatikan); batas **2 GB** per tawaran dari yang belum dikenal.
3. ~~4.0 — PC~~ dan ~~4.1 — Android~~ selesai di kode 25 Des (bagian 9f, 9g). Sisa: build PC + uji pengguna (dua laptop, dan HP gudang setelah update). Lalu **4.2** (HP menerima: HP↔HP, laptop→HP lewat dbp, Teks lewat dbp, jalur lama untuk aplikasi dihapus), 4.3 TLS.
4. Dibatalkan oleh 8a: lanjutan mode tamu, "Keluarkan tamu" (task #89). HP↔HP (task #92) kini masuk 4.2 dengan model Tepercaya (menggantikan rencana kode 6 angka dan ilustrasi KH_*). Mode menerima HP "Saat aplikasi terbuka / Selalu menyala" tetap berlaku di 4.2.

### Usulan yang belum diputuskan pengguna
- ~~Batch 4 HTTPS~~ → masuk 4.3 (TLS antar-aplikasi; browser tetap HTTP). Paket 3 disetujui 26 Des 2026: urutan #4 titip HP → HP (4.2.8, selesai) → #7 TLS (4.3; perangkat lama beralih sendiri tanpa sambung ulang, 4.3 tetap bicara dengan 4.2 selama peralihan, perlu diputuskan pengguna) → #6 buang jalur lama PIN-aplikasi/outbox (selesai 4.2.9; PIN browser tetap). #7 TLS DITUNDA atas keputusan pengguna (Wi-Fi kantor + hotspot sendiri); bila dipakai di Wi-Fi umum, usulkan dulu tanda tangan HMAC (rahasia dbp/1 kini terkirim polos sebagai Bearer).
- ~~Kompilasi APK otomatis di GitHub Actions~~ ada sejak 4.1: `.github/workflows/cek.yml` tiap push mengompilasi Kotlin dan menjalankan test_dbp/test_security/test_updater di Ubuntu (Python 3.10, tanpa pustaka desktop).
- ~~Arahkan lokasi simpan ke folder OneDrive kantor~~ diabaikan atas keputusan pengguna (26 Des 2026).

### Tugas pengguna (ingatkan bila relevan)
- `build_semua.bat` (APK + Setup.exe + .deb 4.1.0 sudah ada di `Rilis/`, plus `catatan-4.1.0.md`) → `rilis_github.bat` → update otomatis di Windows, Mint, Ubuntu; HP ambil APK dari laptop.
- Uji alur izin antarlaptop (Windows ↔ Mint); sejak 3.4.1 laptop lain perlu ditekan **Izinkan** sekali lagi dan kedua laptop harus 3.4.1.
- Uji pembaruan otomatis sungguhan (UAC/Inno Setup di Windows, `pkexec`+`apt` di Mint).

### Daftar cek uji di HP (3.2.0 → 3.3.0)
1. Buka aplikasi, laptop menyala → judul "LAPTOP-… · Wi-Fi", planet laptop di cincin dalam.
2. Matikan DropBridge di laptop → ±20 dtk jadi "tidak terjangkau · terakhir HH.mm".
3. Nyalakan lagi → pulih sendiri.
4. Nyalakan Berbagi, HP kedua masuk lewat browser → muncul planet "HP Android · Chrome".
5. Tutup halaman HP kedua → planet meredup, hilang setelah 2 menit.
6. Kirim dari HP kedua → "kirim 1 file" di baris tamu.
7. Laptop → HP aplikasi → tersimpan sendiri di Download/DropBridge + kartu "file dari laptop".
8. Laptop → HP browser → kartu Unduh di halaman HP.
9. Tab File: unduh APK → penanda berubah → ketuk → Pasang/Buka/lokasi.
10. Laptop → laptop lain → minta PIN + izin, file masuk.
11. Kirim › Ganti → Bagikan lewat QR → QR tampil di tab Kirim, bisa discan.
12. "Pilih file untuk dibagikan" → bisa diambil dari HP kedua.
13. Ganti → pilih laptop lagi → kartu folder kembali.
14. Laptop mati, tekan Foto langsung → muncul peringatan "Masukkan antrean".

---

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
