# DropBridge — Pekerjaan Tertunda (detail teknis)

> Per **28 Desember 2026**, versi terakhir **PC 4.3.10 · Android 4.3.10**.
> Kedua pekerjaan di bawah **sengaja ditunda** oleh pemilik. Tidak ada yang rusak tanpa keduanya.
> Kerjakan hanya bila pemicunya terjadi atau pemilik meminta. Baca juga `RINGKASAN_PROYEK.md` (aturan kerja, bagian 0)
> dan `design/protocol.md` (protokol `dbp/1`).

| # | Pekerjaan | Pemicu untuk mulai | Perkiraan | Versi |
|---|---|---|---|---|
| T1 | Enkripsi TLS antar-aplikasi | Aplikasi akan dipakai di Wi-Fi umum / Wi-Fi bersama dengan orang luar | PC 1–2 hari, Android 2–3 hari, uji 1 hari | 4.3 |
| T2 | Perapian dua file terbesar (`Web/app.js`, `BrowseActivity.kt`) | Masa tenang setelah uji gudang 4.3.10, atau sebelum fitur besar di tab File / web | 1–2 hari | ikut rilis berikutnya |

---

## 4.3.10 (selesai 28 Des 2026, papan 98–103)

Ilustrasi di kanvas: papan 98–103. Kerjakan sekaligus, PC 4.3.10 · Android 4.3.10 (`versionCode` 40310).

**A. Pilih komputer di tab File (papan 98–100)**
- HP: baris komputer di atas tab File ("💻 Nudis Acer · Ganti ▾"). Baris ini hanya muncul bila **≥ 2 komputer terjangkau** dan memberi hak *Lihat isi*. Dengan 1 komputer, tampilan tetap seperti sekarang.
- Ketuk Ganti: **lembar atas (top sheet)**, gaya sama dengan lembar Teks tapi turun dari atas, dengan pegangan di bawah. Isinya: judul "Buka file dari" + Tutup, daftar komputer **yang terjangkau saja** (yang tidak terjangkau tidak ditampilkan), ✓ pada yang dipilih, keterangan "Tujuan Kirim tidak berubah".
- Pilihan **terpisah** dari tujuan Kirim (Prefs sendiri, mis. `filesPc`). Bila komputer itu tidak terjangkau lagi, kembali ke komputer aktif.
- Judul tab: "File · Nama komputer".
- Web tab File: menu yang sama ("Komputer ini · Nama" / komputer lain) di samping kolom cari, memakai `/api/peers/folders|files|download`.

**B. Kompres foto (papan 101–103)**
- Urutan alat di Kirim: **Bagikan ke sekitar · Teks · Antrean · Kompres foto**.
- "Foto kecil" (nyala/mati, tetap 512 KB) jadi **Kompres foto** dengan batas per foto **Mati · 300 · 500 · 1 MB · 2 MB** (bawaan 500). Android: Prefs baru (mis. `photoMaxKb`, 0 = mati; pindahkan nilai lama `shrinkPhotos`). `ImageShrink.shrink(file, maxBytes)` sudah menerima batas.
- Label nilai menempel di **tengah bawah** ikon: "300", "500", "1 MB", "2 MB". Saat mati: ikon abu + label "Mati". Titik hijau lama di kanan atas dihapus.
- Ketuk ikon: lembar bawah (gaya lembar Teks) dengan pilihan di atas dan contoh hemat ("42 foto · 180 MB → ±20 MB"). Pilihan yang sama ada di Pengaturan › Pengiriman (HP dan web). Keduanya selalu sinkron.
- Web: baris Kompres foto di Pengaturan menggantikan `photo_max_kb` di config (simpan per browser atau tetap di config komputer; HP dan web masing-masing memilih sendiri).
- HEIC/HEIF ikut dikompres (hasil JPG; Android `ImageDecoder` API 28+). Dokumen dan video **tidak** dikompres. Kompres video butuh pustaka +1,5–2 MB APK, jadi jadi pilihan terpisah nanti bila diminta.

**C. Aturan letak tanda (berlaku di semua layar HP dan web; catat juga di `design/components.md`)**

| Tanda | Arti | Letak |
|---|---|---|
| Titik kecil hijau/abu/oranye | Keadaan (terjangkau, tidak, menunggu) | Kanan bawah ikon |
| Angka merah | Jumlah (mis. Antrean 5) | Kanan atas ikon |
| Label kecil | Nilai (mis. 500, Mati) | Tengah bawah ikon |
| ✓ dalam lingkaran | Dipilih | Kanan atas kotak (bukan ikon) |

Periksa semua layar yang memakai titik/angka (`Ui.tools`, `DevTiles`, HostActivity, web `.tile`/kotak perangkat) supaya mengikuti tabel ini.

---

## T1. Enkripsi TLS antar-aplikasi (4.4)

### Kondisi sekarang (4.3.9)

- Semua lalu lintas `dbp/1` (laptop↔laptop, HP↔laptop, HP↔HP) memakai **HTTP biasa** di port server (laptop `8000`,
  HP `8100–8110`). Browser tanpa aplikasi juga HTTP (laptop `8000`, mode host HP `8080–8090`).
- Tiap permintaan perangkat Tepercaya membawa `X-DBP-From: <id>` dan `Authorization: Bearer <rahasia pasangan>`.
  **Rahasia terkirim polos di setiap permintaan.** Penerima mencocokkan `sha256(rahasia)` (`peer/core.py: caller`,
  `Recv.kt: caller` → `Peer.secretOk`).
- **Sudah ada sejak 4.2.10: bukti identitas.** Sebelum rahasia dikirim, pemanggil meminta
  `GET /dbp/1/info?nonce=<32 hex>` dengan `X-DBP-From`; penerima yang mengenal pemanggil menjawab
  `proof = HMAC-SHA256(rahasia, "dbp1|<nonce>|<id penjawab>|<id pemanggil>")` (hex). Kode: laptop
  `peer/client.py: verify/_ensure/confirm_later`, `peer/core.py: proof/mark_proves`; HP `Peer.kt: verify/auth/confirmLater`.
  Ini **mencegah penyamaran** (perangkat lain mengaku sebagai perangkat Tepercaya lewat siaran UDP lalu mencegat kiriman),
  tetapi **tidak mencegah penyadapan**: orang yang bisa menyadap jaringan tetap melihat isi file dan rahasia Bearer.
- Lewat Tailscale sudah terenkripsi oleh Tailscale.

### Risiko yang tersisa

| Ancaman | Sekarang | Setelah T1 |
|---|---|---|
| Penyamaran lewat siaran UDP / alamat palsu | Tertangkal (4.2.10) | Tertangkal |
| Penyadapan pasif (isi foto, nama folder, teks) | **Terbaca** | Terenkripsi |
| Pencurian rahasia Bearer dari sadapan → menyamar sebagai HP ke laptop | **Mungkin** | Tidak |
| Penyerang di tengah saat sambung pertama (kode 4 angka) | Kode tidak mengikat kunci | Kode mengikat sidik jari |

### Rancangan yang dipilih: TLS sertifikat sendiri + kunci sidik jari (opsi A)

1. **Identitas kriptografis per perangkat.** Saat pertama jalan, tiap perangkat membuat pasangan kunci EC P-256 dan
   sertifikat X.509 yang ditandatangani sendiri (berlaku 20 tahun). `fp` = SHA-256 dari DER sertifikat (hex).
   - Laptop: paket Python `cryptography` (dependensi baru: tambahkan ke `PC-App/requirements.txt`, ke `pip install` di
     `.github/workflows/cek.yml`, dan cek ketersediaan `python3-cryptography` untuk paket `.deb` di
     `tools/build_deb.py`). Simpan di `settings.data_dir / "tls" / {cert.pem,key.pem}` (izin file hanya pemilik).
   - Android: `KeyPairGenerator` dengan `AndroidKeyStore` + `KeyGenParameterSpec` (API 23+) menghasilkan kunci dan
     sertifikat sendiri tanpa pustaka tambahan. **minSdk 21:** HP Android 5.x (API 21–22) tetap HTTP + bukti identitas
     (catat `tls:false` di `hello`).
2. **Port terpisah untuk TLS**, supaya browser tetap HTTP tanpa peringatan sertifikat:
   - Laptop: server kedua `uvicorn` di `8001` dengan `ssl_certfile/ssl_keyfile`, dijalankan di samping server `8000` dalam
     kelas `Server` di `PC-App/desktop.py` (dan `run.py`). Hanya `/dbp/1/*` yang dilayani di port TLS.
   - HP: `PeerServer` (`Recv.kt`) membuka `SSLServerSocket` (dari `SSLContext` dengan `KeyManagerFactory` memuat kunci
     AndroidKeyStore) di samping `ServerSocket` biasa. `HostServer` (tamu browser) tetap HTTP.
   - `hello` dan `/dbp/1/info` membawa `"tls":true,"tport":<port>,"fp":"<hex>"`.
3. **Mengunci sidik jari tanpa sambung ulang.** Gunakan bukti 4.2.10: versi 2 pesan HMAC memasukkan `fp`:
   `"dbp1|<nonce>|<id penjawab>|<id pemanggil>|<fp penjawab>"`. Pemanggil yang memverifikasi bukti v2 menyimpan `fp`
   ke data Tepercaya (`devices.json` field `fp` di laptop; `dbpLinks[...].fp` di HP). Jadi perangkat yang sudah
   tersambung beralih ke TLS sendiri, tanpa kode baru.
4. **Klien TLS dengan pin.**
   - Laptop `peer/client.py: call/open_stream`: bila peer punya `fp` → `http.client.HTTPSConnection` ke `tport` dengan
     `ssl.SSLContext(PROTOCOL_TLS_CLIENT)`, `check_hostname=False`, `verify_mode=CERT_NONE`, lalu bandingkan
     `sha256(sock.getpeercert(binary_form=True))` dengan `fp`; beda → `Unreachable("sidik jari berubah")`.
   - HP `Peer.kt: http/auth`, `Net.open`: `HttpsURLConnection` dengan `SSLSocketFactory` dari `TrustManager` khusus yang
     hanya menerima sertifikat dengan `fp` tersimpan, dan `HostnameVerifier` yang menerima (karena sudah dipin).
5. **Cegah turun versi.** Sekali perangkat terlihat dengan `tls:true` dan `fp` tersimpan, jangan pernah kembali ke HTTP
   untuk perangkat itu (sama seperti aturan `proves`/`dbpProven` di 4.2.10).
6. **Sambung baru mengikat kunci.** Rumus kode 4 angka ditambah sidik jari:
   `int(sha256(sort(idA,idB) + nonceA + nonceB + sort(fpA,fpB))[0:8], 16) % 10000`. Hanya dipakai bila kedua sisi
   `tls:true` (tanda di `pair/start`), supaya tetap bisa menyambung dengan perangkat lama.
7. **Peralihan.** 4.4 tetap bicara dengan 4.2.x/4.3 lewat HTTP + bukti identitas. Rahasia Bearer bisa dibiarkan (sudah
   terlindung TLS) — tidak perlu menyambung ulang siapa pun.

### Alternatif lebih ringan (opsi B, hanya bila butuh cepat)

Tanda tangan HMAC per permintaan menggantikan Bearer: header `X-DBP-Sig = HMAC(rahasia, method|path|query|ts|nonce)`,
tolak bila `ts` lewat ±2 menit atau `nonce` sudah dipakai. Rahasia tidak pernah terkirim lagi, tetapi **isi file tetap
terbaca**. Perkiraan 1 hari per sisi. Tidak menggantikan T1.

### Uji yang dibutuhkan

- `PC-App/tools/test_dbp.py`: dua server dengan TLS; kirim A→B lewat `8001`; sidik jari dipalsukan → ditolak;
  perangkat lama (tanpa `tls`) → tetap lewat HTTP; setelah sekali TLS → HTTP ditolak.
- Emulator: HP↔laptop uji (`adb reverse` untuk `8000` dan `8001`), HP API 21 tetap HTTP.
- Dua HP sungguhan dan dua laptop (Windows ↔ Mint) sebelum rilis.
- Ubah `design/protocol.md` bagian 6 dulu, baru kode (aturan proyek).

---

## T2. Perapian dua file terbesar

**Tujuan:** memindahkan kode ke beberapa file kecil **tanpa mengubah perilaku apa pun** (tampilan, data, protokol
sama persis), supaya lebih mudah dirawat tim. Tidak perlu ilustrasi; tidak wajib rilis sendiri.

### T2a. `Web/app.js` (± 2.800 baris) → 6 file

Sekarang: satu IIFE `(() => { 'use strict'; ... })();` dimuat sekali di `Web/index.html` (`<script src="app.js">`).
Semua bagian saling memakai variabel dalam closure yang sama. Penanda bagian (`// ---------- … ----------`) sudah rapi.

| File baru | Bagian dari `app.js` (penanda) | ± baris |
|---|---|---|
| `inti.js` | Util, API, Layar, Kotak nama folder, Rute, Ikon kecil, Menu titik tiga | 450 |
| `file.js` | Urutkan, Daftar folder, Isi folder, Aksi folder, Pratinjau, Pindahkan file | 550 |
| `kirim.js` | Unggah, Kecilkan foto, Teks, Folder baru, Panel Pilih folder | 550 |
| `laptop.js` | Khusus laptop/PC ini, Aplikasi Android (QR), Pembaruan dari GitHub | 300 |
| `perangkat.js` | Baris ikon Home, Tujuan kirim, Sambung (4.0), Kabar file masuk, Identitas, Halaman Perangkat, Laptop ala LocalSend, Tepercaya & Sekitar, Izin HP baru | 750 |
| `app.js` | Tampilan terang/gelap, Pengaturan, Login/sesi, mulai (bagian paling bawah) | 200 |

Langkah teknis:
1. Buat wadah bersama `window.DB = {}` di awal `inti.js`. Semua nama yang dipakai lintas file (mis. `$`, `$$`, `el`,
   `api`, `toast`, `go`/rute, `render*`, status seperti `isOnPc`, `route`, cache daftar folder) didaftarkan ke `DB`.
   Cari dulu dengan `grep` nama apa saja yang dipakai di luar bagiannya; jangan menebak.
2. Tiap file tetap IIFE dengan `'use strict'` dan mengambil yang dibutuhkan: `const { $, el, api } = DB;`.
   Variabel status yang **diubah** lintas file harus diakses lewat `DB.x` (bukan disalin ke `const`).
3. `index.html`: ganti satu `<script>` dengan enam, urut `inti → file → kirim → laptop → perangkat → app`, semuanya
   tanpa `defer/async` (urutan dijamin) di posisi yang sama (akhir `<body>`).
4. Pemaketan tidak perlu diubah: PyInstaller (`PC-App/DropBridge.spec`, `datas` = seluruh folder `Web`) dan `.deb`
   (`tools/build_deb.py`, `add_tree(ROOT / "Web", ...)`) membawa seluruh folder. Aplikasi Android **tidak** memakai
   `Web/` (mode host HP memakai `assets/host.html` sendiri).
5. Server mengirim `Cache-Control: no-cache` untuk berkas non-API (`PC-App/app/main.py: guard`), jadi browser HP langsung
   memuat file baru setelah pembaruan.
6. Pecah satu file per langkah, cek, baru lanjut.

Cek tiap langkah: `node --check` semua file; jalankan server uji (`PC-App/run.py` dengan `LOCALAPPDATA` terpisah,
PIN uji `111222`); buka tiap tab (Perangkat, Kirim, Terima, File, Pengaturan, Selamat datang) di browser laptop dan
mode HP (lebar 375 px); konsol tanpa galat; unggah, buat folder, pratinjau, pindah, sambung kode, pembaruan.

### T2b. `Android-App/.../BrowseActivity.kt` (± 1.000 baris, tab File) → 4 file

Penanda bagian sekarang: Format, Bagian yang dipakai bersama, Daftar folder, Isi folder, Tanda "sudah di HP",
Thumbnail, Lihat foto, Unduh dan bagikan.

| File baru | Isi |
|---|---|
| `BrowseActivity.kt` | siklus hidup layar, status (folder aktif, urutan, mode daftar/ikon), perpindahan tampilan (± 250 baris) |
| `BrowseFolders.kt` | daftar folder, cari, urutkan, buat folder |
| `BrowseFiles.kt` | isi folder, tanda "sudah di HP", gambar kecil (thumbnail) |
| `PhotoViewer.kt` | lihat foto, geser, unduh, bagikan |

Langkah teknis: kelas baru dalam paket yang sama, menerima activity: `class BrowseFiles(private val a: BrowseActivity)`.
Status tetap milik activity; anggota `private` yang dipakai kelas lain jadi `internal`. Tidak ada AndroidX (aturan
proyek), tidak ada perubahan `AndroidManifest.xml`.

Cek tiap langkah: `compileReleaseKotlin`; emulator (`uji42`, debug APK) dengan laptop uji: buka folder, cari, urutkan,
ganti daftar/ikon, lihat foto, unduh, bagikan, buat folder, tanda "sudah di HP", kembali ke tab lain.

---

## Bagikan ke sekitar (papan 61–66): selesai

- Semua tahap selesai: tahap 1 (laptop) 4.3.0, tahap 2 (HP) 4.3.1, tahap 3 (Terima 10 menit) + gambar kecil foto 4.3.2.
- Sisa kecil: belum ada uji otomatis di sisi HP. Halaman web laptop belum memakai gambar kecil di layar isi pembagian (daftar biasa).

## Lain-lain yang bisa dipertimbangkan (belum diusulkan resmi)

- **Tes otomatis di sisi HP.** Sekarang hanya laptop yang punya tes (`tools/test_*.py`). Langkah murah: tes JVM biasa
  untuk logika murni (`Peer.code`, `Peer.proof`, penamaan file) tanpa emulator.
- **Uji gudang 4.2.5–4.3.9** di perangkat sungguhan (lihat `RINGKASAN_PROYEK.md` bagian 9) — prioritas pertama sebelum
  pekerjaan apa pun di atas.
