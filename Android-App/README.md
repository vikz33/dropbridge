# DropBridge Android (4.3.10)

Aplikasi Android DropBridge. Kotlin, **minSdk 21, tanpa AndroidX dan tanpa pustaka tambahan**, UI dibuat di kode
(`Ui.kt`, warna dari `Tokens.kt` hasil `design/build_tokens.py`). Laptop: `../PC-App`, tampilan web: `../Web`.
Protokol antarperangkat: `../design/protocol.md` (`dbp/1`).

## Menu bawah (sama dengan laptop)

- **Perangkat** (`HostActivity`): perangkat terjangkau (Tepercaya / Ditanya dulu), ketuk = kirim, ⋮ = pilihan;
  kartu "Laptop perlu disambung ulang" bila HP masih memakai PIN lama; Kelola perangkat; Tambah perangkat
  (sambung kode 4 angka, Isi alamat manual / Tailscale, Buat/Gabung Wi-Fi); kartu pembaruan aplikasi.
- **Kirim** (`MainActivity`): tujuan + folder, Foto langsung (kamera berulang, tidak masuk Galeri), Pilih file, Teks,
  Antrean, Kompres foto (Mati · 300 · 500 · 1 MB · 2 MB), HP tanpa aplikasi (QR).
- **Terima** (`ReceiveActivity`): nama HP ✎, siap menerima, Tolak/Tanya dulu, "Terima juga saat aplikasi ditutup",
  Baru masuk, Terima dari HP tanpa aplikasi.
- **File** (`BrowseActivity`): jelajah folder laptop sesuai hak: cari, urutkan, lihat foto, unduh, bagikan, buat folder.
- **Pengaturan** (`MoreActivity`, ikon kanan atas): Tampilan, Pengiriman, Tentang (versi, Salin info masalah), Keluar.
- Ikon **↻** di kepala tiap tab = muat ulang.

## Peta kode

| File | Isi |
|---|---|
| `Peer.kt` | Klien `dbp/1`: identitas (`dbpId`), sambungan Tepercaya (`dbpLinks`), sambung kode, kirim (offer + upload lanjut), penerjemah `/api/*` → `/dbp/1/*`, **bukti identitas** (`verify`, cek di `auth`) |
| `Recv.kt` | `PeerServer` (port 8100–8110): info (+ `proof`), sambung, tawaran, unggah; catatan perangkat (`mates`), siaran `hello` yang terdengar |
| `RecvService.kt`, `RecvNote`, `BootReceiver.kt`, `PromptActivity.kt` | Layanan menerima + UDP 47800, notifikasi, Terima/Tolak |
| `Net.kt`, `Conn.kt`, `Pcs.kt`, `PcPicker.kt`, `Beat.kt` | Cari laptop, jalur (Wi-Fi dulu, Tailscale cadangan), banyak laptop, denyut tiap 10 dtk |
| `Queue.kt`, `Uploader.kt`, `UploadService.kt`, `AutoSend.kt`, `QueueControl.kt` | Antrean ke laptop, lanjut-unggah, kirim otomatis (JobScheduler), Jeda/Lanjut |
| `Titip.kt` | Titipan HP→HP yang tidak terjangkau (salinan di `filesDir/titip`, `TitipJob`) |
| `PeerSendActivity.kt`, `PairSheet.kt` | Kirim ke satu perangkat; lembar sambung kode |
| `HostServer.kt`, `HostService.kt`, `Hotspot.kt`, `ShareActivity.kt` | HP tanpa aplikasi: server browser (8080–8090, kode 6 angka), Wi-Fi sendiri, QR |
| `AppUpdate.kt` | Pembaruan APK dari laptop yang tersambung |
| `Ui.kt`, `Tokens.kt`, `Prefs.kt` | Komponen UI, warna, penyimpanan |

## Membangun

Butuh JDK 17 dan Android SDK.

1. Naikkan `versionName`/`versionCode` di `app/build.gradle.kts` (major.minor sama dengan PC; 4.3.9 = `40309`).
2. Klik dua kali `build_apk.bat` (atau `build_semua.bat` di root). Hasil: `..\Rilis\DropBridge-<versi>.apk`.
3. APK ditandatangani dengan kunci tetap `kunci/dropbridge.keystore` (**tidak ikut Git, wajib dicadangkan**).
   Sidik jari SHA-256 sertifikat diawali `00:B4:1A:52:8E:AB:11:19:C8:76`.
4. `PC-App\build_exe.bat` ikut membungkus APK terbaru ke installer laptop, sehingga HP bisa memperbarui dari laptop.

Cek cepat: `gradlew compileReleaseKotlin`. Uji: emulator + `adb reverse tcp:8000 tcp:8000` ke server laptop uji.
Build debug memungkinkan `adb shell run-as com.dropbridge.app` untuk melihat `shared_prefs/dropbridge.xml`.

## Catatan

- Di Huawei/Honor: izinkan aplikasi jalan di latar belakang supaya antrean dan penerima tetap jalan.
- File dari perangkat lain: foto ke `Pictures/DropBridge`, video ke `Movies/DropBridge`, lainnya `Download/DropBridge`.
- Pekerjaan tertunda (TLS, perapian `BrowseActivity.kt`): `../PEKERJAAN_TERTUNDA.md`.
