# Protokol DropBridge 4 (`dbp/1`)

> Rancangan, disetujui arahnya 25 Des 2026 (ilustrasi: kanvas "DropBridge 4.0 · Semua perangkat setara",
> https://claude.ai/artifact/PF7hHJ2uCf8Y9h5EHdyniZ). **Sudah berjalan** di PC + Android 4.0–4.3.1 (bagian 8).
> Laptop: `PC-App/app/routes/dbp.py`, `peer/core.py`, `peer/client.py` · HP: `Peer.kt` (klien), `Recv.kt` (`PeerServer`).
> Dokumen ini SUMBER TUNGGAL cara perangkat DropBridge saling bicara, seperti `tokens.json` untuk tampilan.
> PC-App (Python) dan Android (Kotlin) harus mengikuti dokumen ini; ubah dokumen dulu, baru kode.

## 1. Prinsip

- **Semua perangkat setara.** Laptop dan HP yang memakai aplikasi sama-sama bisa menemukan, mengirim, menerima,
  dan (bila diizinkan) dijelajahi. Tidak ada mode host/tamu.
- **Dua tingkat kepercayaan**, dicatat oleh *penerima* untuk tiap perangkat lain:
  - **Belum dikenal:** tiap kiriman perlu **Terima/Tolak** di penerima; file masuk folder `Masuk` (laptop) atau
    `Download/DropBridge` (HP); tidak bisa menjelajah.
  - **Tepercaya:** disambung sekali (kode 4 angka yang sama di dua layar). Hak diatur per perangkat (bagian 4).
- **Browser tanpa aplikasi** tidak memakai protokol ini: tetap lewat web + QR + PIN seperti 3.x.
- **Versi protokol terpisah dari versi aplikasi.** Aplikasi 4.2 dan 4.0 tetap bisa bicara selama `dbp` sama.
  Aturan lama "versi PC dan Android harus sama persis" tidak berlaku lagi untuk saling bicara (penomoran rilis
  boleh tetap seragam).

## 2. Identitas perangkat

Dibuat sekali saat pertama jalan, disimpan di data aplikasi:

| Kolom | Isi |
|---|---|
| `id` | 22 karakter acak url-safe (tetap seumur pemasangan) |
| `name` | nama tampilan, bisa diganti pengguna ("HP Gudang", "Laptop Kantor") |
| `kind` | `laptop` \| `phone` \| `tablet` |
| `os` | `windows` \| `linux` \| `android` |
| `app` | versi aplikasi, mis. `4.0.0` |
| `dbp` | versi protokol, sekarang `1` |
| `fp` | (mulai 4.4) sidik jari SHA-256 sertifikat TLS perangkat, hex |

## 3. Penemuan

- **UDP port 47800** (sama dengan 3.x), multicast `239.255.47.80` + broadcast cadangan.
- Pesan, JSON satu baris UTF-8:
  - Pengumuman (saat mulai, saat jaringan berubah, lalu tiap 30 dtk selama aplikasi terbuka / mode "Selalu menyala"):
    `{"dbp":1,"t":"hello","id":"…","name":"…","kind":"laptop","os":"windows","app":"4.0.0","port":8000,"tls":false}`
  - Tanya: `{"dbp":1,"t":"who"}` → semua yang mendengar menjawab dengan `hello` (unicast ke penanya).
- Laptop 3.x masih menjawab `DROPBRIDGE?` lama; 4.x tetap menjawabnya sampai 4.2 supaya HP 3.x masih menemukan.
- Sumber lain: alamat manual, QR (berisi `http://<ip>:<port>/#id=<id>`), alamat Tailscale yang diingat per perangkat Tepercaya.
- Perangkat dianggap **hilang** dari "Sekitar" bila 90 dtk tanpa `hello`. Tepercaya tetap tampil (status "tidak terjangkau · terakhir HH.mm").
- Android: perlu `WifiManager.MulticastLock` selama mendengarkan.

## 4. Kepercayaan dan hak

Disimpan penerima di `peers.json` (laptop) / Prefs (Android), per `id` perangkat lain:

```json
{"id":"…","name":"HP Gudang","kind":"phone","secret_hash":"…","paired":"2026-12-25T09:00:00Z",
 "grants":{"auto_accept":true,"choose_folder":true,"view":true,"download":true,"mkdir":true,"manage":false},
 "addrs":["192.168.1.23:8080","100.64.0.5:8080"],"last_seen":"…"}
```

| Hak (`grants`) | Arti | Bawaan saat sambung |
|---|---|---|
| `auto_accept` | kiriman masuk tanpa Terima/Tolak (wajib untuk antrean otomatis) | ya |
| `choose_folder` | pengirim boleh menentukan folder tujuan | ya (laptop) |
| `view` | lihat daftar folder/file + thumbnail | ya |
| `download` | unduh file / ZIP folder | ya |
| `mkdir` | buat folder | ya (laptop) |
| `manage` | ganti nama, pindah, hapus (ke Tempat Sampah) | tidak |

HP hanya membuka `Download/DropBridge` (dan Galeri › DropBridge) untuk `view`/`download`; tidak ada `choose_folder`/`mkdir` di HP.

## 5. Jalur HTTP

Semua di bawah `/dbp/1/`. Permintaan dari perangkat Tepercaya membawa:
`X-DBP-From: <id pengirim>` dan `Authorization: Bearer <rahasia pasangan>`.
Penerima mencocokkan `sha256(rahasia)` dengan `secret_hash`. Tanpa header = Belum dikenal.

### 5.1 Info (tanpa izin) + bukti identitas (4.2.10)
`GET /dbp/1/info` → `{dbp, id, name, kind, os, app, port, tls, accept_unknown: true|false}` (laptop juga `pc_id`).

**Bukti identitas.** Sebelum mengirim `Authorization: Bearer <rahasia>` ke sebuah alamat, pemanggil meminta
`GET /dbp/1/info?nonce=<16–32 byte hex>` dengan header `X-DBP-From: <id pemanggil>`. Bila penjawab mengenal pemanggil
(Tepercaya), jawabannya ditambah
`proof = hex(HMAC-SHA256(key = rahasia pasangan, msg = "dbp1|" + nonce + "|" + id penjawab + "|" + id pemanggil))`.
Pemanggil:
- `id` jawaban ≠ id yang diharapkan, atau `proof` salah → **tolak**, rahasia tidak dikirim (kiriman dicoba lagi nanti).
- `proof` benar → catat "pernah membuktikan" (laptop `devices.json` `proves: true`; HP Prefs `dbpProven`).
- `proof` tidak ada → diterima **hanya** bila perangkat itu belum pernah membuktikan (versi ≤ 4.2.9).
Hasil benar disimpan ±5 menit per (alamat, id). Siaran UDP `hello` dari perangkat Tepercaya **tidak** langsung mengubah
alamat/nama yang tersimpan; perubahan dicek dulu dengan bukti ini (paling sering 1×/menit/perangkat).
Dipakai juga sebagai **denyut** (pengganti `Beat` sekarang): tiap 10 dtk saat layar terlihat; gagal 2× = tidak terjangkau.

### 5.2 Sambung (pairing)
1. A → B: `POST /dbp/1/pair/start` `{from:{id,name,kind}, nonce:"<16 byte hex>"}` → `{pair:"p…", nonce:"…"}`.
2. Kedua sisi menghitung **kode** = `int(sha256(sort(idA,idB) + nonceA + nonceB)[0:8], 16) % 10000`, tampil 4 angka.
   B memunculkan dialog "HP Gudang ingin tersambung · kode 4817 · hak: …" dengan tombol **Sambung / Tolak**.
3. Pengguna A menekan **Kode cocok** → A memanggil `POST /dbp/1/pair/confirm` `{pair, from:{id}}` dan menunggu (maks 2 menit, long-poll 25 dtk).
4. Bila B menekan Sambung: jawaban `{ok:true, secret:"<32 byte url-safe>", grants:{…hak A di B…}}`.
   Satu rahasia dipakai **dua arah** untuk pasangan ini. A lalu menampilkan pilihan hak B di A (layar Sambung) dan menyimpannya.
5. Batasan: maks 5 percobaan gagal per alamat per 10 menit (sama dengan PIN sekarang); `pair` kedaluwarsa 2 menit.

**Putus:** `DELETE /dbp/1/pair` (dengan izin) → kedua sisi menghapus catatan. Satu sisi boleh menghapus sendiri tanpa jaringan;
permintaan berikutnya dari sisi lain dijawab `401 {"error":"not_paired"}` dan sisi itu menandai "tidak tersambung lagi".

### 5.3 Kirim
1. **Tawaran** `POST /dbp/1/offer`
   ```json
   {"from":{"id":"…","name":"…","kind":"phone"},
    "folder":"TCKU 6177329/30-23",          // diabaikan bila tak punya choose_folder
    "name_mode":"asli|otomatis|sendiri", "seq":"27 012345",   // aturan Nama file 3.3.1
    "files":[{"fid":"f1","name":"IMG_0412.jpg","size":3145728,"mtime":1798181000,"mime":"image/jpeg"}],
    "text":null}
   ```
   Jawaban:
   - Tepercaya + `auto_accept`: `200 {"offer":"o…","status":"accepted","folder":"<yang dipakai>","skip":["f3"]}`
     (`skip` = sudah ada, cegah duplikat seperti `upload-raw` sekarang: nama + ukuran + mtime).
   - Belum dikenal: `202 {"offer":"o…","status":"pending"}` dan penerima menampilkan **Terima/Tolak**.
     Pengirim long-poll `GET /dbp/1/offer/{o}` sampai `accepted` / `rejected` / `expired` (2 menit).
   - `accept_unknown:false` atau terlalu banyak tawaran (maks 3 tertunda per pengirim): `403` / `429`.
   - Belum dikenal dan jumlah ukuran > 2 GB: `413 {"error":"too_large"}`.
   - Teks saja (`files:[]`, `text:"…"`): masuk Teks penerima; Belum dikenal tetap ditanya.
2. **Posisi** (hanya file ≥ 5 MB, untuk lanjut): `GET /dbp/1/upload?offer=o&fid=f1` → `{"received": 1048576}`.
3. **Isi** `PUT /dbp/1/upload?offer=o&fid=f1&offset=0` badan = byte mentah. Potongan boleh berkali-kali.
   Selesai (byte = `size`) → `{"saved":"TCKU 6177329 03.jpg","duplicate":false}`.
4. **Batal** `DELETE /dbp/1/offer/{o}` (pengirim) — penerima menghapus sisa sementara.

Antrean tetap milik **pengirim**: bila penerima tidak terjangkau, entri antrean menunggu (kedaluwarsa 7 hari)
dan mengirim tawaran baru saat perangkat muncul lagi. Hanya untuk penerima Tepercaya dengan `auto_accept`.
Laptop kini juga punya antrean kirim (pengganti outbox model tarik).

### 5.4 Jelajah (butuh hak)
| Jalur | Hak |
|---|---|
| `GET /dbp/1/folders` (pohon, maks 3 tingkat, "Tanpa folder" = `""`) | `view` |
| `GET /dbp/1/files?folder=` | `view` |
| `GET /dbp/1/thumb?folder=&name=` | `view` |
| `GET /dbp/1/download?folder=&name=` (dukung `Range`) · `GET /dbp/1/zip?folder=` | `download` |
| `POST /dbp/1/folders {path}` | `mkdir` |
| `POST /dbp/1/move`, `POST /dbp/1/rename`, `DELETE /dbp/1/files?folder=&name=` | `manage` |
| `GET /dbp/1/clips` (riwayat Teks) · `DELETE /dbp/1/clips/{id}` · `POST /dbp/1/clips/{id}/restore` (4.2.9) | `view` |

Aturan keamanan jalur (tolak `..`, nama tersembunyi, symlink keluar) sama dengan `services/storage.py`.

### 5.6 Bagikan ke sekitar (4.3)
Perangkat yang membagikan menaruh ringkasan di siaran `hello` (dan `/dbp/1/info`), tanpa isi dan tanpa kode:
`"share": {"sid", "n": jumlah file, "tx": jumlah teks, "total": byte, "left": detik sisa | null (sampai dihentikan), "mode": "trusted"|"all"|"code"}`.

| Jalur | Siapa boleh |
|---|---|
| `GET /dbp/1/share?code=` → `{sid, id, name, kind, mode, left, files, texts, items:[{id, kind:"file"\|"text", name, size, text?}]}` | `trusted`: hanya Tepercaya (Bearer); `all`: siapa pun di LAN; `code`: kode 4 angka, Tepercaya tanpa kode |
| `GET /dbp/1/share/{item}?code=` (isi file) | sama |
| Browser: `GET /bagi` (halaman), `GET /api/bagi?code=`, `GET /api/bagi/{item}?code=` | sama; "Tepercaya" = browser yang sudah diizinkan masuk (PIN) |

Galat: `not_sharing` (404), `not_allowed` (403), `need_code` (401), `bad_code` (403), `too_many` (429: 5× salah per alamat = blok 60 dtk;
40× salah dari semua alamat = kode diganti), `gone` (410, file sudah tidak ada). Waktu habis = berhenti sendiri dan diumumkan.
Penerima laptop: `/api/share/nearby`, `/api/share/peer/{id}`, `/api/share/peer/{id}/fetch` → folder `Dibagikan/<nama perangkat>`.
HP (4.3.1) melayani jalur yang sama di port `PeerServer` (8100–8110): `/dbp/1/share`, `/dbp/1/share/{item}`, `/bagi`, `/api/bagi`,
`/api/bagi/{item}`. Di HP browser tidak pernah dianggap Tepercaya (galat menambah `"home": false`). Penerima HP menyimpan foto ke
Galeri, file lain ke Download › DropBridge. Kode: `Share.kt` (pembagi + `ShareGet` penerima), `ShareScreens.kt`, `Recv.kt`.
4.3.2: `GET /dbp/1/share/{item}?thumb=1` (dan `/api/bagi/{item}?thumb=1`) = gambar kecil JPEG foto, tidak dihitung "diambil"
(404 bila bukan foto). HP yang memilih **Terima 10 menit** menambah `"recv_left": detik` di `hello`/`info`; pengirim menyimpannya
sebagai jam sendiri (aman dari beda jam) dan menampilkan "menerima sampai HH.MM". Nilai di luar 1–86400 diabaikan.

### 5.5 Galat
Selalu JSON `{"error":"<kode>","message":"<kalimat Bahasa Indonesia>"}`.
Kode: `not_paired`, `forbidden` (hak kurang), `rejected`, `expired`, `too_many`, `bad_path`, `too_large`, `version` (dbp beda),
`disk_full` (507, disk penerima hampir penuh, 4.2.10).

## 6. Enkripsi (tahap 4.4, DITUNDA)

> Ditunda atas keputusan pemilik (26 Des 2026): dipakai di Wi-Fi kantor + hotspot sendiri. Rancangan rinci, pemicu,
> dan uji: `PEKERJAAN_TERTUNDA.md` bagian T1.

- 4.0–4.3.1: HTTP di LAN; rahasia Bearer terkirim di **setiap** permintaan (terbaca oleh penyadap di Wi-Fi bersama).
  Sejak 4.2.10 penyamaran dicegah oleh bukti identitas (5.1), tetapi isi kiriman belum terenkripsi.
  Lewat Tailscale sudah terenkripsi.
- 4.3: tiap perangkat punya sertifikat TLS sendiri; `fp` ikut di `hello` dan dikunci saat sambung (tolak bila berubah).
  Kebutuhan: Python paket `cryptography` untuk membuat sertifikat; Android `AndroidKeyStore` (membuat sertifikat sendiri) +
  `X509KeyManager` khusus untuk server. Browser tanpa aplikasi tetap HTTP (hindari peringatan sertifikat).

## 7. Peralihan dari 3.x

| Lama | Jadi |
|---|---|
| HP di `trusted.json` dengan hak `full` | Tepercaya, semua hak kecuali `manage` |
| HP dengan hak `send` | Tepercaya: `auto_accept`, `choose_folder`, `mkdir` (sama dengan yang boleh dilakukan sekarang) |
| HP dengan hak `view` / `get` | seperti `send` + `view` (`get` juga `download`) |
| Mode tamu, kode tamu, `/api/guest/*`, `/api/mode`, `guard` | dihapus di 4.0 |
| Relay laptop→laptop `/api/remote/*`, `data/peers.json` lama | dihapus di 4.0 (laptop lain disambung ulang lewat 5.2) |
| Outbox `/api/outbox/*` (laptop→HP model tarik) | untuk aplikasi diganti antrean kirim laptop (4.2); **tetap** untuk browser HP tanpa aplikasi |
| `/api/files/*`, `/api/folders/*`, login PIN | tetap untuk **browser** (dan aplikasi lama sampai diperbarui); aplikasi 4.2.9+ tidak lagi memakainya |
| `HostServer` (tamu browser di HP) | tetap, digabung ke `PeerServer` yang juga melayani `/dbp/1/` |

### 7.1 Naik kelas (4.1)

`POST /dbp/1/pair/upgrade` dengan `Authorization: Bearer <token sesi PIN lama>` dan isi `{"from": {id, name, kind, os, port}}`.
Bila sesi masih berlaku dan sudah diizinkan, laptop langsung menyimpan HP itu sebagai Tepercaya (hak dari tabel di atas)
dan menjawab `{"status":"accepted","secret","grants","me"}`. Tanpa kode, karena PIN dan izin sudah pernah diberikan.
Sesi ditolak/kedaluwarsa → 401 `not_paired` (HP lalu memakai Sambung biasa).

## 8. Tahapan

| Rilis | Isi |
|---|---|
| 4.0 | PC: identitas, penemuan, sambung, tawaran/terima, jelajah, antrean kirim laptop. **Laptop↔laptop jalan.** Tab Perangkat (daftar berkelompok) di web. Uji otomatis 2 server. |
| 4.1 | Android sebagai pengirim + penjelajah lewat `dbp/1`; HP 3.x yang sudah dikenal otomatis Tepercaya. |
| 4.2 | Android menerima (`PeerServer`): HP↔HP, laptop→HP. Jalur lama untuk aplikasi dihapus. |
| 4.2.5–4.2.15 | Perangkat jadi halaman pertama, titip HP→HP (4.2.8), jalur PIN aplikasi dibuang (4.2.9), bukti identitas + `disk_full` (4.2.10). Daftar kirim: favorit + di sekitar (4.2.13). Endpoint `POST /api/settings/lang` (hanya dari laptop) (4.2.14). |
| 4.3 | Bagikan ke sekitar (bagian 5.6): 4.3.0 laptop + halaman `/bagi`; 4.3.1 HP (pembagi + penerima); 4.3.2 Terima 10 menit (`recv_left`) + gambar kecil foto; 4.3.3–4.3.4 hanya tampilan (kotak perangkat, Kotak masuk, ✓/Bersihkan), protokol antar-perangkat sama. |
| 4.4 | TLS + kunci sidik jari. **Ditunda** (bagian 6). |
| nanti | Opsional: bisa bicara dengan LocalSend (protokolnya terbuka). |

## 9. Keputusan (25 Des 2026)
- **Nama bawaan perangkat** = nama komputer (laptop) / model HP (Android), bisa diganti di Pengaturan.
- **Terima dari yang belum dikenal: bawaan menyala** (seperti LocalSend), tetap muncul Terima/Tolak; bisa dimatikan di Pengaturan (`accept_unknown:false` → tawaran dijawab `403`).
- **Batas ukuran dari perangkat Belum dikenal: 2 GB per tawaran** (jumlah semua file). Lebih dari itu dijawab `413 {"error":"too_large"}`. Perangkat Tepercaya tanpa batas.
