# DropBridge — Panduan Serah Terima untuk Tim

> Versi yang dibahas: **PC 4.3.10 · Android 4.3.10** (28 Desember 2026).
> Repo: `github.com/vikz33/dropbridge` (branch `main`) · lokasi kerja pemilik: `C:\Dev\DropBridge`.
> Status uji: 4.2.x lolos tes otomatis laptop dan uji emulator; **4.2.5–4.3.10 belum diuji di perangkat sungguhan**.
> Dokumen lain: `RINGKASAN_PROYEK.md` (detail teknis + riwayat), `PEKERJAAN_TERTUNDA.md` (TLS + perapian),
> `design/protocol.md` (protokol antarperangkat), `README.md` (panduan pengguna + catatan per versi).

## 1. Apa itu DropBridge

Aplikasi kirim file dan teks antara HP dan laptop lewat Wi-Fi yang sama, **tanpa internet, tanpa akun, tanpa cloud**.
Mirip AirDrop/LocalSend, tetapi dibuat untuk pekerjaan pemeriksaan barang di gudang:

- Foto dari HP langsung masuk ke **folder per dokumen** di laptop (contoh: `TCKU 6177329/30-23`, `27 012345`).
- Laptop sering jauh dari gudang → kiriman **ditahan di antrean HP** dan terkirim sendiri saat tersambung.
- **Kompres foto** (batas Mati · 300 · 500 · 1 MB · 2 MB; aturan kerja gudang 500) dari alat di Kirim atau Pengaturan; **nama file otomatis** (`Foto 01`, …).
- HP teman **tanpa aplikasi** tetap bisa mengirim/menerima lewat browser (scan QR + PIN).
- Dari luar jaringan: **Tailscale** (laptop pribadi, HP sendiri).

Tahap: pilot dipakai sendiri oleh pemilik dan beberapa HP gudang. Rilis publik nanti bila stabil.

## 2. Bagian-bagiannya

| Bagian | Isi | Teknologi |
|---|---|---|
| `PC-App/` | Server laptop + jendela desktop + ikon tray + installer | Python 3.10+, FastAPI, uvicorn, pywebview (WebView2 / WebKitGTK) |
| `Web/` | Tampilan web: dipakai jendela laptop **dan** browser HP tanpa aplikasi | HTML + JS polos (tanpa framework, tanpa build) |
| `Android-App/` | Aplikasi Android: kirim, terima, jelajah, antrean, titip | Kotlin, minSdk 21, **tanpa AndroidX**, UI dibuat di kode |
| `design/` | `tokens.json` (warna/huruf/jarak, sumber tunggal), `protocol.md` (protokol `dbp/1`), `components.md` | `python design/build_tokens.py` → `Web/tokens.css` + `Tokens.kt` |
| `.github/workflows/cek.yml` | Tiap push: kompilasi Kotlin + tes laptop di Ubuntu | GitHub Actions |

Laptop: **Windows** (utama), **Linux Mint 21+ / Ubuntu 22.04+** (paket `.deb` yang sama). Kode PC-App + Web sama.

## 3. Cara kerjanya (4.x)

**Semua perangkat beraplikasi setara** (laptop dan HP). Aturan lengkap: `design/protocol.md`.

1. **Menemukan**: siaran UDP port `47800` (pesan JSON `hello`/`who`). Server laptop di port `8000`, HP `8100–8110`.
2. **Dua tingkat kepercayaan**, dicatat oleh penerima:
   - **Belum dikenal**: tiap kiriman ditanya Terima/Tolak; maks. 2 GB; masuk folder `Masuk` (laptop) atau
     Galeri/Download › DropBridge (HP).
   - **Tepercaya**: disambung sekali dengan **kode 4 angka yang sama di dua layar**; penerima memilih hak:
     kirim tanpa ditanya, pilih folder, lihat isi, unduh, buat folder, kelola.
3. **Kirim**: tawaran (`POST /dbp/1/offer`) → unggah per file (`PUT /dbp/1/upload`, bisa dilanjutkan dari byte terakhir).
   File ditulis ke folder sementara lalu dipindah saat lengkap; isi yang sama tidak disimpan dua kali (SHA-256).
4. **Tidak terjangkau**: HP→laptop masuk **antrean** HP; laptop→perangkat masuk **antrean laptop** (7 hari);
   HP→HP masuk **titipan** (sejak 4.2.8, terkirim saat HP tujuan muncul).
5. **Keamanan**: rahasia pasangan per perangkat (laptop menyimpan hash-nya untuk memeriksa). Sejak 4.2.10, sebelum
   rahasia dikirim, tujuan harus **membuktikan identitasnya** (HMAC), jadi perangkat lain di Wi-Fi tidak bisa menyamar.
   Isi kiriman **belum dienkripsi** (TLS ditunda, lihat `PEKERJAAN_TERTUNDA.md`).
6. **Browser tanpa aplikasi** tidak memakai `dbp/1`: login PIN 6 angka (`/api/login`, salah 5× = kunci 60 dtk),
   lalu `/api/files/*`. Laptop → browser HP lewat kotak kiriman (`/api/outbox/*`).

## 4. Tampilan (sama di HP dan laptop)

Menu: **Perangkat · Kirim · Terima · File**, ikon ↻ muat ulang dan ⚙ Pengaturan di kanan atas.

| Tab | Isi |
|---|---|
| Perangkat | Perangkat terjangkau (Tepercaya / Ditanya dulu), ketuk = kirim; Kelola perangkat; Tambah perangkat (sambung kode, alamat manual, Tailscale) |
| Kirim | Tujuan + folder, Foto langsung, Pilih file, Bagikan ke sekitar, Teks, Antrean, Kompres foto |
| Terima | Nama perangkat ✎, siap menerima, Tolak/Tanya dulu, Baru masuk, QR + PIN untuk HP tanpa aplikasi |
| File | Folder di laptop: cari, urutkan, buat, lihat foto, unduh, pindah, ganti nama, hapus (sesuai hak) |

## 5. Menjalankan, menguji, membangun

| Tugas | Cara |
|---|---|
| Jalankan versi kode (Windows) | `PC-App\start.bat` (Linux: `start.sh`) — hentikan dulu DropBridge terpasang (tray › Berhenti) |
| Tes laptop | dari `PC-App`: `python tools/test_dbp.py` (57 butir, dua server sungguhan), `tools/test_share.py` (32), `tools/test_security.py` (26), `tools/test_updater.py` |
| Cek kompilasi HP | `Android-App`: `gradlew compileReleaseKotlin` (JDK 17, Android SDK) |
| Uji HP | emulator Android + `adb reverse tcp:8000 tcp:8000`, atau HP sungguhan di Wi-Fi yang sama |
| Build semua | `build_semua.bat` → `Rilis/`: `DropBridge-<v>.apk`, `DropBridge-Setup-<v>.exe`, `dropbridge_<v>_amd64.deb` (+ `.sha256`) |
| Rilis | `git push` → `rilis_github.bat` (menolak bila ada commit belum di-push). Laptop memperbarui diri dari GitHub Releases; HP mengambil APK dari laptop yang tersambung |
| Naikkan versi | `PC-App/app/version.py` dan `Android-App/app/build.gradle.kts` (`versionName` + `versionCode`, mis. 4.3.9 = `40309`) |

**Kunci tanda tangan APK**: `Android-App/kunci/dropbridge.keystore` (tidak ikut Git). Wajib dicadangkan dan diserahkan
dengan aman ke penerus. Hilang = semua HP harus hapus aplikasi dulu sebelum bisa memasang versi baru.
Cek sertifikat APK: `keytool -printcert -jarfile` → SHA-256 diawali `00:B4:1A:52:8E:AB:11:19:C8:76`.

Data pengguna **tidak** di folder repo: Windows `%LOCALAPPDATA%\DropBridge` (config.json + `data/`),
Linux `~/.local/share/DropBridge`; file kiriman bawaan di `Documents\DropBridge` (bisa diganti dari laptop).

## 6. Aturan kerja pemilik (wajib diikuti)

1. **Diskusi dulu**, kerjakan setelah perintah eksplisit ("gas", "kerjakan", "lanjut").
2. **Perubahan tampilan disetujui lewat ilustrasi** dulu, baru kode.
3. Web dan Android **dibuat semirip mungkin**; fitur baru untuk keduanya.
4. Sebut versi per sisi, mis. "PC 4.3.9 · Android 4.3.9"; **major.minor PC dan Android selalu sama**.
5. **Lokasi simpan hanya bisa diganti dari laptop.**
6. **Jangan menyentuh struktur folder Documents 01–99 milik pemilik.**
7. Linux (Mint + Ubuntu) tidak boleh tertinggal.
8. Bahasa tampilan dan catatan: **Bahasa Indonesia** sehari-hari.
9. Penghapusan file selalu ke Recycle Bin/Trash, dengan konfirmasi.
10. Protokol: ubah `design/protocol.md` dulu, baru kode.
11. **Dua bahasa (sejak 4.2.14): setiap teks baru yang dilihat pengguna wajib ada dalam Indonesia dan English.**
    - Web: tulis teks Indonesia di kode dengan `t('...')` atau `` T`... ${x} ...` ``, lalu tambahkan terjemahannya ke kamus `EN` di `Web/i18n.js` (isian `${x}` ditulis `{}` di kunci). Teks di `index.html` cukup ditambah ke kamus.
    - Pesan `detail` dari server: tambahkan kalimat Indonesianya ke kamus `EN` di `Web/i18n.js`.
    - Menu tray, notifikasi, kotak pesan laptop: `tr("...", nama=nilai)` dan kamus `EN` di `PC-App/app/i18n.py`.
    - Installer: `[CustomMessages]` `en.` + `id.` di `PC-App/installer/DropBridge.iss`.
    - Android: tulis `L.t("...")` atau `L.f("... {} ...", x)` (`Android-App/.../L.kt`), lalu tambahkan baris `teks Indonesia<TAB>English` ke `Android-App/app/src/main/assets/i18n_en.tsv`. Teks status yang dibandingkan di kode (`Status.line`) tetap Indonesia di kode dan diterjemahkan saat ditampilkan (`L.t(Status.line)`), jadi polanya juga wajib ada di kamus.
    - Halaman tamu HP (`assets/host.html`): kamus `EN_T` di dalam berkas itu. Halaman unduh APK: `AppShare.page()`.

## 7. Peta kode (tempat yang paling sering disentuh)

| Kebutuhan | Laptop (`PC-App/app`) | HP (`.../com/dropbridge/app`) | Web |
|---|---|---|---|
| Protokol antarperangkat | `routes/dbp.py`, `peer/core.py`, `peer/client.py`, `peer/sendq.py` | `Peer.kt` (klien), `Recv.kt` (`PeerServer`, penerima) | — |
| Penyimpanan, nama file, duplikat | `services/storage.py` | — | — |
| Login PIN browser, sesi | `auth.py` | — | `app.js` (Login/sesi) |
| Penemuan UDP | `discovery.py` | `Net.kt`, `RecvService.kt` | — |
| Antrean / titip | `peer/sendq.py` | `Queue.kt`, `Uploader.kt`, `AutoSend.kt`, `Titip.kt` | — |
| Pembaruan | `updater.py`, `routes/update.py` | `AppUpdate.kt` | `app.js` (Pembaruan) |
| Tampilan | — | `Ui.kt`, `*Activity.kt` | `index.html`, `app.js`, `style.css` |

Jangan mengubah pencegah duplikat tanpa memahami lanjut-unggah: keduanya bergantung pada `uid` dan isi file.

## 8. Yang tertunda dan langkah berikutnya

1. **Uji di gudang** untuk 4.2.5–4.3.10 di HP dan laptop sungguhan (daftar di `RINGKASAN_PROYEK.md` bagian 9).
   Prioritas pertama; perbaiki yang dilaporkan sebelum pekerjaan lain.
2. **TLS antar-aplikasi (4.4)**: ditunda selama dipakai di Wi-Fi kantor + hotspot sendiri. Rancangan lengkap di
   `PEKERJAAN_TERTUNDA.md` bagian T1.
3. **Perapian `Web/app.js` dan `BrowseActivity.kt`**: ditunda ke masa tenang. Rencana di `PEKERJAAN_TERTUNDA.md` T2.
4. Diabaikan atas keputusan pemilik: lokasi simpan ke OneDrive kantor (cukup diatur sendiri di pengaturan laptop).

## 9. Penilaian singkat (audit 26 Des 2026)

Sehat untuk alat kerja internal: andal (lanjut-unggah, antrean, titip, tanpa duplikat), aman untuk jaringan sendiri
(kode sambung, hak per perangkat, kunci PIN, bukti identitas, batas ukuran/sambungan, anti-bingkai, tanpa celah XSS),
lintas Windows/Linux/Android. Kelemahan: isi belum terenkripsi, dua file besar, tes otomatis baru di sisi laptop,
pengetahuan dan kunci rilis masih di satu orang.
